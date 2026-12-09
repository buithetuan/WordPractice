package com.wordpractice.admin;

import com.wordpractice.common.ApiException;
import com.wordpractice.common.Text;
import com.wordpractice.importer.ImportService;
import com.wordpractice.importer.QuestionGenerator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Quản lý nội dung: nhập lại kho, xem lỗi, sửa từ vựng, cài đặt. */
@RestController
@RequestMapping("/api/admin")
public class ContentController {
  private final JdbcClient db;
  private final ImportService importer;
  private final QuestionGenerator generator;

  public ContentController(JdbcClient db, ImportService importer, QuestionGenerator generator) {
    this.db = db;
    this.importer = importer;
    this.generator = generator;
  }

  @PostMapping("/import")
  Map<String, Object> runImport(@RequestParam(defaultValue = "false") boolean force) {
    long runId = importer.run(force);
    return run(runId);
  }

  @GetMapping("/import/latest")
  Map<String, Object> latest() {
    Long id = db.sql("select id from import_run order by started_at desc limit 1").query(Long.class).optional().orElse(null);
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("run", id == null ? null : run(id));
    out.put("counts", counts());
    return out;
  }

  private Map<String, Object> run(long id) {
    Map<String, Object> run = db.sql("select * from import_run where id = :id").param("id", id).query((rs, i) -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", rs.getLong("id"));
      m.put("status", rs.getString("status"));
      m.put("startedAt", rs.getTimestamp("started_at").toInstant().toString());
      var fin = rs.getTimestamp("finished_at");
      m.put("finishedAt", fin == null ? null : fin.toInstant().toString());
      m.put("filesScanned", rs.getInt("files_scanned"));
      m.put("added", rs.getInt("added"));
      m.put("updated", rs.getInt("updated"));
      m.put("hidden", rs.getInt("hidden"));
      m.put("conflicts", rs.getInt("conflicts"));
      m.put("errors", rs.getInt("errors"));
      return m;
    }).single();
    run.put("issues", db.sql("""
        select i.id, i.severity, i.entity, i.entity_id, i.source_ref, i.message, sf.path
        from import_issue i left join source_file sf on sf.id = i.source_file_id
        where i.run_id = :r order by i.severity, i.id limit 200
        """).param("r", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("severity", rs.getString("severity"));
          m.put("entity", rs.getString("entity"));
          m.put("sourceRef", rs.getString("source_ref"));
          m.put("message", rs.getString("message"));
          m.put("path", rs.getString("path"));
          return m;
        }).list());
    return run;
  }

  private Map<String, Object> counts() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("tracks", db.sql("select count(*) from track where not hidden").query(Integer.class).single());
    m.put("lessons", db.sql("select count(*) from lesson where not hidden").query(Integer.class).single());
    m.put("entries", db.sql("select count(*) from vocab_entry where not hidden").query(Integer.class).single());
    m.put("files", db.sql("select count(*) from source_file where status = 'ACTIVE'").query(Integer.class).single());
    Map<String, Integer> byStatus = new LinkedHashMap<>();
    for (String s : List.of("MISSING", "STUDENT", "AI_SUGGESTED", "DERIVED", "CONFIRMED")) byStatus.put(s, 0);
    db.sql("select answer_status, count(*) from question where not hidden group by answer_status")
        .query((rs, i) -> byStatus.put(rs.getString(1), rs.getInt(2))).list();
    m.put("questions", byStatus);
    return m;
  }

  @GetMapping("/vocab")
  Map<String, Object> vocab(@RequestParam(required = false) String q, @RequestParam(required = false) Long trackId,
                            @RequestParam(required = false) String collection,
                            @RequestParam(defaultValue = "false") boolean editedOnly,
                            @RequestParam(defaultValue = "0") int page) {
    int size = 50;
    String like = q == null || q.isBlank() ? null : "%" + Text.norm(q) + "%";
    String where = """
        where not e.hidden
          and (cast(:q as text) is null or e.headword_norm like :q or lower(e.meaning_vi) like :q)
          and (cast(:t as bigint) is null or exists (select 1 from lesson_vocab lv join lesson l on l.id = lv.lesson_id
               where lv.entry_id = e.id and l.track_id = :t))
          and (not :edited or e.edited_by_owner)
          and (cast(:c as text) is null or exists (select 1 from lesson_vocab lv join lesson l on l.id = lv.lesson_id
               join track t on t.id = l.track_id where lv.entry_id = e.id and t.collection = :c))
        """;
    int total = db.sql("select count(*) from vocab_entry e " + where)
        .param("q", like).param("t", trackId).param("edited", editedOnly).param("c", collection)
        .query(Integer.class).single();
    List<Map<String, Object>> rows = db.sql("""
        select e.id, e.headword, e.ipa, e.pos_raw, e.entry_type, e.meaning_vi, e.example_en, e.note,
          e.edited_by_owner, e.usage_note,
          (select t.title from lesson_vocab lv join lesson l on l.id = lv.lesson_id join track t on t.id = l.track_id
             where lv.entry_id = e.id limit 1) as track_title,
          (select l.title from lesson_vocab lv join lesson l on l.id = lv.lesson_id
             where lv.entry_id = e.id limit 1) as lesson_title
        from vocab_entry e
        """ + where + " order by e.id limit :lim offset :off")
        .param("q", like).param("t", trackId).param("edited", editedOnly).param("c", collection)
        .param("lim", size).param("off", Math.max(0, page) * size)
        .query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("headword", rs.getString("headword"));
          m.put("ipa", rs.getString("ipa"));
          m.put("posRaw", rs.getString("pos_raw"));
          m.put("entryType", rs.getString("entry_type"));
          m.put("meaning", rs.getString("meaning_vi"));
          m.put("example", rs.getString("example_en"));
          m.put("note", rs.getString("note"));
          m.put("usage", rs.getString("usage_note"));
          m.put("edited", rs.getBoolean("edited_by_owner"));
          m.put("trackTitle", rs.getString("track_title"));
          m.put("lessonTitle", rs.getString("lesson_title"));
          return m;
        }).list();
    return Map.of("total", total, "page", page, "size", size, "rows", rows);
  }

  public record VocabUpdate(String headword, String ipa, String posRaw, String meaning, String example, String note) {}

  @PutMapping("/vocab/{id}")
  @Transactional
  Map<String, Object> updateVocab(@PathVariable long id, @RequestBody VocabUpdate body) {
    String headword = Text.clean(body.headword());
    String meaning = Text.clean(body.meaning());
    if (headword == null || meaning == null) throw ApiException.bad("Cần có từ và nghĩa");
    int n = db.sql("""
        update vocab_entry set headword = :h, headword_norm = :hn, ipa = :ipa, pos_raw = :pr, meaning_vi = :m,
          example_en = :ex, note = :note, edited_by_owner = true where id = :id
        """).param("h", headword).param("hn", Text.norm(headword)).param("ipa", Text.clean(body.ipa()))
        .param("pr", Text.clean(body.posRaw())).param("m", meaning).param("ex", Text.clean(body.example()))
        .param("note", Text.clean(body.note())).param("id", id).update();
    if (n == 0) throw ApiException.notFound("từ");
    List<Long> tracks = db.sql("""
        select distinct l.track_id from lesson_vocab lv join lesson l on l.id = lv.lesson_id where lv.entry_id = :id
        """).param("id", id).query(Long.class).list();
    tracks.forEach(generator::generateForTrack);
    return Map.of("id", id, "edited", true);
  }

  // ---------------------------------------------------------------- cài đặt

  @GetMapping("/settings")
  Map<String, Object> settings() {
    return db.sql("select card_rating_levels, new_cards_per_day, count_unconfirmed, lock_lessons from app_settings where id = 1")
        .query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("cardRatingLevels", rs.getInt(1));
          m.put("newCardsPerDay", rs.getInt(2));
          m.put("countUnconfirmed", rs.getBoolean(3));
          m.put("lockLessons", rs.getBoolean(4));
          return m;
        }).single();
  }

  public record SettingsUpdate(Integer cardRatingLevels, Integer newCardsPerDay, Boolean countUnconfirmed) {}

  @PutMapping("/settings")
  Map<String, Object> updateSettings(@RequestBody SettingsUpdate body) {
    if (body.cardRatingLevels() != null && body.cardRatingLevels() != 2 && body.cardRatingLevels() != 4) {
      throw ApiException.bad("Mức đánh giá thẻ chỉ có 2 hoặc 4");
    }
    if (body.newCardsPerDay() != null && (body.newCardsPerDay() < 0 || body.newCardsPerDay() > 500)) {
      throw ApiException.bad("Số thẻ mới mỗi ngày từ 0 đến 500");
    }
    db.sql("""
        update app_settings set
          card_rating_levels = coalesce(:lv, card_rating_levels),
          new_cards_per_day = coalesce(:np, new_cards_per_day),
          count_unconfirmed = coalesce(:cu, count_unconfirmed),
          updated_at = now()
        where id = 1
        """).param("lv", body.cardRatingLevels()).param("np", body.newCardsPerDay())
        .param("cu", body.countUnconfirmed()).update();
    return settings();
  }
}
