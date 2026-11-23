package interview.guide.modules.recordkb.index;

import interview.guide.common.async.AbstractStreamProducer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.infrastructure.redis.RedisService;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class RecordIndexProducer extends AbstractStreamProducer<RecordIndexRequested> {

  public RecordIndexProducer(RedisService redis) {
    super(redis);
  }

  @TransactionalEventListener
  public void onCommit(RecordIndexRequested job) {
    sendTask(job);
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
  protected int streamMaxLength() {
    // 仅在 ACK 后删除，防止导入突发时裁掉尚未消费的工作。
    return 0;
  }

  @Override
  protected Map<String, String> buildMessage(RecordIndexRequested job) {
    return Map.of("kbId", Long.toString(job.kbId()), "recordId", Long.toString(job.recordId()),
        "version", Long.toString(job.version()), "generation", Long.toString(job.generation()));
  }

  @Override
  protected String payloadIdentifier(RecordIndexRequested job) {
    return job.toString();
  }

  @Override
  protected void onSendFailed(RecordIndexRequested job, String error) {
    // 业务记录已经提交，保留 PENDING 以便重新投递。
  }
}
