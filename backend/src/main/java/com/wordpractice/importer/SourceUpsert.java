package com.wordpractice.importer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Ghi một dòng nội dung có cột nguồn theo quy tắc nhập lại (DATABASE.md §5):
 * chưa có → thêm; hash giống → giữ; hash khác và chưa sửa tay → cập nhật; đã sửa tay → CONFLICT.
 */
@Component
public class SourceUpsert {
  private static final Set<String> TABLES = Set.of(
      "track", "lesson", "vocab_entry", "question_group", "question",
      "speaking_set", "speaking_topic", "speaking_question", "writing_prompt", "idea_topic");

  public enum Outcome { ADDED, UPDATED, UNCHANGED, CONFLICT }

  public record Result(long id, Outcome outcome) {}

  /** Giá trị jsonb: chuỗi JSON sẽ được ép kiểu trong SQL. */
  public record JsonValue(String json) {}

  private final JdbcClient db;

  public SourceUpsert(JdbcClient db) {
    this.db = db;
  }

  public Result upsert(String table, long sourceFileId, String sourceRef, String hash,
                       Map<String, Object> values) {
    if (!TABLES.contains(table)) throw new IllegalArgumentException(table);
    var existing = db.sql("select id, source_hash, edited_by_owner from " + table
            + " where source_file_id = :f and source_ref = :r")
        .param("f", sourceFileId).param("r", sourceRef)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getBoolean(3)})
        .optional();

    if (existing.isEmpty()) {
      Map<String, Object> all = new LinkedHashMap<>(values);
      all.put("source_file_id", sourceFileId);
      all.put("source_ref", sourceRef);
      all.put("source_hash", hash);
      String cols = String.join(", ", all.keySet());
      String params = all.entrySet().stream()
          .map(e -> e.getValue() instanceof JsonValue ? "cast(:" + e.getKey() + " as jsonb)" : ":" + e.getKey())
          .collect(Collectors.joining(", "));
      var stmt = db.sql("insert into " + table + " (" + cols + ") values (" + params + ") returning id");
      for (var e : all.entrySet()) stmt = stmt.param(e.getKey(), unwrap(e.getValue()));
      return new Result(stmt.query(Long.class).single(), Outcome.ADDED);
    }

    long id = (Long) existing.get()[0];
    String oldHash = (String) existing.get()[1];
    boolean edited = (Boolean) existing.get()[2];
    if (hash.equals(oldHash)) {
      db.sql("update " + table + " set hidden = false where id = :id and hidden").param("id", id).update();
      return new Result(id, Outcome.UNCHANGED);
    }
    if (edited) {
      db.sql("update " + table + " set hidden = false where id = :id and hidden").param("id", id).update();
      return new Result(id, Outcome.CONFLICT);
    }
    String sets = values.entrySet().stream()
        .map(e -> e.getKey() + " = " + (e.getValue() instanceof JsonValue ? "cast(:" + e.getKey() + " as jsonb)" : ":" + e.getKey()))
        .collect(Collectors.joining(", "));
    var stmt = db.sql("update " + table + " set " + sets + ", source_hash = :source_hash, hidden = false where id = :id");
    for (var e : values.entrySet()) stmt = stmt.param(e.getKey(), unwrap(e.getValue()));
    stmt.param("source_hash", hash).param("id", id).update();
    return new Result(id, Outcome.UPDATED);
  }

  private static Object unwrap(Object v) {
    return v instanceof JsonValue j ? j.json() : v;
  }
}
