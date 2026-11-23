package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.dto.KbImportResponse;
import interview.guide.modules.recordkb.entity.KbImportEntity;
import interview.guide.modules.recordkb.repository.KbImportRepository;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class KbImportWriter {
  private final RecordKbRepository libraries;
  private final KbImportRepository batches;
  private final KbRecordCreationService creation;

  @Transactional
  public KbImportResponse commit(long kbId, String fileHash, List<RecordFields> rows) {
    // Serialize only the final write in this library, including concurrent deletion.
    libraries.lockForImport(kbId)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "结构化知识库不存在"));
    var previous = batches.findByKbIdAndFileHash(kbId, fileHash);
    if (previous.isPresent()) {
      return KbImportResponse.replayed(previous.get());
    }
    var batch = batches.save(new KbImportEntity(kbId, fileHash, rows.size()));
    creation.insert(kbId, rows);
    return KbImportResponse.imported(batch);
  }
}
