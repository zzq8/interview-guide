package interview.guide.modules.recordkb.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "record_kb_record")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KbRecordEntity {
  /** 记录标识。 */
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** 记录所属的共享知识库。 */
  @Column(name = "kb_id", nullable = false, updatable = false)
  private long kbId;

  /** 与正文一起参与 QA 编码的标题。 */
  @Column(nullable = false, columnDefinition = "text")
  private String title;

  /** 命中后展示的完整答案。 */
  @Column(nullable = false, columnDefinition = "text")
  private String content;

  /** 按录入顺序保存的 QQ 问法。 */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<String> features;

  /** 业务内容版本，从 1 开始。 */
  @Column(nullable = false)
  private long version;

  /** 当前版本的索引状态，取 PENDING、PROCESSING、READY 或 FAILED。 */
  @Column(name = "index_status", nullable = false, length = 16)
  private String indexStatus;

  /** 当前版本索引失败的原因。 */
  @Column(name = "index_error", columnDefinition = "text")
  private String indexError;

  /** 记录首次保存的时刻。 */
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** 内容最近一次实际变更的时刻。 */
  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  /** 当前索引执行的领取令牌，用于阻止过期任务发布。 */
  @Column(name = "index_attempt")
  private UUID indexAttempt;

  /** 当前内容版本的投递代次，每次重新排队时递增，用于拒绝旧消息。 */
  @Column(name = "index_generation", nullable = false)
  private long indexGeneration;

  /** 本轮首次投递之外，已经预留的自动重试次数。 */
  @Column(name = "index_retries", nullable = false)
  private int indexRetries;

  /** 当前索引任务最近一次领取、排队或结束的时刻。 */
  @Column(name = "index_progress_at", nullable = false)
  private Instant indexProgressAt;

  public KbRecordEntity(long kbId, String title, String content, List<String> features) {
    this.kbId = kbId;
    replace(title, content, features);
    createdAt = updatedAt;
  }

  public void replace(String title, String content, List<String> features) {
    if (title.equals(this.title) && content.equals(this.content) && features.equals(this.features)) {
      return;
    }
    this.title = title;
    this.content = content;
    this.features = List.copyOf(features);
    updatedAt = Instant.now();
    version++;
    indexGeneration = 0;
    indexRetries = 0;
    finishIndex("PENDING", null);
  }

  public boolean claimIndex(long expectedVersion, long generation, UUID attempt) {
    if (version != expectedVersion || indexGeneration != generation || !"PENDING".equals(indexStatus)) {
      return false;
    }
    indexStatus = "PROCESSING";
    indexAttempt = attempt;
    indexProgressAt = Instant.now();
    return true;
  }

  public boolean ownsIndex(long expectedVersion, long generation, UUID attempt) {
    return version == expectedVersion && indexGeneration == generation
        && "PROCESSING".equals(indexStatus) && attempt.equals(indexAttempt);
  }

  public void queueRetry(boolean manual) {
    indexGeneration++;
    indexRetries = manual ? 0 : indexRetries + 1;
    finishIndex("PENDING", null);
  }

  public void finishIndex(String state, String error) {
    indexProgressAt = Instant.now();
    indexStatus = state;
    indexError = error;
    indexAttempt = null;
  }
}
