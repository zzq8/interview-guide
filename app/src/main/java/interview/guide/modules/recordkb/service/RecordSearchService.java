package interview.guide.modules.recordkb.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.config.RecordSearchProperties;
import interview.guide.modules.recordkb.dto.KbSearchHitResponse;
import interview.guide.modules.recordkb.dto.KbSearchRequest;
import interview.guide.modules.recordkb.index.RecordEmbeddings;
import interview.guide.modules.recordkb.repository.KbRecordRepository;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import interview.guide.modules.recordkb.repository.RecordSearchRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RecordSearchService {
  private final RecordKbRepository libraries;
  private final KbRecordRepository records;
  private final RecordInputBudget budget;
  private final RecordEmbeddings embeddings;
  private final RecordSearchProperties properties;
  private final RecordSearchRepository searchRepository;

  public List<KbSearchHitResponse> search(long kbId, KbSearchRequest request) {
    var kb = libraries.findById(kbId)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "结构化知识库不存在"));
    String question = request.trimmedQuestion();
    int limit = request.resultLimit();
    budget.validateQuestion(kb.getEmbeddingModel(), question);
    if (!records.existsByKbIdAndIndexStatus(kbId, "READY")) {
      return List.of();
    }
    var thresholds = properties.forBinding(kb.getProviderId(), kb.getEmbeddingModel());
    float[] vector = embeddings.encode(kb, List.of(question)).getFirst();
    return searchRepository.search(kbId, vector, thresholds.qa(), thresholds.qq(), limit);
  }
}
