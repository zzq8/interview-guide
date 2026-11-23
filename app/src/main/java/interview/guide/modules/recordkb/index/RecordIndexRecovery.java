package interview.guide.modules.recordkb.index;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@RequiredArgsConstructor
public class RecordIndexRecovery {
  private final RecordIndexTransactions transactions;
  private final Settings settings;
  private final RecordIndexConsumer consumer;

  @Scheduled(fixedDelayString = "${app.record-kb.recovery.interval:PT1M}")
  public void recover() {
    // Redis 恢复时消费者组可能也已丢失；从流头接续已经补投的消息。
    consumer.prepareGroup();
    Instant now = Instant.now();
    transactions.recoverStale(now.minus(settings.pendingTimeout), now.minus(settings.processingTimeout),
        settings.batchSize);
  }

  @Getter
  @Setter
  @Validated
  @Component
  @ConfigurationProperties("app.record-kb.recovery")
  public static class Settings {
    @NotNull
    private Duration pendingTimeout = Duration.ofMinutes(30);
    @NotNull
    private Duration processingTimeout = Duration.ofMinutes(15);
    @Min(1)
    private int batchSize = 100;

    @AssertTrue(message = "索引恢复时限必须大于零")
    public boolean isTimeoutValid() {
      return pendingTimeout != null && pendingTimeout.isPositive()
          && processingTimeout != null && processingTimeout.isPositive();
    }
  }
}
