package interview.guide.modules.recordkb.repository;

import interview.guide.modules.recordkb.entity.KbImportEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbImportRepository extends JpaRepository<KbImportEntity, Long> {
  Optional<KbImportEntity> findByKbIdAndFileHash(long kbId, String fileHash);
}
