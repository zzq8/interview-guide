package interview.guide.modules.recordkb.controller;

import interview.guide.common.result.Result;
import interview.guide.modules.recordkb.dto.KbImportResponse;
import interview.guide.modules.recordkb.service.KbImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/record-kbs/{kbId}/imports")
@RequiredArgsConstructor
@Tag(name = "结构化知识库 Excel 导入")
public class KbImportController {
  private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
  private final KbImportService service;

  @GetMapping("/template")
  @Operation(summary = "下载包含两条示例记录的 Excel 样表")
  public ResponseEntity<Resource> template(@PathVariable("kbId") long kbId) {
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(XLSX))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"record-kb-template.xlsx\"")
        .body(service.template(kbId));
  }

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(summary = "按完整工作簿追加导入记录", description = """
      IMPORTED 返回首次批次 ID、有效行数和本次新增数。重传同库相同文件返回 REPLAYED、
      首次批次 ID 和有效行数，本次新增 0。REJECTED 返回 importId=null、两项计数为 0，
      errors 列出 row（从 1 开始）、column 和 reason。三种回执均使用成功业务码。
      """)
  public Result<KbImportResponse> upload(@PathVariable("kbId") long kbId,
      @RequestParam(value = "file", required = false) MultipartFile file) {
    return Result.success(service.upload(kbId, file));
  }
}
