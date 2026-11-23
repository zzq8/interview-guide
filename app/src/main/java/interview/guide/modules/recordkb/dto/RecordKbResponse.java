package interview.guide.modules.recordkb.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import interview.guide.modules.recordkb.entity.RecordKbEntity;

public record RecordKbResponse(
    long kbId, String name, String description, long recordCount, StatusCounts statusCounts) {
  public record StatusCounts(
      @JsonProperty("PENDING") long pending,
      @JsonProperty("PROCESSING") long processing,
      @JsonProperty("READY") long ready,
      @JsonProperty("FAILED") long failed) {}

  public static RecordKbResponse from(RecordKbEntity kb, StatusCounts counts) {
    return new RecordKbResponse(kb.getId(), kb.getName(), kb.getDescription(),
        counts.pending() + counts.processing() + counts.ready() + counts.failed(), counts);
  }
}
