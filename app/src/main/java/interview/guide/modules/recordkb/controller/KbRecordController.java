package interview.guide.modules.recordkb.controller;

import interview.guide.common.exception.ErrorCode;
import interview.guide.common.result.Result;
import interview.guide.modules.recordkb.dto.KbRecordRequest;
import interview.guide.modules.recordkb.dto.KbRecordResponse;
import interview.guide.modules.recordkb.dto.KbRecordRetryRequest;
import interview.guide.modules.recordkb.dto.RecordKbPageRequest;
import interview.guide.modules.recordkb.service.KbRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/record-kbs/{kbId}/records")
@Tag(name = "结构化知识库记录")
@RequiredArgsConstructor
public class KbRecordController {
  private final KbRecordService service;

  @PostMapping
  @Operation(summary = "在当前库手工新增记录")
  public Result<KbRecordResponse> create(@PathVariable("kbId") long kbId, @RequestBody KbRecordRequest input) {
    return Result.success(service.create(kbId, input));
  }

  @GetMapping
  @Operation(summary = "按 ID 降序分页读取当前库的记录")
  public Result<KbRecordResponse.Page> list(@PathVariable("kbId") long kbId,
      @ParameterObject @Valid @ModelAttribute RecordKbPageRequest query) {
    return Result.success(service.list(kbId, query.getPage(), query.getSize()));
  }

  @GetMapping("/{recordId}")
  @Operation(summary = "读取可编辑的记录及版本")
  public Result<KbRecordResponse> get(@PathVariable("kbId") long kbId, @PathVariable("recordId") long recordId) {
    return Result.success(service.get(kbId, recordId));
  }

  @PutMapping("/{recordId}")
  @Operation(summary = "按读取时的版本整体保存", description = "版本过期时返回 HTTP 200，业务码 409，data 为 null。")
  public Result<KbRecordResponse> update(@PathVariable("kbId") long kbId, @PathVariable("recordId") long recordId,
      @RequestBody KbRecordRequest input) {
    return Result.success(service.update(kbId, recordId, input));
  }

  @PostMapping("/{recordId}/retry")
  @Operation(summary = "重试当前版本的失败索引", description = "仅 FAILED 开启新一轮；其他状态原样返回。版本过期返回业务码 409。")
  public Result<KbRecordResponse> retry(@PathVariable("kbId") long kbId, @PathVariable("recordId") long recordId,
      @RequestBody KbRecordRetryRequest request) {
    return Result.success(service.retry(kbId, recordId, request.version()));
  }

  @DeleteMapping("/{recordId}")
  @Operation(summary = "删除当前库内指定记录")
  public Result<Void> delete(@PathVariable("kbId") long kbId, @PathVariable("recordId") long recordId) {
    service.delete(kbId, recordId);
    return Result.success();
  }

  @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
  public Result<Void> invalidInput() {
    return Result.error(ErrorCode.BAD_REQUEST, "记录请求格式错误，请检查记录 ID、version 和 features 数组");
  }
}
