package interview.guide.modules.llmprovider.repository;

import interview.guide.modules.llmprovider.model.LlmProviderEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmProviderRepository extends JpaRepository<LlmProviderEntity, String> {

  record ClientConfig(String id, String baseUrl, String apiKeyNonce, String apiKeyCiphertext,
      String model, String embeddingModel, Integer embeddingDimensions, boolean supportsEmbedding,
      Double temperature) {}

  @Query("""
      select p.id, p.baseUrl, p.apiKeyNonce, p.apiKeyCiphertext, p.model, p.embeddingModel,
        p.embeddingDimensions, p.supportsEmbedding, p.temperature
      from LlmProviderEntity p where p.id = :id and p.enabled = true
      """)
  Optional<ClientConfig> clientConfig(String id);

  List<LlmProviderEntity> findByEnabledTrueOrderByIdAsc();

  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select p from LlmProviderEntity p where p.id = :id")
  Optional<LlmProviderEntity> lockEmbeddingConfig(@Param("id") String id);
}
