package interview.guide.modules.recordkb.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.recordkb.index.RecordIndexRequested;
import interview.guide.modules.recordkb.repository.KbRecordRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class KbRecordCreationService {
  private final KbRecordRepository records;
  private final ObjectMapper mapper;
  private final ApplicationEventPublisher events;

  /** Caller holds the library lock and supplies normalized, budget-checked fields. */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Long> insert(long kbId, List<RecordFields> fields) {
    String rows;
    try {
      rows = mapper.writeValueAsString(fields);
    } catch (JsonProcessingException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法序列化待保存的知识记录", e);
    }
    var ids = records.insertInitialVersions(kbId, rows);
    for (long id : ids) {
      events.publishEvent(new RecordIndexRequested(kbId, id, 1L, 0));
    }
    return ids;
  }
}
