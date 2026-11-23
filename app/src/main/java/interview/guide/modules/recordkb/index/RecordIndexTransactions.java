package interview.guide.modules.recordkb.index;

import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.modules.recordkb.entity.KbRecordEntity;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import interview.guide.modules.recordkb.repository.KbRecordRepository;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import interview.guide.modules.recordkb.service.RecordFields;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecordIndexTransactions {
  private final KbRecordRepository records;
  private final RecordKbRepository libraries;
  private final JdbcTemplate jdbc;
  private final RecordEmbeddings embeddings;
  private final ApplicationEventPublisher events;

  record Work(RecordKbEntity kb, List<String> inputs) {}

  @Transactional
  public Optional<Work> claim(RecordIndexRequested job, UUID attempt) {
    var current = records.lockRecord(job.kbId(), job.recordId());
    if (current.isEmpty() || !current.get().claimIndex(job.version(), job.generation(), attempt)) {
      return Optional.empty();
    }
    var record = current.get();
    var fields = new RecordFields(record.getTitle(), record.getContent(), record.getFeatures());
    List<String> inputs = new ArrayList<>(1 + fields.features().size());
    inputs.add(fields.qaText());
    inputs.addAll(fields.features());
    return Optional.of(new Work(libraries.findById(job.kbId()).orElseThrow(), inputs));
  }

  @Transactional
  public void publish(RecordIndexRequested job, UUID attempt, RecordKbEntity kb, List<float[]> vectors) {
    var current = lockOwner(job, attempt);
    if (current.isEmpty()) {
      return;
    }
    embeddings.lockBindingForPublication(kb);
    jdbc.update("DELETE FROM record_kb_segment WHERE record_id = ?", job.recordId());
    List<Object[]> rows = new ArrayList<>(vectors.size());
    for (int i = 0; i < vectors.size(); i++) {
      rows.add(new Object[]{job.recordId(), job.version(), i == 0 ? "QA" : "QQ", i, Arrays.toString(vectors.get(i))});
    }
    jdbc.batchUpdate("""
        INSERT INTO record_kb_segment (record_id, version, kind, ordinal, embedding)
        VALUES (?, ?, ?, ?, CAST(? AS vector))
        """, rows);
    current.get().finishIndex("READY", null);
  }

  @Transactional
  public void fail(RecordIndexRequested job, UUID attempt, String reason, boolean permanent) {
    lockOwner(job, attempt).ifPresent(record -> retryOrFail(record, reason, permanent));
  }

  @Transactional
  public void recoverStale(Instant pendingCutoff, Instant processingCutoff, int batchSize) {
    for (var record : records.lockStale(pendingCutoff, processingCutoff, batchSize)) {
      String reason = "PENDING".equals(record.getIndexStatus()) ? "投递后等待领取超时" : "索引处理超时";
      retryOrFail(record, reason, false);
    }
  }

  private void retryOrFail(KbRecordEntity record, String reason, boolean permanent) {
    if (permanent || record.getIndexRetries() >= AsyncTaskStreamConstants.MAX_RETRY_COUNT) {
      record.finishIndex("FAILED", permanent ? reason : "自动重试已达上限：" + reason);
      return;
    }
    record.queueRetry(false);
    events.publishEvent(new RecordIndexRequested(record.getKbId(), record.getId(), record.getVersion(),
        record.getIndexGeneration()));
  }

  private Optional<KbRecordEntity> lockOwner(RecordIndexRequested job, UUID attempt) {
    return records.lockRecord(job.kbId(), job.recordId()).filter(record -> record.ownsIndex(job.version(), job.generation(), attempt));
  }
}
