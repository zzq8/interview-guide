package interview.guide.modules.recordkb.config;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties("app.record-kb.search")
public class RecordSearchProperties {
  @Getter
  private final Map<String, Map<String, Thresholds>> thresholds = new HashMap<>();

  public record Thresholds(Double qa, Double qq) {}

  public Thresholds forBinding(String providerId, String model) {
    Thresholds pair = thresholds.getOrDefault(providerId, Map.of()).get(model);
    if (pair == null || !valid(pair.qa()) || !valid(pair.qq())) {
      throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED,
          "请为 " + providerId + "/" + model + " 配置 01 实验得到的 QA 和 QQ 召回阈值（-1 至 1）");
    }
    return pair;
  }

  private boolean valid(Double value) {
    return value != null && Double.isFinite(value) && value >= -1 && value <= 1;
  }
}
