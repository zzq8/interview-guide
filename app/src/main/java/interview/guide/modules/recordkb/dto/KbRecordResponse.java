package interview.guide.modules.recordkb.dto;

import interview.guide.modules.recordkb.entity.KbRecordEntity;
import java.util.List;

public record KbRecordResponse(long kbId, long recordId, String title, String content,
    List<String> features, long version, String indexStatus, String indexError) {
  public static KbRecordResponse from(KbRecordEntity r) {
    return new KbRecordResponse(r.getKbId(), r.getId(), r.getTitle(), r.getContent(),
        r.getFeatures(), r.getVersion(), r.getIndexStatus(), r.getIndexError());
  }

  public record Page(List<KbRecordResponse> items, int page, int size, long total) {}
}
