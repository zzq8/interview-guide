package interview.guide.modules.recordkb.controller;

import interview.guide.common.exception.ErrorCode;
import interview.guide.common.result.Result;
import interview.guide.modules.recordkb.dto.KbSearchHitResponse;
import interview.guide.modules.recordkb.dto.KbSearchRequest;
import interview.guide.modules.recordkb.service.RecordSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/record-kbs/{kbId}/search")
@Tag(name = "结构化知识库检索")
@RequiredArgsConstructor
public class RecordSearchController {
  private final RecordSearchService service;

  @PostMapping
  @Operation(summary = "按 QA 与 QQ 在当前知识库检索",
      description = "仅返回当前版本可检索的记录。同一记录最多返回一次，零命中返回成功和空数组。")
  public Result<List<KbSearchHitResponse>> search(@PathVariable("kbId") long kbId,
      @RequestBody KbSearchRequest request) {
    return Result.success(service.search(kbId, request));
  }

  @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
  public Result<Void> invalidInput() {
    return Result.error(ErrorCode.BAD_REQUEST, "检索请求格式错误，请检查 kbId、question 和 topK");
  }
}
