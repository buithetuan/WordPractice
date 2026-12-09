package com.wordpractice.writing;

import com.fasterxml.jackson.databind.JsonNode;
import com.wordpractice.ai.GeminiClient;
import com.wordpractice.ai.Schema;
import com.wordpractice.common.ApiException;
import com.wordpractice.common.AppProperties;
import com.wordpractice.common.Json;
import com.wordpractice.common.StudyClock;
import com.wordpractice.common.Text;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** Writing: đề (nhập từ ngân hàng ý tưởng hoặc bạn tự thêm), viết bài có lưu nháp, AI chấm theo band descriptors. */
@Service
public class WritingService {
  private final JdbcClient db;
  private final TransactionTemplate tx;
  private final GeminiClient ai;
  private final Json json;
  private final StudyClock clock;
  private final AppProperties props;
  private volatile String descriptors;

  public WritingService(JdbcClient db, TransactionTemplate tx, GeminiClient ai, Json json, StudyClock clock,
                        AppProperties props) {
    this.db = db;
    this.tx = tx;
    this.ai = ai;
    this.json = json;
    this.clock = clock;
    this.props = props;
  }

  // ===================== Đề =====================

  public Map<String, Object> prompts() {
    List<Map<String, Object>> rows = db.sql("""
        select p.id, p.task, p.question_type, p.prompt_md, p.outline_md is not null, it.title,
          c.media_id, p.source_file_id is null as mine,
          (select count(*) from writing_submission s where s.prompt_id = p.id and s.status <> 'DRAFT') as subs,
          (select max(s.band_overall) from writing_submission s where s.prompt_id = p.id) as best,
          (select max(coalesce(s.submitted_at, s.created_at)) from writing_submission s where s.prompt_id = p.id) as last,
          exists (select 1 from writing_submission s where s.prompt_id = p.id and s.status = 'DRAFT') as draft
        from writing_prompt p
        left join idea_topic it on it.id = p.idea_topic_id
        left join chart c on c.id = p.chart_id
        where not p.hidden and p.task in ('T1','T2')
        order by p.source_file_id is not null, p.task, it.title nulls first, p.id
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("task", rs.getString(2));
          m.put("type", rs.getString(3));
          m.put("prompt", rs.getString(4));
          m.put("hasOutline", rs.getBoolean(5));
          m.put("topic", rs.getString(6));
          m.put("imageId", rs.getObject(7));
          m.put("mine", rs.getBoolean(8));
          m.put("submissions", rs.getInt(9));
          m.put("best", rs.getBigDecimal(10));
          m.put("lastAt", rs.getObject(11, OffsetDateTime.class));
          m.put("draft", rs.getBoolean(12));
          return m;
        }).list();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("prompts", rows);
    out.put("aiReady", ai.configured());
    return out;
  }

  public Map<String, Object> prompt(long id) {
    Map<String, Object> p = db.sql("""
        select p.id, p.task, p.question_type, p.prompt_md, p.outline_md, it.title, c.media_id, p.min_words,
          p.time_minutes, p.source_file_id is null
        from writing_prompt p left join idea_topic it on it.id = p.idea_topic_id left join chart c on c.id = p.chart_id
        where p.id = :id and not p.hidden
        """).param("id", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("task", rs.getString(2));
          m.put("type", rs.getString(3));
          m.put("prompt", rs.getString(4));
          m.put("outline", rs.getString(5));
          m.put("topic", rs.getString(6));
          m.put("imageId", rs.getObject(7));
          m.put("minWords", rs.getObject(8));
          m.put("timeMinutes", rs.getObject(9));
          m.put("mine", rs.getBoolean(10));
          return m;
        }).optional().orElseThrow(() -> ApiException.notFound("đề"));
    p.put("draft", db.sql("""
        select id, body, time_spent_sec, created_at from writing_submission where prompt_id = :p and status = 'DRAFT'
        order by created_at desc limit 1
        """).param("p", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("body", rs.getString(2));
          m.put("timeSpentSec", rs.getObject(3));
          return m;
        }).optional().orElse(null));
    p.put("history", db.sql("""
        select id, word_count, status, band_overall, coalesce(submitted_at, created_at) from writing_submission
        where prompt_id = :p and status <> 'DRAFT' order by created_at desc limit 20
        """).param("p", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("words", rs.getInt(2));
          m.put("status", rs.getString(3));
          m.put("band", rs.getBigDecimal(4));
          m.put("at", rs.getObject(5, OffsetDateTime.class));
          return m;
        }).list());
    p.put("aiReady", ai.configured());
    return p;
  }

  public Map<String, Object> createPrompt(String task, String text, MultipartFile image) {
    if (!List.of("T1", "T2").contains(task)) throw ApiException.bad("Chọn Task 1 hoặc Task 2");
    if (text == null || text.isBlank()) throw ApiException.bad("Nhập đề bài");
    Long mediaId = image == null || image.isEmpty() ? null : saveImage(image);
    Long id = tx.execute(st -> {
      Long chartId = mediaId == null ? null
          : db.sql("insert into chart (media_id) values (:m) returning id").param("m", mediaId).query(Long.class).single();
      return db.sql("""
          insert into writing_prompt (task, prompt_md, chart_id, min_words, time_minutes, edited_by_owner)
          values (:t, :p, :c, :w, :m, true) returning id
          """).param("t", task).param("p", text.trim()).param("c", chartId)
          .param("w", task.equals("T1") ? 150 : 250).param("m", task.equals("T1") ? 20 : 40)
          .query(Long.class).single();
    });
    return prompt(id);
  }

  /** Đề bạn tự thêm: ẩn đi (giữ bài đã nộp). */
  public void hidePrompt(long id) {
    int n = db.sql("update writing_prompt set hidden = true where id = :id and source_file_id is null").param("id", id).update();
    if (n == 0) throw ApiException.bad("Chỉ xoá được đề bạn tự thêm");
  }

  private Long saveImage(MultipartFile f) {
    String mime = f.getContentType() == null ? "" : f.getContentType();
    if (!List.of("image/png", "image/jpeg", "image/webp", "image/gif").contains(mime)) {
      throw ApiException.bad("Ảnh đề phải là PNG, JPG, WEBP hoặc GIF");
    }
    try {
      byte[] bytes = f.getBytes();
      String ext = mime.substring(mime.indexOf('/') + 1).replace("jpeg", "jpg");
      String rel = "writing/" + UUID.randomUUID() + "." + ext;
      Path p = props.data().resolve(rel);
      Files.createDirectories(p.getParent());
      Files.write(p, bytes);
      return db.sql("""
          insert into media_file (kind, path, mime, size_bytes, sha256) values ('IMAGE', :p, :m, :s, :h) returning id
          """).param("p", rel).param("m", mime).param("s", (long) bytes.length).param("h", Text.sha256(bytes))
          .query(Long.class).single();
    } catch (IOException e) {
      throw new IllegalStateException("Không lưu được ảnh", e);
    }
  }

  public record Media(Path path, String mime) {}

  public Media image(long mediaId) {
    var m = db.sql("select path, mime from media_file where id = :id and kind = 'IMAGE'").param("id", mediaId)
        .query((rs, i) -> new Media(props.data().resolve(rs.getString(1)).normalize(), rs.getString(2)))
        .optional().orElseThrow(() -> ApiException.notFound("ảnh"));
    if (!m.path().startsWith(props.data()) || !Files.exists(m.path())) throw ApiException.notFound("ảnh");
    return m;
  }

  // ===================== Bài viết =====================

  public Map<String, Object> saveDraft(long promptId, String body, Integer timeSpentSec) {
    prompt(promptId);
    String b = body == null ? "" : body;
    Long draft = db.sql("select id from writing_submission where prompt_id = :p and status = 'DRAFT' order by created_at desc limit 1")
        .param("p", promptId).query(Long.class).optional().orElse(null);
    if (draft == null) {
      draft = db.sql("""
          insert into writing_submission (prompt_id, body, word_count, time_spent_sec, status)
          values (:p, :b, :w, :t, 'DRAFT') returning id
          """).param("p", promptId).param("b", b).param("w", words(b)).param("t", timeSpentSec)
          .query(Long.class).single();
    } else {
      db.sql("update writing_submission set body = :b, word_count = :w, time_spent_sec = :t where id = :id")
          .param("b", b).param("w", words(b)).param("t", timeSpentSec).param("id", draft).update();
    }
    return Map.of("id", draft, "words", words(b));
  }

  public Map<String, Object> submit(long promptId, String body, Integer timeSpentSec) {
    if (body == null || words(body) < 20) throw ApiException.bad("Bài viết quá ngắn để chấm (cần ít nhất 20 từ)");
    long id = (Long) saveDraft(promptId, body, timeSpentSec).get("id");
    Long prev = db.sql("""
        select id from writing_submission where prompt_id = :p and status <> 'DRAFT' and id <> :id order by created_at desc limit 1
        """).param("p", promptId).param("id", id).query(Long.class).optional().orElse(null);
    db.sql("update writing_submission set status = 'SUBMITTED', submitted_at = now(), revision_of_id = :r where id = :id")
        .param("r", prev).param("id", id).update();
    int secs = timeSpentSec == null ? 0 : Math.min(timeSpentSec, 3 * 3600);
    clock.record(secs, 1, 0);
    return grade(id);
  }

  public Map<String, Object> grade(long id) {
    var s = db.sql("""
        select s.body, p.task, p.prompt_md, c.media_id, p.min_words from writing_submission s
        join writing_prompt p on p.id = s.prompt_id left join chart c on c.id = p.chart_id where s.id = :id
        """).param("id", id).query((rs, i) -> new Object[] {rs.getString(1), rs.getString(2), rs.getString(3),
            rs.getObject(4), rs.getObject(5)})
        .optional().orElseThrow(() -> ApiException.notFound("bài viết"));
    String body = (String) s[0];
    String task = (String) s[1];
    boolean t1 = task.equals("T1");
    String system = """
        You are a certified IELTS Writing examiner. Assess the candidate's %s response strictly against the official
        public band descriptors below (criteria: %s, Coherence and Cohesion, Lexical Resource, Grammatical Range and
        Accuracy). Give each criterion a band from 0 to 9 in steps of 0.5; be accurate rather than generous, and
        penalise under-length and off-topic writing as the descriptors require.%s
        Write every comment in Vietnamese, short and concrete. In "errors" quote the candidate's exact words in
        "original" (copied character for character so it can be found in the text), give the fix and a short reason;
        list the most important problems first, at most 15. "upgrades" suggests better words or phrases (at most 8).
        "rewrite" is a band 8 version of the same response that keeps the candidate's ideas and structure.

        BAND DESCRIPTORS:
        %s
        """.formatted(t1 ? "Academic Task 1" : "Task 2", t1 ? "Task Achievement" : "Task Response",
        t1 ? " Check every number the candidate reports against the chart image; flag wrong data as errors." : "",
        descriptors());
    StringBuilder user = new StringBuilder();
    user.append(t1 ? "Task 1 prompt:\n" : "Task 2 prompt:\n").append(s[2]).append("\n\n");
    user.append("Word count: ").append(words(body)).append(" (minimum ").append(s[4] == null ? (t1 ? 150 : 250) : s[4]).append(")\n\n");
    user.append("Candidate's response:\n").append(body);
    List<GeminiClient.Part> parts = new ArrayList<>();
    parts.add(new GeminiClient.Text(user.toString()));
    if (s[3] != null) {
      try {
        var img = image(((Number) s[3]).longValue());
        parts.add(new GeminiClient.Image(img.mime(), Files.readAllBytes(img.path())));
      } catch (IOException | ApiException e) {
        parts.add(new GeminiClient.Text("(The chart image could not be loaded.)"));
      }
    }
    var crit = Schema.obj("band", Schema.num(null), "comment_vi", Schema.str(null));
    var schema = Schema.obj(
        "task", crit, "coherence", crit, "lexical", crit, "grammar", crit,
        "summary_vi", Schema.str("3–4 câu nhận xét chung, nêu điều cần sửa trước tiên"),
        "errors", Schema.arr(Schema.obj("original", Schema.str(null), "fix", Schema.str(null),
            "explain_vi", Schema.str(null), "criterion", Schema.str("TA, CC, LR or GRA")), null),
        "upgrades", Schema.arr(Schema.obj("original", Schema.str(null), "better", Schema.str(null),
            "explain_vi", Schema.str(null)), null),
        "rewrite", Schema.str(null));
    try {
      var r = ai.json("WRITING_GRADE", system, parts, schema, 0.2);
      JsonNode d = r.data();
      double ta = band(d.path("task").path("band").asDouble());
      double cc = band(d.path("coherence").path("band").asDouble());
      double lr = band(d.path("lexical").path("band").asDouble());
      double gra = band(d.path("grammar").path("band").asDouble());
      double overall = overall(ta, cc, lr, gra);
      db.sql("""
          update writing_submission set status = 'GRADED', band_ta = :ta, band_cc = :cc, band_lr = :lr, band_gra = :gra,
            band_overall = :o, feedback = cast(:f as jsonb), ai_call_id = :a where id = :id
          """).param("ta", ta).param("cc", cc).param("lr", lr).param("gra", gra).param("o", overall)
          .param("f", json.write(d)).param("a", r.aiCallId()).param("id", id).update();
    } catch (ApiException e) {
      db.sql("update writing_submission set status = 'GRADE_FAILED', feedback = cast(:f as jsonb) where id = :id")
          .param("f", json.write(Map.of("error", e.getMessage()))).param("id", id).update();
    }
    return submission(id);
  }

  public Map<String, Object> submission(long id) {
    return db.sql("""
        select s.id, s.prompt_id, s.body, s.word_count, s.time_spent_sec, s.status, s.band_overall, s.band_ta, s.band_cc,
          s.band_lr, s.band_gra, s.feedback::text, coalesce(s.submitted_at, s.created_at), p.task, p.prompt_md, c.media_id,
          s.revision_of_id, (select band_overall from writing_submission r where r.id = s.revision_of_id)
        from writing_submission s join writing_prompt p on p.id = s.prompt_id left join chart c on c.id = p.chart_id
        where s.id = :id
        """).param("id", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("promptId", rs.getLong(2));
          m.put("body", rs.getString(3));
          m.put("words", rs.getInt(4));
          m.put("timeSpentSec", rs.getObject(5));
          m.put("status", rs.getString(6));
          m.put("band", rs.getBigDecimal(7));
          m.put("bandTa", rs.getBigDecimal(8));
          m.put("bandCc", rs.getBigDecimal(9));
          m.put("bandLr", rs.getBigDecimal(10));
          m.put("bandGra", rs.getBigDecimal(11));
          m.put("feedback", rs.getString(12) == null ? null : json.read(rs.getString(12)));
          m.put("at", rs.getObject(13, OffsetDateTime.class));
          m.put("task", rs.getString(14));
          m.put("prompt", rs.getString(15));
          m.put("imageId", rs.getObject(16));
          m.put("previousId", rs.getObject(17));
          m.put("previousBand", rs.getBigDecimal(18));
          return m;
        }).optional().orElseThrow(() -> ApiException.notFound("bài viết"));
  }

  /** IELTS làm tròn điểm tổng: .25 lên .5, .75 lên số nguyên. */
  static double overall(double a, double b, double c, double d) {
    double avg = (a + b + c + d) / 4.0;
    return Math.floor(avg * 2 + 0.5) / 2.0;
  }

  private static double band(double v) {
    return Math.round(Math.max(0, Math.min(9, v)) * 2) / 2.0;
  }

  static int words(String s) {
    if (s == null || s.isBlank()) return 0;
    return s.trim().split("\\s+").length;
  }

  /** Chữ của ielts-writing-band-descriptors.pdf trong kho học liệu (đọc một lần). */
  private String descriptors() {
    if (descriptors != null) return descriptors;
    Path pdf = Path.of(props.materialsRoot()).toAbsolutePath().normalize().resolve("Writing/ielts-writing-band-descriptors.pdf");
    String text;
    try (var doc = Loader.loadPDF(pdf.toFile())) {
      text = new PDFTextStripper().getText(doc).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
    } catch (IOException e) {
      text = "(Band descriptors file not found; use the official public IELTS Writing band descriptors.)";
    }
    descriptors = text;
    return text;
  }

  public LocalDate today() {
    return clock.today();
  }
}
