package interview.guide.modules.recordkb.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

public record RecordFields(String title, String content, List<String> features) {
  private static final Pattern LINE_BREAK = Pattern.compile("\\R");

  public static RecordFields normalize(Object titleInput, Object contentInput, List<?> inputs) {
    return new RecordFields(titleOf(titleInput), contentOf(contentInput), featuresOf(inputs));
  }

  static String titleOf(Object value) {
    return requiredText(value, "title");
  }

  static String contentOf(Object value) {
    return requiredText(value, "content").replace("\r\n", "\n").replace('\r', '\n');
  }

  static List<String> featuresOf(List<?> inputs) {
    if (inputs == null) {
      throw new RecordFieldException("features", "features 必须是数组，清空请提交 []");
    }
    var unique = new LinkedHashSet<String>();
    for (int i = 0; i < inputs.size(); i++) {
      if (!(inputs.get(i) instanceof String text) || LINE_BREAK.matcher(text).find()) {
        throw new RecordFieldException("features", "features[" + i + "] 必须是单行文本");
      }
      String trimmed = text.strip();
      if (!trimmed.isEmpty()) {
        unique.add(trimmed);
      }
    }
    if (unique.size() > 10) {
      throw new RecordFieldException("features", "features 最多可保存 10 条不同问法");
    }
    return List.copyOf(unique);
  }

  public String qaText() {
    return "标题：" + title + "\n正文：" + content;
  }

  private static String requiredText(Object input, String field) {
    if (!(input instanceof String value) || value.isBlank()) {
      throw new RecordFieldException(field, field + " 必须是非空文本");
    }
    return value.strip();
  }
}
