package interview.guide.modules.recordkb.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record RecordKbRequest(
    @Schema(description = "库名，去首尾空白，允许同名")
    @NotBlank(message = "知识库名称不能为空") String name,
    @Schema(description = "库说明，空白保存为 null") String description) {
  @JsonCreator
  public static RecordKbRequest fromJson(@JsonProperty("name") Object name,
      @JsonProperty("description") Object description) {
    if (!(name instanceof String text) || (description != null && !(description instanceof String))) {
      throw new IllegalArgumentException("知识库名称与说明必须是文本");
    }
    return new RecordKbRequest(text, (String) description);
  }
}
