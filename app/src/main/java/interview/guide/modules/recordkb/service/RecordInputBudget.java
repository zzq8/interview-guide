package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties("app.record-kb")
public class RecordInputBudget {
  // Local admission budgets can be overridden per bound model through app.record-kb.input-tokens.
  @Getter
  private final Map<String, Integer> inputTokens = new HashMap<>(Map.of(
      "text-embedding-v3", 8192, "embedding-3", 3072));
  private final JTokkitTokenCountEstimator estimator = new JTokkitTokenCountEstimator();

  public void validate(String model, RecordFields fields) {
    int budget = limitFor(model);
    if (estimator.estimate(fields.qaText()) > budget) {
      String field = estimator.estimate("标题：" + fields.title() + "\n正文：") > budget ? "title" : "content";
      throw new RecordFieldException(field, field + " 与标题正文模板组合后超出模型输入预算（" + budget + " token）");
    }
    for (int i = 0; i < fields.features().size(); i++) {
      check(fields.features().get(i), budget, "features[" + i + "]");
    }
  }

  public void validateQuestion(String model, String question) {
    check(question, limitFor(model), "question");
  }

  private int limitFor(String model) {
    Integer budget = inputTokens.get(model);
    if (budget == null || budget <= 0) {
      throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED, "请配置模型 " + model + " 的输入预算");
    }
    return budget;
  }

  private void check(String text, int budget, String field) {
    if (estimator.estimate(text) > budget) {
      throw new RecordFieldException(field, field + " 超出模型输入预算（" + budget + " token）");
    }
  }
}
