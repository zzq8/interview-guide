package interview.guide.modules.recordkb.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record RecordKbRequest(
    @Schema(description = "库名，去首尾空白，允许同名")
    @NotBlank(message = "知识库名称不能为空") String name,
    @Schema(description = "库说明，空白保存为 null") String description) {}
