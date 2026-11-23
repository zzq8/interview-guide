package interview.guide.modules.recordkb.dto;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import io.swagger.v3.oas.annotations.media.Schema;

public record KbSearchRequest(
    @Schema(type = "string", description = "当前库内的单个问题", requiredMode = Schema.RequiredMode.REQUIRED)
    Object question,
    @Schema(type = "integer", minimum = "1", maximum = "20", defaultValue = "5", description = "不同记录的最大返回数")
    Object topK) {
  public String trimmedQuestion() {
    if (!(question instanceof String text) || text.isBlank()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "question 必须是非空文本");
    }
    return text.strip();
  }

  public int resultLimit() {
    if (topK == null) {
      return 5;
    }
    if (topK instanceof Integer value && value >= 1 && value <= 20) {
      return value;
    }
    throw new BusinessException(ErrorCode.BAD_REQUEST, "topK 必须是 1 到 20 的整数");
  }
}
