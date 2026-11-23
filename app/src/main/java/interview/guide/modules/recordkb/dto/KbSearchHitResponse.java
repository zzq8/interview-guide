package interview.guide.modules.recordkb.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record KbSearchHitResponse(long recordId, String title, String content,
    @Schema(description = "达标通道，同时命中时顺序为 QA、QQ") List<String> matchedRoutes,
    @Schema(description = "最高分问法，仅 QA 命中时为空") BestFeature bestFeature,
    @Schema(description = "QA 分数，未过阈值时为空") Double qaScore,
    @Schema(description = "最高 QQ 分数，未过阈值时为空") Double qqScore,
    @Schema(description = "达标通道中的最高余弦相似度") double score) {

  public record BestFeature(@Schema(description = "问法在当前记录中的位置，从 1 开始") int ordinal, String text) {}
}
