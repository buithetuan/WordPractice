package com.wordpractice.importer;

import com.wordpractice.common.Json;
import com.wordpractice.common.Text;
import com.wordpractice.importer.SourceUpsert.JsonValue;
import com.wordpractice.importer.SourceUpsert.Outcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nhập Speaking: bộ đề dự đoán theo quý (mỗi file một bộ đề) rồi câu mẫu từ biên bản luyện,
 * ghép câu mẫu vào câu hỏi theo nội dung câu hỏi. Câu mẫu bạn đã sửa tay hoặc do AI viết không bị ghi đè.
 */
@Component
public class SpeakingImport {
  public static final String DIR = "Speaking";

  /** Cụm chữ trong câu mẫu dùng dữ kiện hồ sơ (để gạch chân chi tiết chưa xác nhận). */
  static final Map<String, List<String>> FACT_PHRASES = Map.ofEntries(
      Map.entry("home_floors", List.of("three floors")),
      Map.entry("sibling", List.of("younger brother")),
      Map.entry("study_hours", List.of("30 hours")),
      Map.entry("transport", List.of("by motorbike", "my motorbike", "on a motorbike")),
      Map.entry("sleep", List.of("sleep about six to seven hours")),
      Map.entry("dinner_time", List.of("7 pm")),
      Map.entry("food_dislike", List.of("bitter melon")),
      Map.entry("collection", List.of("toy cars")),
      Map.entry("first_computer", List.of("ten years old")),
      Map.entry("lost_keys", List.of("left my keys at a café", "left my keys")),
      Map.entry("shoe_brand", List.of("Nike")),
      Map.entry("car_brand", List.of("Toyota")),
      Map.entry("travel_frequency", List.of("a few times a year")),
      Map.entry("longest_trip", List.of("About a week", "central region")),
      Map.entry("dream_destinations", List.of("Japan", "Tokyo and Kyoto", "Ha Giang")));

  public record Counts(int files, int added, int updated, int hidden, int conflicts) {}

  /** Ghi lỗi nhập; ImportService truyền vào để dùng chung bảng import_issue. */
  public interface Issues {
    void add(Long fileId, String ref, String severity, String entity, Long entityId, String msg);
  }

  private final JdbcClient db;
  private final TransactionTemplate tx;
  private final SourceUpsert upsert;
  private final Json json;

  public SpeakingImport(JdbcClient db, TransactionTemplate tx, SourceUpsert upsert, Json json) {
    this.db = db;
    this.tx = tx;
    this.upsert = upsert;
    this.json = json;
  }

  private static final class C {
    int files, added, updated, hidden, conflicts;

    void count(Outcome o) {
      switch (o) {
        case ADDED -> added++;
        case UPDATED -> updated++;
        case CONFLICT -> conflicts++;
        case UNCHANGED -> { }
      }
    }
  }

  static boolean isDeck(String name) {
    String n = Normalizer.normalize(name, Normalizer.Form.NFC).toUpperCase();
    return n.endsWith(".PDF") && n.contains("SPEAKING") && (n.contains("QUÝ") || n.contains("QUY "));
  }

  static boolean isNotes(String name) {
    String n = Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase();
    return n.endsWith(".pdf") && n.startsWith("tổng hợp luyện") && n.contains("speaking");
  }

  /** Nhập mọi file Speaking; trả về đường dẫn đã thấy để ImportService đánh dấu file mất. */
  public Counts run(long runId, Path root, boolean force, Set<String> seenPaths, Issues issues) throws IOException {
    C c = new C();
    Path dir = root.resolve(DIR);
    if (!Files.isDirectory(dir)) return new Counts(0, 0, 0, 0, 0);
    List<Path> decks = new ArrayList<>();
    List<Path> notes = new ArrayList<>();
    try (Stream<Path> s = Files.list(dir)) {
      s.sorted().forEach(p -> {
        String n = p.getFileName().toString();
        if (isDeck(n)) decks.add(p);
        else if (isNotes(n)) notes.add(p);
      });
    }
    // Câu mẫu ghép theo câu hỏi trong bộ đề: bộ đề đổi thì nhập lại câu mẫu.
    boolean deckChanged = false;
    for (Path p : decks) {
      String rel = root.relativize(p).toString().replace('\\', '/');
      seenPaths.add(rel);
      c.files++;
      try {
        deckChanged |= importDeck(runId, p, rel, force, c, issues);
      } catch (Exception e) {
        issues.add(fileId(rel), null, "ERROR", null, null, "Không đọc được bộ đề Speaking: " + e.getMessage());
      }
    }
    for (Path p : notes) {
      String rel = root.relativize(p).toString().replace('\\', '/');
      seenPaths.add(rel);
      c.files++;
      try {
        importNotes(runId, p, rel, force || deckChanged, c, issues);
      } catch (Exception e) {
        issues.add(fileId(rel), null, "ERROR", null, null, "Không đọc được câu mẫu Speaking: " + e.getMessage());
      }
    }
    return new Counts(c.files, c.added, c.updated, c.hidden, c.conflicts);
  }

  private Long fileId(String rel) {
    return db.sql("select id from source_file where path = :p").param("p", rel).query(Long.class).optional().orElse(null);
  }

  /** File không đổi và đã nhập: chỉ đánh dấu còn hoạt động. */
  private boolean unchanged(String rel, String sha, long runId) {
    var existing = db.sql("select id, sha256, last_run_id from source_file where path = :p").param("p", rel)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3)}).optional();
    if (existing.isPresent() && sha.equals(existing.get()[1]) && existing.get()[2] != null) {
      db.sql("update source_file set status = 'ACTIVE', last_run_id = :r where id = :id")
          .param("r", runId).param("id", existing.get()[0]).update();
      return true;
    }
    return false;
  }

  private long saveFile(String rel, String sha, long size, long runId) {
    return db.sql("""
        insert into source_file (path, sha256, size_bytes, status, last_run_id, updated_at)
        values (:p, :s, :z, 'ACTIVE', :r, now())
        on conflict (path) do update set sha256 = excluded.sha256, size_bytes = excluded.size_bytes,
          status = 'ACTIVE', last_run_id = excluded.last_run_id, updated_at = now()
        returning id
        """).param("p", rel).param("s", sha).param("z", size).param("r", runId).query(Long.class).single();
  }

  // ===================== Bộ đề =====================

  private boolean importDeck(long runId, Path file, String rel, boolean force, C c, Issues issues) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    String sha = Text.sha256(bytes);
    if (!force && unchanged(rel, sha, runId)) return false;
    String fallback = file.getFileName().toString().replaceAll("(?i)\\.pdf$", "");
    SpeakingDeckParser.Deck deck = new SpeakingDeckParser().parse(bytes, fallback);

    tx.executeWithoutResult(status -> {
      long fileId = saveFile(rel, sha, bytes.length, runId);
      for (String w : deck.warnings()) issues.add(fileId, null, "WARNING", "speaking_topic", null, w);

      Map<String, Object> sv = new LinkedHashMap<>();
      sv.put("title", deck.title());
      sv.put("period_from", deck.from());
      sv.put("period_to", deck.to());
      var set = upsert.upsert("speaking_set", fileId, "set", Text.sha256(json.write(
          List.of(deck.title(), String.valueOf(deck.from()), String.valueOf(deck.to())))), sv);
      c.count(set.outcome());
      long setId = set.id();

      Set<String> seenTopics = new HashSet<>();
      Set<String> seenQs = new HashSet<>();
      for (SpeakingDeckParser.Topic t : deck.topics()) {
        int kindOrd = switch (t.kind()) {
          case "P1_FRAME" -> 0;
          case "P1_TOPIC" -> 1000;
          default -> 2000;
        };
        Map<String, Object> tv = new LinkedHashMap<>();
        tv.put("set_id", setId);
        tv.put("kind", t.kind());
        tv.put("no", t.no());
        tv.put("title", t.title());
        tv.put("intro", t.intro());
        tv.put("cue_points", t.cue().isEmpty() ? null : new JsonValue(json.write(t.cue())));
        tv.put("ord", kindOrd + t.no());
        String tRef = "topic:" + t.kind() + ":" + t.no();
        seenTopics.add(tRef);
        var topic = upsert.upsert("speaking_topic", fileId, tRef,
            Text.sha256(json.write(List.of(t.title(), String.valueOf(t.intro()), t.cue()))), tv);
        c.count(topic.outcome());

        Map<String, Integer> dup = new HashMap<>();
        int ord = 0;
        for (SpeakingDeckParser.Question q : t.questions()) {
          String norm = SpeakingDeckParser.promptNorm(q.prompt());
          String key = "q:" + t.kind() + ":" + t.no() + ":" + q.part() + ":" + shortSlug(norm);
          int d = dup.merge(key, 1, Integer::sum);
          String ref = d == 1 ? key : key + "~" + d;
          seenQs.add(ref);
          Map<String, Object> qv = new LinkedHashMap<>();
          qv.put("topic_id", topic.id());
          qv.put("part", q.part());
          qv.put("branch", q.branch());
          qv.put("prompt", q.prompt());
          qv.put("prompt_norm", norm);
          qv.put("origin", "SOURCE");
          qv.put("prep_sec", q.part().equals("P2") ? 60 : 0);
          qv.put("speak_sec", switch (q.part()) {
            case "P2" -> 120;
            case "P3" -> 60;
            default -> 30;
          });
          ord += 10;
          qv.put("ord", ord);
          var qr = upsert.upsert("speaking_question", fileId, ref,
              Text.sha256(json.write(List.of(q.prompt(), String.valueOf(q.branch()), q.part(), ord))), qv);
          c.count(qr.outcome());
          if (qr.outcome() == Outcome.CONFLICT) {
            db.sql("update speaking_question set ord = :o where id = :id").param("o", ord).param("id", qr.id()).update();
          }
        }
      }
      c.hidden += hideMissing("speaking_question", fileId, seenQs);
      c.hidden += hideMissing("speaking_topic", fileId, seenTopics);
    });
    return true;
  }

  // ===================== Câu mẫu =====================

  private record Q(long id, long topicId, String kind, String topicTitle, String norm, int ord, Set<String> tokens) {}

  private void importNotes(long runId, Path file, String rel, boolean force, C c, Issues issues) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    String sha = Text.sha256(bytes);
    if (!force && unchanged(rel, sha, runId)) return;
    List<SpeakingNotesParser.Row> rows = new SpeakingNotesParser().parse(bytes);

    tx.executeWithoutResult(status -> {
      long fileId = saveFile(rel, sha, bytes.length, runId);
      Long setId = db.sql("""
          select id from speaking_set where not hidden and not archived
          order by period_from desc nulls last, id desc limit 1
          """).query(Long.class).optional().orElse(null);
      if (setId == null) {
        issues.add(fileId, null, "WARNING", "speaking_sample", null, "Chưa có bộ đề Speaking để ghép câu mẫu");
        return;
      }
      List<Q> qs = db.sql("""
          select q.id, q.topic_id, t.kind, t.title, q.prompt_norm, q.ord
          from speaking_question q join speaking_topic t on t.id = q.topic_id
          where t.set_id = :s and not q.hidden and not t.hidden and q.part = 'P1' and q.origin = 'SOURCE'
          order by t.ord, q.ord
          """).param("s", setId)
          .query((rs, i) -> new Q(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
              rs.getInt(6), tokens(rs.getString(5))))
          .list();
      Map<String, Long> factIds = new HashMap<>();
      db.sql("select key, id from profile_fact").query((rs, i) -> factIds.put(rs.getString(1), rs.getLong(2))).list();

      Set<String> seenQs = new HashSet<>();
      Set<String> seenSamples = new HashSet<>();
      Set<Long> sampled = new HashSet<>();
      Map<Long, Integer> extraCount = new HashMap<>();
      Map<String, Integer> dup = new HashMap<>();
      Q last = null;

      for (SpeakingNotesParser.Row r : rows) {
        String norm = SpeakingDeckParser.promptNorm(r.question());
        Q m = r.extraMarked() ? null : best(qs, norm, last);
        long questionId;
        if (m != null && !sampled.contains(m.id())) {
          questionId = m.id();
          last = m;
        } else {
          // Câu hỏi thêm: gắn vào chủ đề của câu trước, hoặc chủ đề ghi ở tiêu đề "Câu mở rộng của chủ đề …".
          Q parent = m != null ? m : last;
          Long topicId = null;
          if (!r.extraMarked() && m == null && r.extraTopic() != null) {
            topicId = qs.stream().filter(q -> q.kind().equals("P1_TOPIC") && q.topicTitle().equalsIgnoreCase(r.extraTopic()))
                .map(Q::topicId).findFirst().orElse(null);
            parent = null;
          }
          if (topicId == null && parent != null) topicId = parent.topicId();
          if (topicId == null) {
            issues.add(fileId, null, "WARNING", "speaking_sample", null,
                "Không ghép được câu mẫu với câu hỏi nào: " + r.question());
            continue;
          }
          if (!r.extraMarked() && m == null && r.extraTopic() == null) {
            issues.add(fileId, null, "WARNING", "speaking_question", null,
                "Câu trong biên bản không có trong bộ đề, thêm làm câu mở rộng: " + r.question());
          }
          long anchor = parent == null ? -topicId : parent.id();
          int k = extraCount.merge(anchor, 1, Integer::sum);
          int ord = parent == null ? 900 + k : parent.ord() + k;
          String ref = "extra:" + shortSlug(norm);
          seenQs.add(ref);
          Map<String, Object> qv = new LinkedHashMap<>();
          qv.put("topic_id", topicId);
          qv.put("part", "P1");
          qv.put("prompt", r.question());
          qv.put("prompt_norm", norm);
          qv.put("origin", "EXTRA");
          qv.put("parent_id", parent == null ? null : parent.id());
          qv.put("prep_sec", 0);
          qv.put("speak_sec", 30);
          qv.put("ord", ord);
          var qr = upsert.upsert("speaking_question", fileId, ref,
              Text.sha256(json.write(List.of(r.question(), topicId, String.valueOf(qv.get("parent_id")), ord))), qv);
          c.count(qr.outcome());
          questionId = qr.id();
        }
        sampled.add(questionId);

        String key = "sample:" + shortSlug(norm);
        int d = dup.merge(key, 1, Integer::sum);
        String ref = d == 1 ? key : key + "~" + d;
        seenSamples.add(ref);
        saveSample(fileId, ref, questionId, r, factIds, c, issues);
      }
      c.hidden += hideMissing("speaking_question", fileId, seenQs);
      c.hidden += hideMissing("speaking_sample", fileId, seenSamples);
      db.sql("update speaking_sample set is_current = false where source_file_id = :f and hidden")
          .param("f", fileId).update();
    });
  }

  private void saveSample(long fileId, String ref, long questionId, SpeakingNotesParser.Row r,
                          Map<String, Long> factIds, C c, Issues issues) {
    String hash = Text.sha256(json.write(Arrays.asList(r.main(), r.why(), questionId)));
    int words = wordCount(r.main()) + wordCount(r.why());
    var existing = db.sql("select id, source_hash, edited_by_owner from speaking_sample where source_file_id = :f and source_ref = :r")
        .param("f", fileId).param("r", ref)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getBoolean(3)}).optional();
    Long currentOther = db.sql("""
        select id from speaking_sample where question_id = :q and is_current
          and not (source_file_id is not distinct from :f and source_ref = :r)
        """).param("q", questionId).param("f", fileId).param("r", ref).query(Long.class).optional().orElse(null);
    long sampleId;
    if (existing.isEmpty()) {
      if (currentOther != null) return; // câu đã có mẫu do bạn sửa hoặc AI viết: giữ bản đó
      sampleId = db.sql("""
          insert into speaking_sample (question_id, main_md, why_md, word_count, origin, status, is_current,
            source_file_id, source_ref, source_hash)
          values (:q, :m, :w, :n, 'IMPORTED', 'CONFIRMED', true, :f, :r, :h) returning id
          """).param("q", questionId).param("m", r.main()).param("w", r.why()).param("n", words)
          .param("f", fileId).param("r", ref).param("h", hash).query(Long.class).single();
      c.added++;
    } else {
      sampleId = (Long) existing.get()[0];
      boolean edited = (Boolean) existing.get()[2];
      if (hash.equals(existing.get()[1])) {
        db.sql("update speaking_sample set hidden = false where id = :id and hidden").param("id", sampleId).update();
        return;
      }
      if (edited) {
        c.conflicts++;
        issues.add(fileId, ref, "CONFLICT", "speaking_sample", sampleId,
            "Câu mẫu trong tài liệu đã đổi nhưng bạn đã sửa tay, giữ bản đã sửa");
        return;
      }
      boolean current = currentOther == null;
      db.sql("""
          update speaking_sample set question_id = :q, main_md = :m, why_md = :w, word_count = :n,
            is_current = :cur, source_hash = :h, hidden = false, updated_at = now() where id = :id
          """).param("q", questionId).param("m", r.main()).param("w", r.why()).param("n", words)
          .param("cur", current).param("h", hash).param("id", sampleId).update();
      c.updated++;
    }
    linkFacts(sampleId, (r.main() + " " + (r.why() == null ? "" : r.why())), factIds);
  }

  /** Ghi lại dữ kiện hồ sơ mà câu mẫu dùng, theo các cụm chữ đã biết. */
  void linkFacts(long sampleId, String text, Map<String, Long> factIds) {
    db.sql("delete from speaking_sample_fact where sample_id = :s").param("s", sampleId).update();
    for (var e : FACT_PHRASES.entrySet()) {
      Long factId = factIds.get(e.getKey());
      if (factId == null) continue;
      for (String phrase : e.getValue()) {
        Matcher m = Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b", Pattern.CASE_INSENSITIVE).matcher(text);
        if (m.find()) {
          db.sql("insert into speaking_sample_fact (sample_id, fact_id, quote) values (:s, :f, :q) on conflict do nothing")
              .param("s", sampleId).param("f", factId).param("q", m.group()).update();
          break;
        }
      }
    }
  }

  /** Câu hỏi trong bộ đề khớp nhất: trùng hẳn, hoặc ≥ 80% số từ của câu trong biên bản có trong câu đề. */
  private static Q best(List<Q> qs, String norm, Q last) {
    for (Q q : qs) if (q.norm().equals(norm) && (last == null || q.topicId() == last.topicId())) return q;
    for (Q q : qs) if (q.norm().equals(norm)) return q;
    Set<String> a = tokens(norm);
    if (a.size() < 3) return null;
    Q best = null;
    double bestScore = 0;
    for (Q q : qs) {
      Set<String> inter = new HashSet<>(a);
      inter.retainAll(q.tokens());
      double score = inter.size() / (double) a.size()
          - 0.001 * Math.abs(q.tokens().size() - a.size())
          + (last != null && q.topicId() == last.topicId() ? 0.01 : 0);
      if (score > bestScore) {
        bestScore = score;
        best = q;
      }
    }
    return bestScore >= 0.8 ? best : null;
  }

  private static Set<String> tokens(String norm) {
    return new HashSet<>(Arrays.asList(norm.split(" ")));
  }

  static int wordCount(String s) {
    if (s == null || s.isBlank()) return 0;
    return s.trim().split("\\s+").length;
  }

  private static String shortSlug(String s) {
    String slug = Text.slug(s);
    return slug.length() > 80 ? slug.substring(0, 80) : slug;
  }

  private int hideMissing(String table, long fileId, Set<String> seen) {
    List<Object[]> rows = db.sql("select id, source_ref from " + table + " where source_file_id = :f and not hidden")
        .param("f", fileId).query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}).list();
    int n = 0;
    for (Object[] r : rows) {
      if (!seen.contains((String) r[1])) {
        db.sql("update " + table + " set hidden = true where id = :id").param("id", r[0]).update();
        n++;
      }
    }
    return n;
  }
}
