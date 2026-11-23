package interview.guide.modules.recordkb.repository;

import interview.guide.modules.recordkb.entity.RecordKbEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecordKbRepository extends JpaRepository<RecordKbEntity, Long> {
  @Query(value = "SELECT * FROM record_kb ORDER BY id DESC LIMIT :size OFFSET :offset",
      nativeQuery = true)
  List<RecordKbEntity> findLibraryPage(@Param("offset") long offset, @Param("size") int size);

  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select k from RecordKbEntity k where k.id = :id")
  Optional<RecordKbEntity> lockForRecordWrite(@Param("id") long kbId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select k from RecordKbEntity k where k.id = :id")
  Optional<RecordKbEntity> lockForImport(@Param("id") long kbId);
}
