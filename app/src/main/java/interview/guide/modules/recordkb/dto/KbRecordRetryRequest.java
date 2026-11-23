package interview.guide.modules.recordkb.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record KbRecordRetryRequest(
    @Schema(type = "integer", format = "int64", description = "读取记录时的内容版本号",
        requiredMode = Schema.RequiredMode.REQUIRED) Object version) {}
