package interview.guide.modules.recordkb.repository;

import interview.guide.modules.recordkb.entity.KbRecordEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KbRecordRepository extends JpaRepository<KbRecordEntity, Long> {
  Optional<KbRecordEntity> findByKbIdAndId(long kbId, long id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from KbRecordEntity r where r.kbId = :kb and r.id = :id")
  Optional<KbRecordEntity> lockRecord(@Param("kb") long kbId, @Param("id") long id);

  long countByKbId(long kbId);

  boolean existsByKbIdAndIndexStatus(long kbId, String indexStatus);

  @Query(value = "SELECT * FROM record_kb_record WHERE kb_id = :kb ORDER BY id DESC LIMIT :size OFFSET :offset", nativeQuery = true)
  List<KbRecordEntity> list(@Param("kb") long kbId, @Param("offset") long offset, @Param("size") int size);

  interface Counts {
    long getKbId();
    long getPending();
    long getProcessing();
    long getReady();
    long getFailed();
  }

  @Query(value = """
      SELECT kb_id AS "kbId", count(*) FILTER (WHERE index_status='PENDING') AS pending,
             count(*) FILTER (WHERE index_status='PROCESSING') AS processing,
             count(*) FILTER (WHERE index_status='READY') AS ready,
             count(*) FILTER (WHERE index_status='FAILED') AS failed
      FROM record_kb_record WHERE kb_id IN (:ids) GROUP BY kb_id
      """, nativeQuery = true)
  List<Counts> counts(@Param("ids") Collection<Long> kbIds);

  @Query(value = """
      WITH inserted AS (
        INSERT INTO record_kb_record (kb_id, title, content, features, version,
                                      index_status, created_at, updated_at)
        SELECT :kbId, src.title, src.content, src.features, 1, 'PENDING', now(), now()
        FROM jsonb_to_recordset(CAST(:rows AS jsonb)) AS src(title text, content text, features jsonb)
        RETURNING id
      )
      SELECT id FROM inserted ORDER BY id
      """, nativeQuery = true)
  List<Long> insertInitialVersions(@Param("kbId") long kbId, @Param("rows") String rows);

  // Lock the exact eligible rows before deciding their next generation. Other scanners skip them.
  @Query(value = """
      SELECT * FROM record_kb_record
      WHERE (index_status = 'PENDING' AND index_progress_at <= :pending)
         OR (index_status = 'PROCESSING' AND index_progress_at <= :processing)
      ORDER BY index_progress_at, id LIMIT :batch FOR UPDATE SKIP LOCKED
      """, nativeQuery = true)
  List<KbRecordEntity> lockStale(@Param("pending") Instant pending, @Param("processing") Instant processing,
      @Param("batch") int batch);
}
