package interview.guide.modules.recordkb.service;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.dto.RecordKbPageResponse;
import interview.guide.modules.recordkb.dto.RecordKbRequest;
import interview.guide.modules.recordkb.dto.RecordKbResponse;
import interview.guide.modules.recordkb.entity.RecordKbEntity;
import interview.guide.modules.recordkb.repository.RecordKbRepository;
import interview.guide.modules.recordkb.dto.RecordKbResponse.StatusCounts;
import interview.guide.modules.recordkb.repository.KbRecordRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecordKbService {
  private static final String TEMPLATE_VERSION = "record-kb-v1";
  private static final StatusCounts EMPTY = new StatusCounts(0, 0, 0, 0);
  private final KbRecordRepository records;
  private final RecordKbRepository repository;
  private final LlmProviderRegistry providers;

  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public RecordKbResponse create(RecordKbRequest request) {
    var binding = providers.resolveDefaultEmbeddingBinding();
    if (!Integer.valueOf(1024).equals(binding.dimensions())) {
      throw new BusinessException(ErrorCode.PROVIDER_CONFIG_READ_FAILED, "结构化知识库需要 1024 维向量模型");
    }
    var kb = new RecordKbEntity(request.name().strip(), description(request), binding.providerId(),
        binding.model(), binding.dimensions(), TEMPLATE_VERSION);
    return RecordKbResponse.from(repository.save(kb), EMPTY);
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public RecordKbPageResponse list(int page, int size) {
    var libraries = repository.findLibraryPage((long) page * size, size);
    var counts = statusCounts(libraries.stream().map(RecordKbEntity::getId).toList());
    var items = libraries.stream().map(kb -> RecordKbResponse.from(kb, counts.getOrDefault(kb.getId(), EMPTY))).toList();
    return new RecordKbPageResponse(items, page, size, repository.count());
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public RecordKbResponse get(long kbId) {
    return RecordKbResponse.from(requireLibrary(kbId), statusCounts(List.of(kbId)).getOrDefault(kbId, EMPTY));
  }

  @Transactional
  public RecordKbResponse update(long kbId, RecordKbRequest request) {
    var kb = requireLibrary(kbId);
    kb.rename(request.name().strip(), description(request));
    return RecordKbResponse.from(kb, statusCounts(List.of(kbId)).getOrDefault(kbId, EMPTY));
  }

  @Transactional
  public void delete(long kbId) {
    repository.delete(requireLibrary(kbId));
  }

  private RecordKbEntity requireLibrary(long kbId) {
    return repository.findById(kbId)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "结构化知识库不存在"));
  }

  private String description(RecordKbRequest request) {
    return request.description() == null || request.description().isBlank()
        ? null : request.description().strip();
  }

  private Map<Long, StatusCounts> statusCounts(List<Long> ids) {
    var result = new HashMap<Long, StatusCounts>();
    if (!ids.isEmpty()) {
      for (var row : records.counts(ids)) {
        result.put(row.getKbId(), new StatusCounts(row.getPending(), row.getProcessing(), row.getReady(), row.getFailed()));
      }
    }
    return result;
  }
}
