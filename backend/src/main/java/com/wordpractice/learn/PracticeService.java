package com.wordpractice.learn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.wordpractice.common.ApiException;
import com.wordpractice.common.Json;
import com.wordpractice.common.StudyClock;
import com.wordpractice.common.Text;
import com.wordpractice.importer.QuestionGenerator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bài luyện từ vựng: mỗi từ một câu, chấm ngay từng câu, tính sao khi nộp. */
@Service
public class PracticeService {
  private final JdbcClient db;
  private final Json json;
  private final StudyClock clock;
  private final RoadmapService roadmap;

  public PracticeService(JdbcClient db, Json json, StudyClock clock, RoadmapService roadmap) {
    this.db = db;
    this.json = json;
    this.clock = clock;
    this.roadmap = roadmap;
  }

  record Q(long id, String qtype, String instruction, String prompt, JsonNode options, String answerKind,
           JsonNode answer, String status, Long entryId) {}

  private static final String Q_SELECT = """
      select q.id, g.qtype, g.instruction_md, q.prompt_md, q.options::text as options, q.answer_kind,
        q.answer::text as answer, q.answer_status, q.vocab_entry_id
      from question q join question_group g on g.id = q.group_id
      """;

  private Q q(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
    return new Q(rs.getLong("id"), rs.getString("qtype"), rs.getString("instruction_md"), rs.getString("prompt_md"),
        json.read(rs.getString("options")), rs.getString("answer_kind"), json.read(rs.getString("answer")),
        rs.getString("answer_status"), (Long) rs.getObject("vocab_entry_id"));
  }

  /** Bắt đầu (hoặc làm tiếp lượt đang dở trong 12 giờ) bài luyện của một bài học. */
  @Transactional
  public Map<String, Object> start(long lessonId, boolean fresh) {
    Map<String, Object> lesson = roadmap.lessonMeta(lessonId);
    // Hai yêu cầu cùng lúc (vd mở hai tab) không được tạo hai lượt làm song song.
    db.sql("select pg_advisory_xact_lock(:k)").param("k", 7_000_000_000L + lessonId).query((rs, i) -> 1).list();
    Long open = db.sql("""
        select id from attempt where lesson_id = :l and kind = 'PRACTICE' and status = 'IN_PROGRESS'
          and started_at > :since order by id desc limit 1
        """).param("l", lessonId).param("since", Timestamp.from(Instant.now().minus(Duration.ofHours(12))))
        .query(Long.class).optional().orElse(null);
    if (open != null && fresh) {
      db.sql("update attempt set status = 'ABANDONED', finished_at = now() where id = :a").param("a", open).update();
      open = null;
    }
    if (open != null) return view(open, lesson);

    List<Q> all = db.sql(Q_SELECT + " where g.lesson_id = :l and not q.hidden and not g.hidden order by g.ord, q.ord")
        .param("l", lessonId).query(this::q).list();
    if (all.isEmpty()) throw ApiException.bad("Bài này chưa có câu luyện. Hãy nhập lại kho học liệu.");

    Map<Long, List<Q>> byEntry = new LinkedHashMap<>();
    for (Q x : all) byEntry.computeIfAbsent(x.entryId() == null ? -x.id() : x.entryId(), k -> new ArrayList<>()).add(x);

    Random rnd = new Random();
    List<Long> chosen = new ArrayList<>();
    for (List<Q> options : byEntry.values()) chosen.add(pick(options, rnd).id());
    Collections.shuffle(chosen, rnd);

    long attemptId = db.sql("""
        insert into attempt (lesson_id, kind, total, resume_state)
        values (:l, 'PRACTICE', :n, cast(:rs as jsonb)) returning id
        """).param("l", lessonId).param("n", chosen.size())
        .param("rs", json.write(Map.of("questionIds", chosen))).query(Long.class).single();
    return view(attemptId, lesson);
  }

  /** Ưu tiên điền từ vào câu ví dụ, còn lại chia đều chọn nghĩa / chọn từ / gõ từ. */
  private static Q pick(List<Q> options, Random rnd) {
    Map<String, Double> weight = Map.of(
        QuestionGenerator.GAP, 0.4, QuestionGenerator.MEANING, 0.22,
        QuestionGenerator.WORD, 0.2, QuestionGenerator.SPELL, 0.18);
    double total = options.stream().mapToDouble(o -> weight.getOrDefault(o.qtype(), 0.1)).sum();
    double r = rnd.nextDouble() * total;
    for (Q o : options) {
      r -= weight.getOrDefault(o.qtype(), 0.1);
      if (r <= 0) return o;
    }
    return options.get(options.size() - 1);
  }

  private Map<String, Object> view(long attemptId, Map<String, Object> lesson) {
    JsonNode state = db.sql("select resume_state::text from attempt where id = :a").param("a", attemptId)
        .query(String.class).optional().map(json::read).orElse(null);
    List<Long> ids = new ArrayList<>();
    if (state != null && state.has("questionIds")) state.get("questionIds").forEach(n -> ids.add(n.asLong()));
    Map<Long, Q> qs = new HashMap<>();
    if (!ids.isEmpty()) {
      db.sql(Q_SELECT + " where q.id in (:ids)").param("ids", ids).query(this::q).list().forEach(x -> qs.put(x.id(), x));
    }
    Map<Long, Map<String, Object>> answered = new HashMap<>();
    db.sql("select question_id, given::text, is_correct from attempt_answer where attempt_id = :a")
        .param("a", attemptId).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("given", json.read(rs.getString(2)));
          m.put("correct", rs.getObject(3));
          answered.put(rs.getLong(1), m);
          return null;
        }).list();

    List<Map<String, Object>> questions = new ArrayList<>();
    for (Long id : ids) {
      Q x = qs.get(id);
      if (x == null) continue;
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", x.id());
      m.put("qtype", x.qtype());
      m.put("instruction", x.instruction());
      m.put("prompt", x.prompt());
      m.put("options", x.options());
      m.put("answerKind", x.answerKind());
      m.put("entryId", x.entryId());
      m.put("unconfirmed", !counted(x.status()));
      if ("TEXT".equals(x.answerKind()) && x.answer() != null && x.answer().has("accept")) {
        String word = x.answer().get("accept").get(0).asText();
        m.put("hint", Map.of("first", word.substring(0, 1), "length", word.length(),
            "words", word.trim().split("\\s+").length));
      }
      if (answered.containsKey(id)) m.put("answered", answered.get(id));
      questions.add(m);
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("attemptId", attemptId);
    out.put("lesson", lesson);
    out.put("questions", questions);
    return out;
  }

  private boolean counted(String status) {
    if ("CONFIRMED".equals(status) || "DERIVED".equals(status)) return true;
    return db.sql("select count_unconfirmed from app_settings where id = 1").query(Boolean.class).single();
  }

  @Transactional
  public Map<String, Object> answer(long attemptId, long questionId, JsonNode given, Integer timeMs) {
    String status = db.sql("select status from attempt where id = :a").param("a", attemptId)
        .query(String.class).optional().orElseThrow(() -> ApiException.notFound("lượt làm"));
    if (!"IN_PROGRESS".equals(status)) throw ApiException.bad("Lượt làm này đã nộp");
    Q x = db.sql(Q_SELECT + " where q.id = :q").param("q", questionId).query(this::q).optional()
        .orElseThrow(() -> ApiException.notFound("câu hỏi"));

    Boolean correct = null;
    String correctText = null;
    String givenText = null;
    String correctKey = null;
    if (x.answer() != null) {
      if ("CHOICE".equals(x.answerKind())) {
        correctKey = x.answer().path("choice").asText(null);
        String pick = given == null ? null : given.path("choice").asText(null);
        correct = correctKey != null && correctKey.equals(pick);
        correctText = optionText(x.options(), correctKey);
        givenText = optionText(x.options(), pick);
      } else if ("TEXT".equals(x.answerKind())) {
        String typed = given == null ? "" : given.path("text").asText("");
        givenText = typed;
        ArrayNode accept = (ArrayNode) x.answer().path("accept");
        correctText = accept.isEmpty() ? null : accept.get(0).asText();
        String norm = Text.norm(typed);
        correct = false;
        for (JsonNode a : accept) if (Text.norm(a.asText()).equals(norm)) correct = true;
      }
    }
    boolean counted = counted(x.status()) && correct != null;
    db.sql("""
        insert into attempt_answer (attempt_id, question_id, given, is_correct, counted, time_ms)
        values (:a, :q, cast(:g as jsonb), :c, :counted, :t)
        on conflict (attempt_id, question_id) do update set given = excluded.given,
          is_correct = excluded.is_correct, counted = excluded.counted, time_ms = excluded.time_ms, answered_at = now()
        """).param("a", attemptId).param("q", questionId).param("g", json.write(given))
        .param("c", correct).param("counted", counted).param("t", timeMs).update();

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("correct", correct);
    out.put("counted", counted);
    out.put("correctKey", correctKey);
    out.put("correctText", correctText);
    out.put("givenText", givenText);
    if (x.entryId() != null) out.put("entry", entryInfo(x.entryId()));
    if (Boolean.FALSE.equals(correct) && givenText != null && !givenText.isBlank()) {
      String other = otherMeaning(x, givenText);
      if (other != null) out.put("givenInfo", other);
    }
    return out;
  }

  private static String optionText(JsonNode options, String key) {
    if (options == null || key == null) return null;
    for (JsonNode o : options) if (key.equals(o.path("key").asText())) return o.path("text").asText();
    return null;
  }

  private Map<String, Object> entryInfo(long entryId) {
    return db.sql("select id, headword, ipa, pos, pos_raw, meaning_vi, example_en from vocab_entry where id = :e")
        .param("e", entryId).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("headword", rs.getString("headword"));
          m.put("ipa", rs.getString("ipa"));
          m.put("pos", rs.getString("pos"));
          m.put("posRaw", rs.getString("pos_raw"));
          m.put("meaning", rs.getString("meaning_vi"));
          m.put("example", rs.getString("example_en"));
          return m;
        }).single();
  }

  /** Giải thích phương án đã chọn sai: "erosion là xói mòn". */
  private String otherMeaning(Q x, String givenText) {
    if (QuestionGenerator.MEANING.equals(x.qtype())) {
      return db.sql("select headword from vocab_entry where meaning_vi = :m and not hidden limit 1")
          .param("m", givenText).query(String.class).optional()
          .map(h -> "\"" + givenText + "\" là nghĩa của " + h).orElse(null);
    }
    if (QuestionGenerator.SPELL.equals(x.qtype())) return null;
    return db.sql("select meaning_vi from vocab_entry where lower(headword) = lower(:h) and not hidden limit 1")
        .param("h", givenText).query(String.class).optional()
        .map(m -> givenText + " là " + m).orElse(null);
  }

  @Transactional
  public Map<String, Object> finish(long attemptId, int seconds) {
    Object[] a = db.sql("select lesson_id, status, resume_state::text from attempt where id = :a").param("a", attemptId)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getString(3)}).optional()
        .orElseThrow(() -> ApiException.notFound("lượt làm"));
    long lessonId = (Long) a[0];
    JsonNode state = json.read((String) a[2]);
    int total = state != null && state.has("questionIds") ? state.get("questionIds").size() : 0;

    record Row(long qid, String prompt, Boolean correct, boolean counted, String given) {}
    List<Row> rows = db.sql("""
        select aa.question_id, q.prompt_md, aa.is_correct, aa.counted, aa.given::text
        from attempt_answer aa join question q on q.id = aa.question_id where aa.attempt_id = :a
        """).param("a", attemptId).query((rs, i) -> new Row(rs.getLong(1), rs.getString(2),
            (Boolean) rs.getObject(3), rs.getBoolean(4), rs.getString(5))).list();

    int correct = (int) rows.stream().filter(r -> r.counted() && Boolean.TRUE.equals(r.correct())).count();
    int answeredCounted = (int) rows.stream().filter(Row::counted).count();
    int unansweredQ = Math.max(0, total - rows.size());
    int countedTotal = answeredCounted + unansweredQ;
    BigDecimal score = countedTotal == 0 ? BigDecimal.ZERO
        : BigDecimal.valueOf(correct * 100.0 / countedTotal).setScale(2, RoundingMode.HALF_UP);
    int stars = score.doubleValue() >= 100 ? 3 : score.doubleValue() >= 80 ? 2 : score.doubleValue() >= 60 ? 1 : 0;

    if ("IN_PROGRESS".equals(a[1])) {
      db.sql("""
          update attempt set status = 'SUBMITTED', finished_at = now(), time_spent_sec = :s, correct = :c,
            counted_total = :ct, score_pct = :p, stars = :st where id = :a
          """).param("s", Math.max(0, seconds)).param("c", correct).param("ct", countedTotal)
          .param("p", score).param("st", stars).param("a", attemptId).update();
      db.sql("""
          insert into lesson_progress (lesson_id, status, best_stars, best_score_pct, last_score_pct,
            attempts_count, last_attempt_id, first_completed_at, updated_at)
          values (:l, 'DONE', :st, :p, :p, 1, :a, now(), now())
          on conflict (lesson_id) do update set status = 'DONE',
            best_stars = greatest(lesson_progress.best_stars, excluded.best_stars),
            best_score_pct = greatest(coalesce(lesson_progress.best_score_pct, 0), excluded.best_score_pct),
            last_score_pct = excluded.last_score_pct,
            attempts_count = lesson_progress.attempts_count + 1,
            last_attempt_id = excluded.last_attempt_id,
            first_completed_at = coalesce(lesson_progress.first_completed_at, now()),
            updated_at = now()
          """).param("l", lessonId).param("st", stars).param("p", score).param("a", attemptId).update();
      clock.record(seconds, 1, 0);
    }

    Map<String, Object> lesson = roadmap.lessonMeta(lessonId);
    List<Map<String, Object>> wrong = new ArrayList<>();
    for (Row r : rows) {
      if (Boolean.FALSE.equals(r.correct())) {
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("questionId", r.qid());
        w.put("prompt", r.prompt());
        wrong.add(w);
      }
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("attemptId", attemptId);
    out.put("lesson", lesson);
    out.put("correct", correct);
    out.put("total", countedTotal);
    out.put("scorePct", score);
    out.put("stars", stars);
    out.put("wrongCount", wrong.size());
    return out;
  }
}
