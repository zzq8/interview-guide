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
@Table(name = "record_kb_import")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KbImportEntity {
  /** 首次成功导入的批次编号。 */
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** 接收这批新增记录的知识库。 */
  @Column(name = "kb_id", nullable = false)
  private long kbId;

  /** 原始工作簿字节的 SHA-256 十六进制摘要。 */
  @Column(name = "file_hash", length = 64, nullable = false)
  private String fileHash;

  /** 首次导入新增的记录数，后续编辑与删除不改变此值。 */
  @Column(name = "imported_rows", nullable = false)
  private int importedRows;

  /** 成功导入的时间。 */
  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public KbImportEntity(long kbId, String fileHash, int importedRows) {
    this.kbId = kbId;
    this.fileHash = fileHash;
    this.importedRows = importedRows;
    this.createdAt = Instant.now();
  }
}
