package com.wordpractice.importer;

import com.wordpractice.common.Json;
import com.wordpractice.common.Text;
import com.wordpractice.importer.SourceUpsert.JsonValue;
import com.wordpractice.importer.SourceUpsert.Outcome;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sinh câu luyện từ vựng (đáp án DERIVED) từ bảng từ hiện có trong DB, nên bản sửa tay của
 * chủ dự án luôn được dùng. Mỗi bài có 4 nhóm: chọn nghĩa, chọn từ theo nghĩa, điền từ vào câu
 * ví dụ, gõ từ theo nghĩa. Lúc luyện, mỗi từ lấy ngẫu nhiên một câu.
 */
@Component
public class QuestionGenerator {

  public static final String MEANING = "VOCAB_MEANING";
  public static final String WORD = "VOCAB_WORD";
  public static final String GAP = "VOCAB_GAP";
  public static final String SPELL = "VOCAB_SPELL";

  private static final Map<String, String> INSTRUCTION = Map.of(
      MEANING, "Chọn nghĩa đúng",
      WORD, "Chọn từ đúng với nghĩa",
      GAP, "Chọn từ điền vào chỗ trống",
      SPELL, "Gõ từ tiếng Anh theo nghĩa");

  public static final String BLANK = "_____";

  record E(long id, String ref, String headword, String pos, String type, String meaning, String example) {}

  public record Counts(int added, int updated, int hidden) {}

  private final JdbcClient db;
  private final SourceUpsert upsert;
  private final Json json;

  public QuestionGenerator(JdbcClient db, SourceUpsert upsert, Json json) {
    this.db = db;
    this.upsert = upsert;
    this.json = json;
  }

  /** Sinh lại câu luyện cho mọi bài của một chủ đề. Câu không còn dùng thì ẩn. */
  public Counts generateForTrack(long trackId) {
    Long fileId = db.sql("select source_file_id from track where id = :t").param("t", trackId)
        .query(Long.class).optional().orElse(null);
    if (fileId == null) return new Counts(0, 0, 0);

    List<E> pool = db.sql("""
        select distinct e.id, e.source_ref, e.headword, e.pos, e.entry_type, e.meaning_vi, e.example_en
        from vocab_entry e
        join lesson_vocab lv on lv.entry_id = e.id
        join lesson l on l.id = lv.lesson_id
        where l.track_id = :t and not e.hidden and not l.hidden
        """).param("t", trackId).query(this::row).list();

    record L(long id, String slug) {}
    List<L> lessons = db.sql("select id, slug from lesson where track_id = :t and not hidden order by ord")
        .param("t", trackId).query((rs, i) -> new L(rs.getLong(1), rs.getString(2))).list();

    int added = 0;
    int updated = 0;
    Set<Long> keepGroups = new HashSet<>();
    Set<Long> keepQuestions = new HashSet<>();

    for (L lesson : lessons) {
      List<E> entries = db.sql("""
          select e.id, e.source_ref, e.headword, e.pos, e.entry_type, e.meaning_vi, e.example_en
          from lesson_vocab lv join vocab_entry e on e.id = lv.entry_id
          where lv.lesson_id = :l and not e.hidden order by lv.ord
          """).param("l", lesson.id()).query(this::row).list();
      if (entries.isEmpty()) continue;

      int gOrd = 0;
      for (String qtype : List.of(GAP, MEANING, WORD, SPELL)) {
        String groupRef = "lesson:" + lesson.slug() + "/g:" + qtype;
        Map<String, Object> gv = new LinkedHashMap<>();
        gv.put("lesson_id", lesson.id());
        gv.put("qtype", qtype);
        gv.put("instruction_md", INSTRUCTION.get(qtype));
        gv.put("ord", gOrd++);
        var g = upsert.upsert("question_group", fileId, groupRef,
            Text.sha256(json.write(gv)), gv);
        keepGroups.add(g.id());

        int qOrd = 0;
        for (E e : entries) {
          Map<String, Object> qv = build(qtype, e, pool);
          if (qv == null) continue;
          qv.put("group_id", g.id());
          qv.put("ord", qOrd++);
          String ref = "lesson:" + lesson.slug() + "/q:" + qtype + ":" + e.ref();
          String hash = Text.sha256(json.write(qv.entrySet().stream()
              .map(x -> x.getKey() + "=" + (x.getValue() instanceof JsonValue j ? j.json() : x.getValue()))
              .toList()));
          var q = upsert.upsert("question", fileId, ref, hash, qv);
          keepQuestions.add(q.id());
          if (q.outcome() == Outcome.ADDED) added++;
          else if (q.outcome() == Outcome.UPDATED) updated++;
        }
      }
    }

    // Ẩn nhóm/câu sinh tự động của chủ đề này mà lần sinh này không còn tạo ra.
    List<Long> oldQuestions = db.sql("""
        select q.id from question q join question_group g on g.id = q.group_id
        join lesson l on l.id = g.lesson_id
        where l.track_id = :t and q.answer_status = 'DERIVED' and not q.hidden
        """).param("t", trackId).query(Long.class).list();
    int hidden = 0;
    for (Long id : oldQuestions) {
      if (!keepQuestions.contains(id)) {
        db.sql("update question set hidden = true where id = :id").param("id", id).update();
        hidden++;
      }
    }
    List<Long> oldGroups = db.sql("""
        select g.id from question_group g join lesson l on l.id = g.lesson_id
        where l.track_id = :t and g.qtype like 'VOCAB_%' and not g.hidden
        """).param("t", trackId).query(Long.class).list();
    for (Long id : oldGroups) {
      if (!keepGroups.contains(id)) {
        db.sql("update question_group set hidden = true where id = :id").param("id", id).update();
      }
    }
    return new Counts(added, updated, hidden);
  }

  private E row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
    String ref = rs.getString(2);
    String shortRef = ref == null ? String.valueOf(rs.getLong(1)) : ref.substring(ref.lastIndexOf('/') + 1);
    return new E(rs.getLong(1), shortRef, rs.getString(3), rs.getString(4), rs.getString(5),
        rs.getString(6), firstLine(rs.getString(7)));
  }

  /** Bộ Forum lưu 2 câu ví dụ, mỗi câu một dòng: câu điền chỗ trống dùng câu đầu. */
  static String firstLine(String s) {
    if (s == null) return null;
    int nl = s.indexOf("\n");
    return nl < 0 ? s : s.substring(0, nl);
  }

  private Map<String, Object> build(String qtype, E e, List<E> pool) {
    Map<String, Object> v = new LinkedHashMap<>();
    v.put("vocab_entry_id", e.id());
    v.put("answer_status", "DERIVED");
    v.put("pos_hint", e.pos());
    switch (qtype) {
      case MEANING -> {
        List<String> opts = distractors(e, pool, E::meaning, false);
        if (opts.isEmpty()) return null;
        choice(v, e.headword(), e.meaning(), opts, e.id() * 31 + 1);
      }
      case WORD -> {
        List<String> opts = distractors(e, pool, E::headword, true);
        if (opts.isEmpty()) return null;
        choice(v, e.meaning(), e.headword(), opts, e.id() * 31 + 2);
      }
      case GAP -> {
        String gapped = gap(e.example(), e.headword());
        if (gapped == null) return null;
        List<String> opts = distractors(e, pool, E::headword, true);
        if (opts.isEmpty()) return null;
        choice(v, gapped, e.headword(), opts, e.id() * 31 + 3);
      }
      case SPELL -> {
        v.put("prompt_md", e.meaning());
        v.put("options", null);
        v.put("answer_kind", "TEXT");
        v.put("answer", new JsonValue(json.write(Map.of("accept", List.of(e.headword())))));
      }
      default -> throw new IllegalArgumentException(qtype);
    }
    return v;
  }

  private void choice(Map<String, Object> v, String prompt, String correct, List<String> wrong, long seed) {
    List<String> texts = new ArrayList<>(wrong);
    texts.add(correct);
    texts.sort(Comparator.comparingLong(t -> mix(seed, t.hashCode())));
    List<Map<String, String>> options = new ArrayList<>();
    String key = null;
    for (int i = 0; i < texts.size(); i++) {
      String k = String.valueOf((char) ('A' + i));
      options.add(Map.of("key", k, "text", texts.get(i)));
      if (texts.get(i).equals(correct)) key = k;
    }
    v.put("prompt_md", prompt);
    v.put("options", new JsonValue(json.write(options)));
    v.put("answer_kind", "CHOICE");
    v.put("answer", new JsonValue(json.write(Map.of("choice", key))));
  }

  /** 3 phương án nhiễu cố định theo từ (nhập lại không đổi), ưu tiên cùng từ loại / cùng kiểu mục. */
  private List<String> distractors(E e, List<E> pool, java.util.function.Function<E, String> field, boolean samePos) {
    String correct = Text.norm(field.apply(e));
    List<E> cands = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    seen.add(correct);
    for (E c : pool) {
      if (c.id() == e.id()) continue;
      String t = field.apply(c);
      if (t == null) continue;
      cands.add(c);
    }
    cands.sort(Comparator
        .comparingInt((E c) -> samePos ? (eq(c.pos(), e.pos()) ? 0 : 1) + (eq(c.type(), e.type()) ? 0 : 1)
                                       : (eq(c.type(), e.type()) ? 0 : 1))
        .thenComparingLong(c -> mix(e.id(), c.id())));
    List<String> out = new ArrayList<>();
    for (E c : cands) {
      String t = field.apply(c);
      if (seen.add(Text.norm(t))) out.add(t);
      if (out.size() == 3) break;
    }
    return out;
  }

  private static boolean eq(String a, String b) {
    return a != null && a.equals(b);
  }

  private static long mix(long a, long b) {
    long x = a * 0x9E3779B97F4A7C15L ^ (b + 0x632BE59BD9B4E019L);
    x ^= (x >>> 31);
    x *= 0xBF58476D1CE4E5B9L;
    return x ^ (x >>> 29);
  }

  /** Che từ trong câu ví dụ; chấp nhận đuôi biến đổi (s, es, ed, ing…) ở từ cuối. */
  static String gap(String example, String headword) {
    if (example == null || headword == null) return null;
    String[] words = headword.trim().split("\\s+");
    if (words.length > 6) return null;
    StringBuilder re = new StringBuilder("(?i)(?<![\\p{L}])");
    for (int i = 0; i < words.length; i++) {
      String w = words[i];
      if (i > 0) re.append("\\s+");
      if (i == words.length - 1) {
        String stem = w.length() > 4 && (w.endsWith("e") || w.endsWith("y")) ? w.substring(0, w.length() - 1) : w;
        re.append(Pattern.quote(stem)).append("[\\p{L}]{0,4}");
      } else {
        re.append(Pattern.quote(w));
      }
    }
    re.append("(?![\\p{L}])");
    Matcher m = Pattern.compile(re.toString()).matcher(example);
    if (!m.find()) return null;
    return example.substring(0, m.start()) + BLANK + example.substring(m.end());
  }
}
