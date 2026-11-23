package interview.guide.modules.recordkb.repository;

import interview.guide.modules.recordkb.entity.RecordKbEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecordKbRepository extends JpaRepository<RecordKbEntity, Long> {
  @Query(value = "SELECT * FROM record_kb ORDER BY id DESC LIMIT :size OFFSET :offset",
      nativeQuery = true)
  List<RecordKbEntity> findLibraryPage(@Param("offset") long offset, @Param("size") int size);
}
