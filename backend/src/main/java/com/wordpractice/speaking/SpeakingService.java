package com.wordpractice.speaking;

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** Speaking: danh sách chủ đề, câu mẫu (nhập/AI/tự sửa), hồ sơ cá nhân, luyện trả lời và chấm AI. */
@Service
public class SpeakingService {
  private final JdbcClient db;
  private final TransactionTemplate tx;
  private final GeminiClient ai;
  private final Json json;
  private final StudyClock clock;
  private final AppProperties props;

  public SpeakingService(JdbcClient db, TransactionTemplate tx, GeminiClient ai, Json json, StudyClock clock,
                         AppProperties props) {
    this.db = db;
    this.tx = tx;
    this.ai = ai;
    this.json = json;
    this.clock = clock;
    this.props = props;
  }

  // ===================== Danh sách =====================

  public List<Map<String, Object>> sets() {
    return db.sql("""
        select id, title, period_from, period_to, archived from speaking_set where not hidden
        order by period_from desc nulls last, id desc
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("title", rs.getString(2));
          m.put("from", rs.getObject(3, LocalDate.class));
          m.put("to", rs.getObject(4, LocalDate.class));
          m.put("archived", rs.getBoolean(5));
          return m;
        }).list();
  }

  public Map<String, Object> topics(Long setId) {
    List<Map<String, Object>> sets = sets();
    if (sets.isEmpty()) return Map.of("sets", sets, "topics", List.of());
    long sid = setId != null ? setId : (Long) sets.get(0).get("id");
    var topics = db.sql("""
        select t.id, t.kind, t.no, t.title,
          count(q.id) filter (where q.origin = 'SOURCE') as questions,
          count(q.id) filter (where q.origin = 'EXTRA') as extras,
          count(s.id) as samples,
          count(s.id) filter (where s.status <> 'CONFIRMED' or exists (
            select 1 from speaking_sample_fact sf join profile_fact f on f.id = sf.fact_id
            where sf.sample_id = s.id and f.status = 'AI_GUESS')) as review,
          (select max(p.started_at) from speaking_practice p where p.topic_id = t.id) as practiced,
          (select count(*) from speaking_submission sub join speaking_question q2 on q2.id = sub.question_id
            where q2.topic_id = t.id) as answers
        from speaking_topic t
        left join speaking_question q on q.topic_id = t.id and not q.hidden
        left join speaking_sample s on s.question_id = q.id and s.is_current and not s.hidden
        where t.set_id = :s and not t.hidden
        group by t.id order by t.ord
        """).param("s", sid).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("kind", rs.getString("kind"));
          m.put("no", rs.getInt("no"));
          m.put("title", rs.getString("title"));
          m.put("questions", rs.getInt("questions"));
          m.put("extras", rs.getInt("extras"));
          m.put("samples", rs.getInt("samples"));
          m.put("review", rs.getInt("review"));
          m.put("practicedAt", rs.getObject("practiced", java.time.OffsetDateTime.class));
          m.put("answers", rs.getInt("answers"));
          return m;
        }).list();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("sets", sets);
    out.put("setId", sid);
    out.put("topics", topics);
    out.put("aiReady", ai.configured());
    return out;
  }

  // ===================== Một chủ đề =====================

  public Map<String, Object> topic(long id) {
    var t = db.sql("""
        select t.id, t.kind, t.no, t.title, t.intro, t.cue_points::text, s.id, s.title
        from speaking_topic t join speaking_set s on s.id = t.set_id where t.id = :id and not t.hidden
        """).param("id", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("kind", rs.getString(2));
          m.put("no", rs.getInt(3));
          m.put("title", rs.getString(4));
          m.put("intro", rs.getString(5));
          m.put("cue", rs.getString(6) == null ? List.of() : json.read(rs.getString(6)));
          m.put("set", Map.of("id", rs.getLong(7), "title", rs.getString(8)));
          return m;
        }).optional().orElseThrow(() -> ApiException.notFound("chủ đề"));

    List<Map<String, Object>> qs = db.sql("""
        select q.id, q.part, q.branch, q.prompt, q.origin, q.parent_id, q.prep_sec, q.speak_sec
        from speaking_question q where q.topic_id = :t and not q.hidden order by q.ord, q.id
        """).param("t", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("part", rs.getString(2));
          m.put("branch", rs.getString(3));
          m.put("prompt", rs.getString(4));
          m.put("origin", rs.getString(5));
          m.put("parentId", rs.getObject(6));
          m.put("prepSec", rs.getInt(7));
          m.put("speakSec", rs.getInt(8));
          return m;
        }).list();
    for (Map<String, Object> q : qs) {
      q.put("sample", sampleFor((Long) q.get("id")));
      q.put("last", db.sql("""
          select id, band_overall, created_at, status from speaking_submission where question_id = :q
          order by created_at desc limit 1
          """).param("q", q.get("id")).query((rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong(1));
            m.put("band", rs.getBigDecimal(2));
            m.put("at", rs.getObject(3, java.time.OffsetDateTime.class));
            m.put("status", rs.getString(4));
            return m;
          }).optional().orElse(null));
    }
    t.put("questions", qs);
    t.put("pendingFacts", db.sql("""
        select f.id, f.label, f.value, array_agg(distinct sf.sample_id) as samples
        from speaking_sample_fact sf
        join profile_fact f on f.id = sf.fact_id and f.status = 'AI_GUESS'
        join speaking_sample s on s.id = sf.sample_id and s.is_current and not s.hidden
        join speaking_question q on q.id = s.question_id and not q.hidden
        where q.topic_id = :t group by f.id order by f.ord, f.id
        """).param("t", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("label", rs.getString(2));
          m.put("value", rs.getString(3));
          m.put("sampleIds", rs.getArray(4).getArray());
          return m;
        }).list());
    t.put("aiReady", ai.configured());
    return t;
  }

  private Map<String, Object> sampleFor(long questionId) {
    var s = db.sql("""
        select id, main_md, why_md, origin, status, edited_by_owner, phrases::text, updated_at
        from speaking_sample where question_id = :q and is_current and not hidden
        """).param("q", questionId).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("main", rs.getString(2));
          m.put("why", rs.getString(3));
          m.put("origin", rs.getString(4));
          m.put("status", rs.getString(5));
          m.put("edited", rs.getBoolean(6));
          m.put("phrases", json.read(rs.getString(7)));
          m.put("wordsMain", words(rs.getString(2)));
          m.put("wordsWhy", words(rs.getString(3)));
          return m;
        }).optional().orElse(null);
    if (s == null) return null;
    s.put("facts", db.sql("""
        select f.id, f.label, f.value, f.status, sf.quote from speaking_sample_fact sf
        join profile_fact f on f.id = sf.fact_id where sf.sample_id = :s order by f.ord, f.id
        """).param("s", s.get("id")).query((rs, i) -> Map.of("id", rs.getLong(1), "label", rs.getString(2),
            "value", rs.getString(3), "status", rs.getString(4), "quote", rs.getString(5))).list());
    return s;
  }

  // ===================== Câu mẫu =====================

  public Map<String, Object> updateSample(long id, String main, String why) {
    if (main == null || main.isBlank()) throw ApiException.bad("Câu trả lời chính không được để trống");
    String w = why == null || why.isBlank() ? null : why.trim();
    int n = db.sql("""
        update speaking_sample set main_md = :m, why_md = :w, word_count = :n, edited_by_owner = true,
          status = 'CONFIRMED', updated_at = now() where id = :id
        """).param("m", main.trim()).param("w", w).param("n", words(main) + words(w)).param("id", id).update();
    if (n == 0) throw ApiException.notFound("câu mẫu");
    // Bỏ liên kết dữ kiện mà câu mẫu không còn nhắc đến.
    String text = (main + " " + (w == null ? "" : w)).toLowerCase();
    db.sql("select fact_id, quote from speaking_sample_fact where sample_id = :s").param("s", id)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}).list().forEach(r -> {
          if (!text.contains(((String) r[1]).toLowerCase())) {
            db.sql("delete from speaking_sample_fact where sample_id = :s and fact_id = :f and quote = :q")
                .param("s", id).param("f", r[0]).param("q", r[1]).update();
          }
        });
    return sampleFor(questionOf(id));
  }

  public Map<String, Object> confirmSample(long id) {
    int n = db.sql("update speaking_sample set status = 'CONFIRMED', updated_at = now() where id = :id")
        .param("id", id).update();
    if (n == 0) throw ApiException.notFound("câu mẫu");
    return sampleFor(questionOf(id));
  }

  private long questionOf(long sampleId) {
    return db.sql("select question_id from speaking_sample where id = :id").param("id", sampleId)
        .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("câu mẫu"));
  }

  private record QInfo(long id, long topicId, String part, String prompt, String topicTitle, String kind,
                       String cue, String parentPrompt) {}

  private QInfo qinfo(long questionId) {
    return db.sql("""
        select q.id, q.topic_id, q.part, q.prompt, t.title, t.kind, t.cue_points::text, p.prompt
        from speaking_question q join speaking_topic t on t.id = q.topic_id
        left join speaking_question p on p.id = q.parent_id
        where q.id = :id and not q.hidden
        """).param("id", questionId).query((rs, i) -> new QInfo(rs.getLong(1), rs.getLong(2), rs.getString(3),
            rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8)))
        .optional().orElseThrow(() -> ApiException.notFound("câu hỏi"));
  }

  /** AI viết câu mẫu cho một câu hỏi theo hồ sơ và nguyên tắc; thay bản hiện tại nếu chưa sửa tay. */
  public Map<String, Object> generateSample(long questionId, boolean replace) {
    QInfo q = qinfo(questionId);
    var current = db.sql("select id, edited_by_owner, origin from speaking_sample where question_id = :q and is_current")
        .param("q", questionId).query((rs, i) -> new Object[] {rs.getLong(1), rs.getBoolean(2), rs.getString(3)})
        .optional();
    if (current.isPresent() && !replace) return sampleFor(questionId);

    List<Map<String, Object>> facts = db.sql("select id, key, label, value, status from profile_fact order by ord, id")
        .query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("key", rs.getString(2));
          m.put("label", rs.getString(3));
          m.put("value", rs.getString(4));
          m.put("status", rs.getString(5));
          return m;
        }).list();
    StringBuilder profile = new StringBuilder();
    for (var f : facts) {
      profile.append("- [").append(f.get("key")).append("] ").append(f.get("label")).append(": ").append(f.get("value"))
          .append("CONFIRMED".equals(f.get("status")) ? " (confirmed)" : " (unconfirmed guess)").append('\n');
    }
    String rules = rulesText().getOrDefault(q.part(), "");
    List<String> siblings = db.sql("""
        select q.prompt || E'\\n→ ' || s.main_md || coalesce(' ' || s.why_md, '') from speaking_sample s
        join speaking_question q on q.id = s.question_id
        where q.topic_id = :t and s.is_current and not s.hidden and q.id <> :q order by q.ord limit 12
        """).param("t", q.topicId()).param("q", questionId).query(String.class).list();

    String partGuide = switch (q.part()) {
      case "P2" -> "This is a Part 2 long turn (cue card). Write one continuous talk of about 250–300 words that "
          + "covers every cue point in order. Put the whole talk in \"main\" and leave \"why\" empty.";
      case "P3" -> "This is a Part 3 discussion question. Give an opinion, explain it and add an example or "
          + "comparison, 4–6 sentences, in \"main\". Leave \"why\" empty.";
      default -> "This is a Part 1 question. \"main\" is the short direct answer (2–3 sentences, about 20–30 "
          + "words in total with the reason held back). \"why\" starts with \"Why?\" and gives the reason the "
          + "examiner would get when asking a follow-up, based on facts (habits, times, costs, concrete examples). "
          + "For yes/no or \"Do you know…?\" questions, 1–2 sentences in \"main\" and \"why\" may be empty.";
    };
    String system = """
        You write model answers for IELTS Speaking for ONE specific candidate, to be memorised and adapted.
        Write natural spoken British/international English at band 7–8: simple, clear, specific, no clichés,
        no idioms that sound memorised. Stay consistent with the candidate's profile and with the candidate's
        other answers in this topic. Prefer confirmed facts. If the answer needs a personal detail that is not
        in the profile, invent an ordinary, believable one and report it in "new_facts" (Vietnamese label and
        value) so the candidate can confirm it. Every quote you report must be copied exactly from your answer.
        "phrases" lists 2–5 useful collocations or phrases from the answer with a short Vietnamese meaning.
        """;
    StringBuilder user = new StringBuilder();
    user.append("Topic: ").append(q.topicTitle()).append('\n');
    if (q.cue() != null) user.append("Cue card points: ").append(q.cue()).append('\n');
    if (q.parentPrompt() != null) user.append("This is a follow-up to: ").append(q.parentPrompt()).append('\n');
    user.append("Question: ").append(q.prompt()).append("\n\n");
    user.append(partGuide).append("\n\nCandidate's own rules:\n").append(rules).append("\n\nProfile:\n").append(profile);
    if (!siblings.isEmpty()) user.append("\nOther answers already written for this topic:\n").append(String.join("\n", siblings));

    var schema = Schema.obj(
        "main", Schema.str("Main answer"),
        "why", Schema.str("Reason part starting with 'Why?', or empty string"),
        "phrases", Schema.arr(Schema.obj("text", Schema.str(null), "meaning_vi", Schema.str(null)), null),
        "facts_used", Schema.arr(Schema.obj("key", Schema.str("profile key in square brackets"),
            "quote", Schema.str("exact words from the answer")), null),
        "new_facts", Schema.arr(Schema.obj("label_vi", Schema.str(null), "value_vi", Schema.str(null),
            "category", Schema.str("PLACE, HOME, FAMILY, WORK, STUDY, ROUTINE, HOBBY, EXPERIENCE, PREFERENCE or OTHER"),
            "quote", Schema.str("exact words from the answer")), null));
    GeminiClient.Result r = ai.json("ANSWER_SUGGEST", system, List.of(new GeminiClient.Text(user.toString())), schema, 0.7);
    JsonNode d = r.data();
    String main = d.path("main").asText("").trim();
    String why = d.path("why").asText("").trim();
    if (main.isEmpty()) throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY, "AI trả câu mẫu rỗng");
    String whyOrNull = why.isEmpty() || q.part().equals("P2") || q.part().equals("P3") ? null : why;
    String allText = main + " " + (whyOrNull == null ? "" : whyOrNull);

    Map<String, Long> keyToId = new HashMap<>();
    for (var f : facts) keyToId.put((String) f.get("key"), (Long) f.get("id"));

    tx.executeWithoutResult(st -> {
      if (current.isPresent()) {
        db.sql("update speaking_sample set is_current = false, updated_at = now() where id = :id")
            .param("id", current.get()[0]).update();
      }
      long sid = db.sql("""
          insert into speaking_sample (question_id, main_md, why_md, word_count, phrases, origin, status, is_current, ai_call_id)
          values (:q, :m, :w, :n, cast(:p as jsonb), 'AI', 'AI_SUGGESTED', true, :a) returning id
          """).param("q", questionId).param("m", main).param("w", whyOrNull).param("n", words(main) + words(whyOrNull))
          .param("p", json.write(d.path("phrases"))).param("a", r.aiCallId()).query(Long.class).single();
      for (JsonNode u : d.path("facts_used")) {
        String key = u.path("key").asText("").replaceAll("[\\[\\]]", "").trim();
        String quote = u.path("quote").asText("").trim();
        Long fid = keyToId.get(key);
        if (fid != null && !quote.isEmpty() && allText.contains(quote)) linkFact(sid, fid, quote);
      }
      int ord = db.sql("select coalesce(max(ord), 100) from profile_fact").query(Integer.class).single();
      for (JsonNode nf : d.path("new_facts")) {
        String label = nf.path("label_vi").asText("").trim();
        String value = nf.path("value_vi").asText("").trim();
        String quote = nf.path("quote").asText("").trim();
        if (label.isEmpty() || value.isEmpty()) continue;
        String cat = nf.path("category").asText("OTHER").trim().toUpperCase();
        if (!List.of("PLACE", "HOME", "FAMILY", "WORK", "STUDY", "ROUTINE", "HOBBY", "EXPERIENCE", "PREFERENCE", "OTHER")
            .contains(cat)) cat = "OTHER";
        String key = "ai_" + Text.slug(label).replace('-', '_');
        Long fid = db.sql("select id from profile_fact where key = :k").param("k", key).query(Long.class).optional().orElse(null);
        if (fid == null) {
          fid = db.sql("""
              insert into profile_fact (key, category, label, value, status, ord) values (:k, :c, :l, :v, 'AI_GUESS', :o)
              returning id
              """).param("k", key).param("c", cat).param("l", label).param("v", value).param("o", ++ord)
              .query(Long.class).single();
        }
        if (!quote.isEmpty() && allText.contains(quote)) linkFact(sid, fid, quote);
      }
    });
    return sampleFor(questionId);
  }

  private void linkFact(long sampleId, long factId, String quote) {
    db.sql("insert into speaking_sample_fact (sample_id, fact_id, quote) values (:s, :f, :q) on conflict do nothing")
        .param("s", sampleId).param("f", factId).param("q", quote).update();
  }

  /** Viết mẫu cho mọi câu chưa có mẫu trong chủ đề (tuần tự, tối đa 15 câu một lần). */
  public Map<String, Object> generateTopic(long topicId) {
    List<Long> missing = db.sql("""
        select q.id from speaking_question q where q.topic_id = :t and not q.hidden
          and not exists (select 1 from speaking_sample s where s.question_id = q.id and s.is_current and not s.hidden)
        order by q.ord limit 15
        """).param("t", topicId).query(Long.class).list();
    int done = 0;
    String error = null;
    for (Long qid : missing) {
      try {
        generateSample(qid, false);
        done++;
      } catch (ApiException e) {
        error = e.getMessage();
        break;
      }
    }
    Map<String, Object> out = topic(topicId);
    out.put("generated", done);
    if (error != null) out.put("error", error);
    return out;
  }

  // ===================== Hồ sơ và nguyên tắc =====================

  public Map<String, Object> profile() {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("facts", db.sql("""
        select f.id, f.key, f.category, f.label, f.value, f.status,
          (select count(distinct sf.sample_id) from speaking_sample_fact sf join speaking_sample s on s.id = sf.sample_id
            where sf.fact_id = f.id and s.is_current and not s.hidden) as used
        from profile_fact f order by f.status desc, f.ord, f.id
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("key", rs.getString(2));
          m.put("category", rs.getString(3));
          m.put("label", rs.getString(4));
          m.put("value", rs.getString(5));
          m.put("status", rs.getString(6));
          m.put("used", rs.getInt(7));
          return m;
        }).list());
    out.put("rules", rulesText());
    out.put("aiReady", ai.configured());
    return out;
  }

  public Map<String, String> rulesText() {
    String raw = db.sql("select speaking_rules::text from app_settings where id = 1").query(String.class).single();
    JsonNode t = json.read(raw).path("text");
    Map<String, String> out = new LinkedHashMap<>();
    for (String p : List.of("P1", "P2", "P3")) out.put(p, t.path(p).asText(""));
    return out;
  }

  public Map<String, String> saveRules(Map<String, String> rules) {
    Map<String, String> clean = new LinkedHashMap<>();
    for (String p : List.of("P1", "P2", "P3")) clean.put(p, rules.getOrDefault(p, "").trim());
    db.sql("update app_settings set speaking_rules = jsonb_set(speaking_rules, '{text}', cast(:t as jsonb)), updated_at = now() where id = 1")
        .param("t", json.write(clean)).update();
    return rulesText();
  }

  /** Sửa hoặc xác nhận dữ kiện. Đổi nội dung thì các câu mẫu dùng dữ kiện đó cần xem lại. */
  public Map<String, Object> updateFact(long id, String label, String value, String status) {
    var old = db.sql("select value from profile_fact where id = :id").param("id", id).query(String.class).optional()
        .orElseThrow(() -> ApiException.notFound("dữ kiện"));
    String v = value == null || value.isBlank() ? old : value.trim();
    String st = status == null ? "CONFIRMED" : status;
    if (!List.of("CONFIRMED", "AI_GUESS").contains(st)) throw ApiException.bad("Trạng thái không hợp lệ");
    tx.executeWithoutResult(s -> {
      db.sql("""
          update profile_fact set value = :v, label = coalesce(:l, label), status = :st, updated_at = now() where id = :id
          """).param("v", v).param("l", label == null || label.isBlank() ? null : label.trim()).param("st", st)
          .param("id", id).update();
      if (!v.equals(old)) {
        db.sql("""
            update speaking_sample set status = 'NEEDS_REVIEW', updated_at = now()
            where id in (select sample_id from speaking_sample_fact where fact_id = :f) and is_current
            """).param("f", id).update();
      }
    });
    return profile();
  }

  public Map<String, Object> addFact(String category, String label, String value) {
    if (label == null || label.isBlank() || value == null || value.isBlank()) throw ApiException.bad("Cần nhập tên và nội dung");
    String cat = category == null ? "OTHER" : category;
    String key = "me_" + Text.slug(label).replace('-', '_');
    int ord = db.sql("select coalesce(max(ord), 0) + 1 from profile_fact").query(Integer.class).single();
    db.sql("""
        insert into profile_fact (key, category, label, value, status, ord) values (:k, :c, :l, :v, 'CONFIRMED', :o)
        on conflict (key) do update set value = excluded.value, status = 'CONFIRMED', updated_at = now()
        """).param("k", key).param("c", cat).param("l", label.trim()).param("v", value.trim()).param("o", ord).update();
    return profile();
  }

  public Map<String, Object> deleteFact(long id) {
    tx.executeWithoutResult(s -> {
      db.sql("""
          update speaking_sample set status = 'NEEDS_REVIEW', updated_at = now()
          where id in (select sample_id from speaking_sample_fact where fact_id = :f) and is_current
          """).param("f", id).update();
      db.sql("delete from speaking_sample_fact where fact_id = :f").param("f", id).update();
      db.sql("delete from profile_fact where id = :f").param("f", id).update();
    });
    return profile();
  }

  // ===================== Luyện trả lời =====================

  public Map<String, Object> startPractice(long topicId, String mode) {
    db.sql("select id from speaking_topic where id = :t").param("t", topicId).query(Long.class).optional()
        .orElseThrow(() -> ApiException.notFound("chủ đề"));
    long id = db.sql("insert into speaking_practice (topic_id, mode) values (:t, :m) returning id")
        .param("t", topicId).param("m", "READ".equals(mode) ? "READ" : "QA").query(Long.class).single();
    return Map.of("id", id);
  }

  public Map<String, Object> finishPractice(long id, int activeSeconds) {
    int n = db.sql("update speaking_practice set finished_at = now() where id = :id and finished_at is null")
        .param("id", id).update();
    if (n > 0) clock.record(Math.min(activeSeconds, 4 * 3600), 1, 0);
    return Map.of("id", id, "finished", true);
  }

  /** Lưu câu trả lời (chữ + ghi âm nếu có), rồi chấm AI. Chấm lỗi vẫn giữ bài để chấm lại sau. */
  public Map<String, Object> submit(long questionId, Long practiceId, String text, Integer durationSec,
                                    boolean sampleSeen, MultipartFile audio) {
    qinfo(questionId);
    String answer = text == null ? "" : text.trim();
    if (answer.isEmpty()) throw ApiException.bad("Chưa có câu trả lời. Nói hoặc gõ câu trả lời trước khi nộp.");
    Long mediaId = audio == null || audio.isEmpty() ? null : saveRecording(audio, durationSec);
    long subId = db.sql("""
        insert into speaking_submission (question_id, practice_id, recording_id, text_answer, transcript, duration_sec,
          sample_seen, status)
        values (:q, :p, :m, :t, :t, :d, :seen, 'SAVED') returning id
        """).param("q", questionId).param("p", practiceId).param("m", mediaId).param("t", answer)
        .param("d", durationSec).param("seen", sampleSeen).query(Long.class).single();
    if (durationSec != null && durationSec > 0) clock.record(Math.min(durationSec, 600), 0, 0);
    return grade(subId);
  }

  public Map<String, Object> grade(long submissionId) {
    var sub = db.sql("select question_id, text_answer, duration_sec from speaking_submission where id = :id")
        .param("id", submissionId).query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3)})
        .optional().orElseThrow(() -> ApiException.notFound("bài nói"));
    QInfo q = qinfo((Long) sub[0]);
    String rules = rulesText().getOrDefault(q.part(), "");
    String system = """
        You are an experienced IELTS Speaking examiner. Assess ONE answer from a Vietnamese candidate.
        The answer was spoken and turned into text by speech recognition (or typed), so ignore punctuation,
        capitalisation and obvious recognition slips; pronunciation cannot be judged. Estimate bands (0–9, steps
        of 0.5) for Fluency and Coherence, Lexical Resource and Grammatical Range and Accuracy, judging only what
        this single answer shows and being honest rather than generous. Write all feedback in Vietnamese, short
        and concrete. "corrected" is the candidate's own answer with errors fixed and wording made natural,
        keeping their ideas and roughly their length. List at most 6 errors and 4 vocabulary upgrades, quoting
        the candidate's exact words in "original".
        """;
    StringBuilder user = new StringBuilder();
    user.append("Part: ").append(q.part().replace("P", "Part ")).append("\nTopic: ").append(q.topicTitle()).append('\n');
    if (q.cue() != null) user.append("Cue card points: ").append(q.cue()).append('\n');
    user.append("Question: ").append(q.prompt()).append('\n');
    if (sub[2] != null) user.append("Speaking time: ").append(sub[2]).append(" seconds\n");
    user.append("Candidate's answer-length rules (use them for the length comment):\n").append(rules).append("\n\n");
    user.append("Answer:\n").append(sub[1]);
    var schema = Schema.obj(
        "band_fc", Schema.num(null), "band_lr", Schema.num(null), "band_gra", Schema.num(null),
        "summary_vi", Schema.str("2–3 câu nhận xét chung"),
        "length_vi", Schema.str("nhận xét độ dài so với nguyên tắc"),
        "corrected", Schema.str(null),
        "errors", Schema.arr(Schema.obj("original", Schema.str(null), "fix", Schema.str(null),
            "explain_vi", Schema.str(null)), null),
        "upgrades", Schema.arr(Schema.obj("original", Schema.str(null), "better", Schema.str(null),
            "explain_vi", Schema.str(null)), null));
    try {
      GeminiClient.Result r = ai.json("SPEAKING_GRADE", system, List.of(new GeminiClient.Text(user.toString())), schema, 0.2);
      JsonNode d = r.data();
      double fc = band(d.path("band_fc").asDouble());
      double lr = band(d.path("band_lr").asDouble());
      double gra = band(d.path("band_gra").asDouble());
      double overall = band((fc + lr + gra) / 3.0);
      db.sql("""
          update speaking_submission set band_fc = :fc, band_lr = :lr, band_gra = :gra, band_overall = :o,
            feedback = cast(:f as jsonb), ai_call_id = :a, status = 'GRADED' where id = :id
          """).param("fc", fc).param("lr", lr).param("gra", gra).param("o", overall).param("f", json.write(d))
          .param("a", r.aiCallId()).param("id", submissionId).update();
    } catch (ApiException e) {
      db.sql("update speaking_submission set status = 'GRADE_FAILED', feedback = cast(:f as jsonb) where id = :id")
          .param("f", json.write(Map.of("error", e.getMessage()))).param("id", submissionId).update();
    }
    return submission(submissionId);
  }

  public Map<String, Object> submission(long id) {
    return db.sql("""
        select s.id, s.question_id, s.text_answer, s.duration_sec, s.recording_id, s.status, s.band_overall, s.band_fc,
          s.band_lr, s.band_gra, s.feedback::text, s.created_at, s.sample_seen
        from speaking_submission s where s.id = :id
        """).param("id", id).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("questionId", rs.getLong(2));
          m.put("text", rs.getString(3));
          m.put("durationSec", rs.getObject(4));
          m.put("recordingId", rs.getObject(5));
          m.put("status", rs.getString(6));
          m.put("band", rs.getBigDecimal(7));
          m.put("bandFc", rs.getBigDecimal(8));
          m.put("bandLr", rs.getBigDecimal(9));
          m.put("bandGra", rs.getBigDecimal(10));
          m.put("feedback", rs.getString(11) == null ? null : json.read(rs.getString(11)));
          m.put("at", rs.getObject(12, java.time.OffsetDateTime.class));
          m.put("sampleSeen", rs.getBoolean(13));
          return m;
        }).optional().orElseThrow(() -> ApiException.notFound("bài nói"));
  }

  public List<Map<String, Object>> submissions(long questionId) {
    return db.sql("select id from speaking_submission where question_id = :q order by created_at desc limit 10")
        .param("q", questionId).query(Long.class).list().stream().map(this::submission).toList();
  }

  private static double band(double v) {
    double b = Math.round(Math.max(0, Math.min(9, v)) * 2) / 2.0;
    return b;
  }

  private Long saveRecording(MultipartFile audio, Integer durationSec) {
    try {
      byte[] bytes = audio.getBytes();
      String mime = audio.getContentType() == null ? "audio/webm" : audio.getContentType().split(";")[0];
      String ext = mime.contains("ogg") ? "ogg" : mime.contains("mp4") ? "m4a" : "webm";
      LocalDate d = clock.today();
      String rel = "recordings/" + d.getYear() + "/" + String.format("%02d", d.getMonthValue()) + "/" + UUID.randomUUID() + "." + ext;
      Path p = props.data().resolve(rel);
      Files.createDirectories(p.getParent());
      Files.write(p, bytes);
      return db.sql("""
          insert into media_file (kind, path, mime, size_bytes, sha256, duration_sec) values ('RECORDING', :p, :m, :s, :h, :d)
          returning id
          """).param("p", rel).param("m", mime).param("s", (long) bytes.length).param("h", Text.sha256(bytes))
          .param("d", durationSec).query(Long.class).single();
    } catch (IOException e) {
      throw new IllegalStateException("Không lưu được ghi âm", e);
    }
  }

  public record Media(Path path, String mime) {}

  public Media media(long id) {
    var m = db.sql("select path, mime from media_file where id = :id").param("id", id)
        .query((rs, i) -> new Media(props.data().resolve(rs.getString(1)).normalize(), rs.getString(2)))
        .optional().orElseThrow(() -> ApiException.notFound("file"));
    if (!m.path().startsWith(props.data()) || !Files.exists(m.path())) throw ApiException.notFound("file");
    return m;
  }

  private static int words(String s) {
    if (s == null || s.isBlank()) return 0;
    return s.trim().split("\\s+").length;
  }

  /** Dùng ở trang chủ / lịch sử. */
  public List<Map<String, Object>> recent(int limit) {
    List<Map<String, Object>> out = new ArrayList<>();
    db.sql("""
        select s.id, s.created_at, s.band_overall, s.status, q.prompt, q.part, t.id, t.title
        from speaking_submission s join speaking_question q on q.id = s.question_id
        join speaking_topic t on t.id = q.topic_id order by s.created_at desc limit :n
        """).param("n", limit).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong(1));
          m.put("at", rs.getObject(2, java.time.OffsetDateTime.class));
          m.put("band", rs.getBigDecimal(3));
          m.put("status", rs.getString(4));
          m.put("prompt", rs.getString(5));
          m.put("part", rs.getString(6));
          m.put("topicId", rs.getLong(7));
          m.put("topicTitle", rs.getString(8));
          return out.add(m);
        }).list();
    return out;
  }
}
