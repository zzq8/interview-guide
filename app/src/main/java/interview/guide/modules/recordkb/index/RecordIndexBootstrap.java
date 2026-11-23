package interview.guide.modules.recordkb.index;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RecordIndexBootstrap {
  private final JdbcTemplate jdbc;
  private final RecordIndexProducer producer;

  /** 接续部署索引模块前已保存的记录。只走待处理局部索引，重复消息由版本和领取状态去重。 */
  @EventListener(ApplicationReadyEvent.class)
  public void enqueuePending() {
    Long last = jdbc.queryForObject("""
        SELECT max(id) FROM record_kb_record WHERE index_status = 'PENDING'
        """, Long.class);
    if (last == null) {
      return;
    }
    long after = 0;
    while (after < last) {
      List<RecordIndexRequested> page = jdbc.query("""
          SELECT kb_id, id, version FROM record_kb_record
          WHERE index_status = 'PENDING' AND id > ? AND id <= ? ORDER BY id LIMIT 100
          """, (rs, row) -> new RecordIndexRequested(rs.getLong(1), rs.getLong(2), rs.getLong(3)), after, last);
      if (page.isEmpty()) {
        return;
      }
      for (var job : page) {
        if (!producer.enqueue(job, 0)) {
          return;
        }
      }
      after = page.getLast().recordId();
    }
  }
}
