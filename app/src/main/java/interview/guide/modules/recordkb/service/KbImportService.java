package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.file.FileHashService;
import interview.guide.infrastructure.file.FileValidationService;
import interview.guide.modules.recordkb.dto.KbImportResponse;
import interview.guide.modules.recordkb.dto.KbImportResponse.CellError;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import interview.guide.modules.recordkb.repository.KbImportRepository;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class KbImportService {
  private static final long MAX_BYTES = 5L * 1024 * 1024;
  private final FileValidationService validation;
  private final FileHashService hashes;
  private final RecordKbRepository libraries;
  private final KbImportRepository batches;
  private final KbImportWorkbook workbook;
  private final KbImportWriter writer;

  public Resource template(long kbId) {
    requireLibrary(kbId);
    return new ClassPathResource("templates/record-kb-template.xlsx");
  }

  public KbImportResponse upload(long kbId, MultipartFile file) {
    var library = requireLibrary(kbId);
    if (file == null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "缺少 file 文件字段");
    }
    if (file.isEmpty()) {
      return KbImportResponse.rejected(List.of(new CellError(null, null, "工作簿为空")));
    }
    validation.validateFile(file, MAX_BYTES, "Excel");
    String name = file.getOriginalFilename();
    if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
      return KbImportResponse.rejected(List.of(new CellError(null, null, "请选择 .xlsx 工作簿")));
    }
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取上传文件失败", e);
    }
    String hash = hashes.calculateHash(bytes);
    var previous = batches.findByKbIdAndFileHash(kbId, hash);
    if (previous.isPresent()) {
      return KbImportResponse.replayed(previous.get());
    }
    var parsed = workbook.read(bytes, library.getEmbeddingModel());
    if (!parsed.errors().isEmpty()) {
      return KbImportResponse.rejected(parsed.errors());
    }
    return writer.commit(kbId, hash, parsed.rows());
  }

  private RecordKbEntity requireLibrary(long kbId) {
    return libraries.findById(kbId)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "结构化知识库不存在"));
  }
}
