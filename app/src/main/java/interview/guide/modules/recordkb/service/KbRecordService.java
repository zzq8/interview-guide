package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.dto.KbRecordRequest;
import interview.guide.modules.recordkb.dto.KbRecordResponse;
import interview.guide.modules.recordkb.index.RecordIndexRequested;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import interview.guide.modules.recordkb.repository.KbRecordRepository;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class KbRecordService {
  private final RecordKbRepository libraries;
  private final KbRecordRepository records;
  private final RecordInputBudget budget;
  private final KbRecordCreationService creation;
  private final ApplicationEventPublisher events;

  @Transactional
  public KbRecordResponse create(long kbId, KbRecordRequest input) {
    var kb = libraries.lockForRecordWrite(kbId).orElseThrow(KbRecordService::missingLibrary);
    var fields = validate(kb, input);
    long recordId = creation.insert(kbId, List.of(fields)).getFirst();
    return KbRecordResponse.from(records.findByKbIdAndId(kbId, recordId).orElseThrow(KbRecordService::missingRecord));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public KbRecordResponse.Page list(long kbId, int page, int size) {
    if (!libraries.existsById(kbId)) {
      throw missingLibrary();
    }
    var items = records.list(kbId, (long) page * size, size).stream().map(KbRecordResponse::from).toList();
    return new KbRecordResponse.Page(items, page, size, records.countByKbId(kbId));
  }

  @Transactional(readOnly = true)
  public KbRecordResponse get(long kbId, long recordId) {
    return KbRecordResponse.from(records.findByKbIdAndId(kbId, recordId).orElseThrow(KbRecordService::missingRecord));
  }

  @Transactional
  public KbRecordResponse update(long kbId, long recordId, KbRecordRequest input) {
    var kb = libraries.lockForRecordWrite(kbId).orElseThrow(KbRecordService::missingLibrary);
    var record = records.lockRecord(kbId, recordId).orElseThrow(KbRecordService::missingRecord);
    requireVersion(input.version(), record.getVersion());
    var fields = validate(kb, input);
    long previousVersion = record.getVersion();
    record.replace(fields.title(), fields.content(), fields.features());
    if (record.getVersion() != previousVersion) {
      events.publishEvent(new RecordIndexRequested(kbId, recordId, record.getVersion(), record.getIndexGeneration()));
    }
    return KbRecordResponse.from(record);
  }

  @Transactional
  public KbRecordResponse retry(long kbId, long recordId, Object inputVersion) {
    var record = records.lockRecord(kbId, recordId).orElseThrow(KbRecordService::missingRecord);
    requireVersion(inputVersion, record.getVersion());
    if ("FAILED".equals(record.getIndexStatus())) {
      record.queueRetry(true);
      events.publishEvent(new RecordIndexRequested(kbId, recordId, record.getVersion(), record.getIndexGeneration()));
    }
    return KbRecordResponse.from(record);
  }

  @Transactional
  public void delete(long kbId, long recordId) {
    records.delete(records.lockRecord(kbId, recordId).orElseThrow(KbRecordService::missingRecord));
  }

  private static void requireVersion(Object inputVersion, long currentVersion) {
    if (!(inputVersion instanceof Number version)
        || (!(version instanceof Long) && !(version instanceof Integer)) || version.longValue() < 1) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "version 必须为正整数");
    }
    if (currentVersion != version.longValue()) {
      throw new BusinessException(ErrorCode.RECORD_VERSION_CONFLICT, "记录已被其他成员修改，请读取最新版本");
    }
  }

  private RecordFields validate(RecordKbEntity kb, KbRecordRequest input) {
    var fields = RecordFields.normalize(input.title(), input.content(), input.features());
    budget.validate(kb.getEmbeddingModel(), fields);
    return fields;
  }

  private static BusinessException missingLibrary() {
    return new BusinessException(ErrorCode.NOT_FOUND, "结构化知识库不存在");
  }

  private static BusinessException missingRecord() {
    return new BusinessException(ErrorCode.NOT_FOUND, "当前知识库中不存在该记录");
  }
}
