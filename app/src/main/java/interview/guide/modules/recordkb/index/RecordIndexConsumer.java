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
    boolean permanent;
    String error = "索引写入失败，请检查数据库连接后重试";

    Delivery(RecordIndexRequested job) {
      this.job = job;
    }
  }

  private final RecordIndexTransactions transactions;
  private final RecordEmbeddings embeddings;

  public RecordIndexConsumer(RedisService redis, RecordIndexTransactions transactions,
      RecordEmbeddings embeddings) {
    super(redis);
    this.transactions = transactions;
    this.embeddings = embeddings;
  }

  @Override
  protected Delivery parsePayload(StreamMessageId id, Map<String, String> fields) {
    // V04 messages lack a generation. The migration makes their unfinished records eligible for scanning.
    if (!fields.containsKey("generation")) {
      return null;
    }
    return new Delivery(new RecordIndexRequested(Long.parseLong(fields.get("kbId")),
        Long.parseLong(fields.get("recordId")), Long.parseLong(fields.get("version")), Long.parseLong(fields.get("generation"))));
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
    try {
      var snapshot = work.get();
      var vectors = embeddings.encode(snapshot.kb(), snapshot.inputs());
      transactions.publish(delivery.job, delivery.attempt, snapshot.kb(), vectors);
    } catch (BusinessException ex) {
      delivery.error = ex.getMessage();
      delivery.permanent = ex instanceof RecordEmbeddings.InvalidEmbeddingResponse
          || ex.getCode().equals(ErrorCode.PROVIDER_CONFIG_READ_FAILED.getCode())
          || ex.getCode().equals(ErrorCode.AI_API_KEY_INVALID.getCode());
      throw ex;
    }
  }

  @Override
  protected void markCompleted(Delivery delivery) {
    // READY 和所有向量在 publish 内一起提交。
  }

  @Override
  protected void retryMessage(Delivery delivery, int retryCount) {
    // The database also counts timeout and missed-delivery retries; the Stream counter is not authoritative.
    transactions.fail(delivery.job, delivery.attempt, delivery.error, delivery.permanent);
  }

  @Override
  protected void markFailed(Delivery delivery, String error) {
    transactions.fail(delivery.job, delivery.attempt, delivery.error, delivery.permanent);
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
