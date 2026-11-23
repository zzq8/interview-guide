package interview.guide.modules.recordkb.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record KbRecordRequest(
    @Schema(type = "string", requiredMode = Schema.RequiredMode.REQUIRED) Object title,
    @Schema(type = "string", requiredMode = Schema.RequiredMode.REQUIRED) Object content,
    @ArraySchema(schema = @Schema(type = "string"), arraySchema = @Schema(requiredMode = Schema.RequiredMode.REQUIRED))
    List<?> features,
    @Schema(type = "integer", format = "int64", description = "编辑必传，取读取详情时的版本号") Object version) {}
