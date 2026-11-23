package interview.guide.modules.recordkb.index;

import interview.guide.common.async.AbstractStreamConsumer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.redis.RedisService;
import java.util.Map;
import java.util.UUID;
import org.redisson.api.stream.StreamMessageId;
import org.springframework.stereotype.Component;

@Component
public class RecordIndexConsumer extends AbstractStreamConsumer<RecordIndexConsumer.Delivery> {
  static class Delivery {
    final RecordIndexRequested job;
    final UUID attempt = UUID.randomUUID();
    boolean claimed;
    String error = "索引写入失败，请检查数据库连接后重试";

    Delivery(RecordIndexRequested job) {
      this.job = job;
    }
  }

  private final RecordIndexTransactions transactions;
  private final RecordEmbeddings embeddings;
  private final RecordIndexProducer producer;

  public RecordIndexConsumer(RedisService redis, RecordIndexTransactions transactions,
      RecordEmbeddings embeddings, RecordIndexProducer producer) {
    super(redis);
    this.transactions = transactions;
    this.embeddings = embeddings;
    this.producer = producer;
  }

  @Override
  protected Delivery parsePayload(StreamMessageId id, Map<String, String> fields) {
    return new Delivery(new RecordIndexRequested(Long.parseLong(fields.get("kbId")),
        Long.parseLong(fields.get("recordId")), Long.parseLong(fields.get("version"))));
  }

  @Override
  protected void markProcessing(Delivery delivery) {
    // processBusiness 在同一次短事务内领取并读取输入快照。
  }

  @Override
  protected void processBusiness(Delivery delivery) {
    var work = transactions.claim(delivery.job, delivery.attempt);
    if (work.isEmpty()) {
      return;
    }
    delivery.claimed = true;
    try {
      var snapshot = work.get();
      var vectors = embeddings.encode(snapshot.kb(), snapshot.inputs());
      transactions.publish(delivery.job, delivery.attempt, snapshot.kb(), vectors);
    } catch (BusinessException ex) {
      delivery.error = ex.getMessage();
      if (ex.getCode().equals(ErrorCode.PROVIDER_CONFIG_READ_FAILED.getCode())) {
        transactions.release(delivery.job, delivery.attempt, delivery.error);
        return;
      }
      throw ex;
    }
  }

  @Override
  protected void markCompleted(Delivery delivery) {
    // READY 和所有向量在 publish 内一起提交。
  }

  @Override
  protected void retryMessage(Delivery delivery, int retryCount) {
    if (!delivery.claimed || transactions.release(delivery.job, delivery.attempt, null)) {
      producer.enqueue(delivery.job, retryCount);
    }
  }

  @Override
  protected void markFailed(Delivery delivery, String error) {
    transactions.release(delivery.job, delivery.attempt, delivery.error);
  }

  @Override
  protected String taskDisplayName() {
    return "结构化知识库索引";
  }

  @Override
  protected String streamKey() {
    return AsyncTaskStreamConstants.RECORD_INDEX_STREAM;
  }

  @Override
  protected String groupName() {
    return AsyncTaskStreamConstants.RECORD_INDEX_GROUP;
  }

  @Override
  protected String consumerPrefix() {
    return AsyncTaskStreamConstants.RECORD_INDEX_CONSUMER_PREFIX;
  }

  @Override
  protected String threadName() {
    return "recordkb-index-consumer";
  }

  @Override
  protected String payloadIdentifier(Delivery delivery) {
    return delivery.job.toString();
  }

  @Override
  protected void prepareGroup() {
    redisService().createStreamGroup(streamKey(), groupName(), StreamMessageId.ALL);
  }

  @Override
  protected void acknowledge(StreamMessageId id) {
    redisService().ackAndRemove(streamKey(), groupName(), id);
  }
}
