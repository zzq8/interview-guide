package interview.guide.modules.recordkb.dto;

import java.util.List;

public record RecordKbPageResponse(List<RecordKbResponse> items, int page, int size, long total) {}
