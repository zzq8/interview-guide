package interview.guide.modules.recordkb.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RecordKbPageRequest {
  @Schema(description = "从 0 开始的页码", defaultValue = "0")
  @NotNull(message = "页码不能为空")
  @Min(value = 0, message = "页码不能小于 0")
  private Integer page = 0;

  @Schema(description = "每页数量", defaultValue = "20")
  @NotNull(message = "每页数量不能为空")
  @Min(value = 1, message = "每页数量不能小于 1")
  @Max(value = 100, message = "每页数量不能超过 100")
  private Integer size = 20;
}
