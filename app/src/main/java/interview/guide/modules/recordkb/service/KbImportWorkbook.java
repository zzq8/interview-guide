package interview.guide.modules.recordkb.service;

import interview.guide.modules.recordkb.dto.KbImportResponse.CellError;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.StreamSupport;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class KbImportWorkbook {
  private static final List<String> COLUMNS = List.of("title", "content", "features");
  private final RecordInputBudget budget;

  public record Parsed(List<RecordFields> rows, List<CellError> errors) {
    static Parsed invalid(String reason) {
      return new Parsed(List.of(), List.of(new CellError(null, null, reason)));
    }
  }

  private record SourceRow(int number, Map<String, String> values) {}

  private record SourceSheet(List<SourceRow> rows, List<CellError> errors) {}

  public Parsed read(byte[] bytes, String model) {
    SourceSheet source;
    // Keep the POI boundary around lazy cell reads as well as opening the ZIP package.
    try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
      if (workbook.getWorkbookType() != XSSFWorkbookType.XLSX || workbook.getNumberOfSheets() != 1) {
        return Parsed.invalid("请上传仅含一张工作表的 .xlsx 文件");
      }
      source = readSheet(workbook.getSheetAt(0));
    } catch (IOException | RuntimeException ex) {
      return Parsed.invalid("工作簿已损坏或不是有效的 .xlsx 文件");
    }
    var rows = new ArrayList<RecordFields>();
    var errors = new ArrayList<>(source.errors());
    for (SourceRow row : source.rows()) {
      var values = row.values();
      var title = readField(row, "title", () -> RecordFields.titleOf(values.get("title")), errors);
      var content = readField(row, "content", () -> RecordFields.contentOf(values.get("content")), errors);
      var questions = readField(row, "features",
          () -> RecordFields.featuresOf(List.of(values.getOrDefault("features", "").split("\\r\\n|\\r|\\n", -1))), errors);
      if (title != null && content != null && questions != null) {
        var fields = new RecordFields(title, content, questions);
        try {
          budget.validate(model, fields);
          rows.add(fields);
        } catch (RecordFieldException e) {
          String column = e.getField().startsWith("features") ? "features" : e.getField();
          errors.add(new CellError(row.number(), column, e.getMessage()));
        }
      }
    }
    return new Parsed(rows, errors);
  }

  private static <T> T readField(SourceRow row, String name, Supplier<T> normalize, List<CellError> errors) {
    if (row.values().containsKey(name) && row.values().get(name) == null) {
      return null; // The cell type error already identifies this field.
    }
    try {
      return normalize.get();
    } catch (RecordFieldException e) {
      errors.add(new CellError(row.number(), name, e.getMessage()));
      return null;
    }
  }

  private SourceSheet readSheet(Sheet sheet) {
    var rows = new ArrayList<SourceRow>();
    var errors = new ArrayList<CellError>();
    Map<Integer, String> columns = headers(sheet.getRow(0), errors);
    if (!errors.isEmpty()) {
      if (columns.isEmpty() && StreamSupport.stream(sheet.spliterator(), false)
          .flatMap(row -> StreamSupport.stream(row.spliterator(), false)).allMatch(KbImportWorkbook::empty)) {
        return new SourceSheet(List.of(), List.of(new CellError(null, null, "没有可导入记录")));
      }
      return new SourceSheet(List.of(), errors);
    }
    int nonempty = 0;
    for (Row row : sheet) {
      if (row.getRowNum() == 0) {
        continue;
      }
      int rowNumber = row.getRowNum() + 1;
      var values = new HashMap<String, String>();
      boolean hasData = false;
      for (Cell cell : row) {
        if (empty(cell)) {
          continue;
        }
        hasData = true;
        String column = columns.get(cell.getColumnIndex());
        if (column == null) {
          errors.add(new CellError(rowNumber, letter(cell), "表头以外的列含有数据"));
        } else if (cell.getCellType() != CellType.STRING) {
          values.put(column, null);
          errors.add(new CellError(rowNumber, column, "请使用文本单元格，公式、数值和日期不能导入"));
        } else {
          values.put(column, cell.getStringCellValue());
        }
      }
      if (!hasData) {
        continue;
      }
      if (++nonempty > 1000) {
        errors.add(new CellError(rowNumber, null, "每份工作簿最多包含 1,000 个非空数据行"));
        break;
      }
      rows.add(new SourceRow(rowNumber, values));
    }
    if (nonempty == 0) {
      errors.add(new CellError(null, null, "没有可导入记录"));
    }
    return new SourceSheet(rows, errors);
  }

  private static Map<Integer, String> headers(Row header, List<CellError> errors) {
    var columns = new HashMap<Integer, String>();
    if (header != null) {
      for (Cell cell : header) {
        if (empty(cell)) {
          continue;
        }
        if (cell.getCellType() != CellType.STRING) {
          errors.add(new CellError(1, letter(cell), "表头必须为文本"));
          continue;
        }
        String name = cell.getStringCellValue().strip();
        if (!COLUMNS.contains(name)) {
          errors.add(new CellError(1, letter(cell), "未知表头：" + name));
        } else if (columns.containsValue(name)) {
          errors.add(new CellError(1, name, "表头重复"));
        } else {
          columns.put(cell.getColumnIndex(), name);
        }
      }
    }
    for (String name : COLUMNS) {
      if (!columns.containsValue(name)) {
        errors.add(new CellError(1, name, "缺少表头"));
      }
    }
    return columns;
  }

  private static boolean empty(Cell cell) {
    return cell.getCellType() == CellType.BLANK
        || cell.getCellType() == CellType.STRING && cell.getStringCellValue().isBlank();
  }

  private static String letter(Cell cell) {
    return CellReference.convertNumToColString(cell.getColumnIndex());
  }
}
