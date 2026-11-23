package interview.guide.modules.recordkb.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "record_kb")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecordKbEntity {
  /** 工作区共享的知识库标识。 */
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** 去首尾空白后的库名，允许重名。 */
  @Column(nullable = false, columnDefinition = "text")
  private String name;

  /** 库说明，未填写时为空。 */
  @Column(columnDefinition = "text")
  private String description;

  /** 建库时绑定的向量供应商 ID。 */
  @Column(name = "provider_id", nullable = false, updatable = false, columnDefinition = "text")
  private String providerId;

  /** 绑定的向量模型标识。 */
  @Column(name = "embedding_model", nullable = false, updatable = false, columnDefinition = "text")
  private String embeddingModel;

  /** 模型输出向量维度，V1 固定为 1024。 */
  @Column(name = "embedding_dimensions", nullable = false, updatable = false)
  private int embeddingDimensions;

  /** 生成 QA、QQ 模型输入时使用的模板版本。 */
  @Column(name = "template_version", nullable = false, updatable = false, columnDefinition = "text")
  private String templateVersion;

  /** 知识库首次保存的时间。 */
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** 最近一次保存知识库信息的时间。 */
  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public RecordKbEntity(String name, String description, String providerId, String embeddingModel,
      int embeddingDimensions, String templateVersion) {
    rename(name, description);
    this.providerId = providerId;
    this.embeddingModel = embeddingModel;
    this.embeddingDimensions = embeddingDimensions;
    this.templateVersion = templateVersion;
    this.createdAt = this.updatedAt;
  }

  public void rename(String name, String description) {
    this.name = name;
    this.description = description;
    this.updatedAt = Instant.now();
  }
}
