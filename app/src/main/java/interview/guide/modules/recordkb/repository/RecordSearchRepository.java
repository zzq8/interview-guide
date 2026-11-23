package interview.guide.modules.recordkb.repository;

import interview.guide.modules.recordkb.dto.KbSearchHitResponse;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RecordSearchRepository {
  private final JdbcTemplate jdbc;

  public List<KbSearchHitResponse> search(long kbId, float[] vector, double qa, double qq, int limit) {
    // Compute each exact cosine once. Collapse both channels before applying the record limit.
    String sql = """
        WITH scored AS MATERIALIZED (
          SELECT s.record_id, s.version, s.kind, s.ordinal,
                 1 - (s.embedding <=> CAST(? AS vector)) AS similarity
          FROM record_kb_record r
          JOIN record_kb_segment s ON s.record_id = r.id AND s.version = r.version
          WHERE r.kb_id = ? AND r.index_status = 'READY'
        ), best_by_channel AS (
          SELECT DISTINCT ON (record_id, kind) *
          FROM scored
          WHERE (kind = 'QA' AND similarity >= ?) OR (kind = 'QQ' AND similarity >= ?)
          ORDER BY record_id, kind, similarity DESC, ordinal ASC
        ), hits AS (
          SELECT record_id, version,
                 max(similarity) FILTER (WHERE kind = 'QA') AS qa,
                 max(similarity) FILTER (WHERE kind = 'QQ') AS qq,
                 max(ordinal) FILTER (WHERE kind = 'QQ') AS best_ordinal,
                 max(similarity) AS score
          FROM best_by_channel
          GROUP BY record_id, version
          ORDER BY score DESC, record_id ASC
          LIMIT ?
        )
        SELECT h.record_id, r.title, r.content, h.qa, h.qq, h.score, h.best_ordinal,
               r.features ->> (h.best_ordinal - 1) AS best_text
        FROM hits h JOIN record_kb_record r ON r.id = h.record_id AND r.version = h.version
        ORDER BY h.score DESC, h.record_id ASC
        """;
    return jdbc.query(sql, (rs, rowNum) -> {
      Double qaScore = rs.getObject("qa", Double.class);
      Double qqScore = rs.getObject("qq", Double.class);
      List<String> routes = qaScore == null ? List.of("QQ")
          : qqScore == null ? List.of("QA") : List.of("QA", "QQ");
      var feature = qqScore == null ? null : new KbSearchHitResponse.BestFeature(
          rs.getInt("best_ordinal"), rs.getString("best_text"));
      return new KbSearchHitResponse(rs.getLong("record_id"), rs.getString("title"),
          rs.getString("content"), routes, feature, qaScore, qqScore, rs.getDouble("score"));
    }, Arrays.toString(vector), kbId, qa, qq, limit);
  }
}
