package interview.guide.modules.recordkb.dto;

import interview.guide.modules.recordkb.entity.KbImportEntity;
import java.util.List;

public record KbImportResponse(Outcome outcome, Long importId, int importedRows,
    int addedRows, List<CellError> errors) {
  public enum Outcome { IMPORTED, REPLAYED, REJECTED }

  public record CellError(Integer row, String column, String reason) {}

  public static KbImportResponse rejected(List<CellError> errors) {
    return new KbImportResponse(Outcome.REJECTED, null, 0, 0, List.copyOf(errors));
  }

  public static KbImportResponse imported(KbImportEntity batch) {
    return new KbImportResponse(Outcome.IMPORTED, batch.getId(), batch.getImportedRows(),
        batch.getImportedRows(), List.of());
  }

  public static KbImportResponse replayed(KbImportEntity batch) {
    return new KbImportResponse(Outcome.REPLAYED, batch.getId(), batch.getImportedRows(), 0, List.of());
  }
}
