package interview.guide.modules.recordkb.controller;

import interview.guide.common.exception.ErrorCode;
import interview.guide.common.result.Result;
import interview.guide.modules.recordkb.dto.RecordKbPageRequest;
import interview.guide.modules.recordkb.dto.RecordKbPageResponse;
import interview.guide.modules.recordkb.dto.RecordKbRequest;
import interview.guide.modules.recordkb.dto.RecordKbResponse;
import interview.guide.modules.recordkb.service.RecordKbService;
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
@RequestMapping("/api/record-kbs")
@Tag(name = "共享结构化知识库")
@RequiredArgsConstructor
public class RecordKbController {
  private final RecordKbService service;

  @PostMapping
  @Operation(summary = "按当前向量模型配置创建空库")
  public Result<RecordKbResponse> create(@Valid @RequestBody RecordKbRequest request) {
    return Result.success(service.create(request));
  }

  @GetMapping
  @Operation(summary = "按 ID 降序分页查询工作区的知识库")
  public Result<RecordKbPageResponse> list(@ParameterObject @Valid @ModelAttribute RecordKbPageRequest query) {
    return Result.success(service.list(query.getPage(), query.getSize()));
  }

  @GetMapping("/{kbId}")
  @Operation(summary = "读取库详情及四类记录状态计数")
  public Result<RecordKbResponse> get(@PathVariable("kbId") long kbId) {
    return Result.success(service.get(kbId));
  }

  @PutMapping("/{kbId}")
  @Operation(summary = "整体保存库名称与说明")
  public Result<RecordKbResponse> update(@PathVariable("kbId") long kbId,
      @Valid @RequestBody RecordKbRequest request) {
    return Result.success(service.update(kbId, request));
  }

  @DeleteMapping("/{kbId}")
  @Operation(summary = "删除指定知识库")
  public Result<Void> delete(@PathVariable("kbId") long kbId) {
    service.delete(kbId);
    return Result.success();
  }

  @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
  public Result<Void> invalidInput() {
    return Result.error(ErrorCode.BAD_REQUEST, "知识库请求参数格式错误");
  }
}
