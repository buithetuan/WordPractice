package com.wordpractice.importer;

import com.wordpractice.common.Json;
import com.wordpractice.common.Text;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Đề Task 2 gợi ý trong ngân hàng ý tưởng (Writing/Task 2/Topic/*.docx): phần "Đề bài gợi ý/tham khảo",
 * mỗi đề kèm dàn ý và bài chữa nằm ngay sau nó.
 */
@Component
public class WritingImport {
  public static final String DIR = "Writing/Task 2/Topic";

  private static final Pattern INSTRUCTION = Pattern.compile(
      "(?i)(to what extent|agree or disagree|do you agree|positive or negative|discuss both|outweigh"
          + "|advantages and disadvantages|what are the|what can be done|why is this|do you think)");
  private static final Pattern NOT_PROMPT = Pattern.compile(
      "(?i)^(body|granted|however|in my opinion|firstly|secondly|para|position|supporting|vd|[-–→+>]|\\d+%).*");

  public record Prompt(String text, String type, String outline) {}

  public record Counts(int files, int added, int updated, int hidden) {}

  private final JdbcClient db;
  private final TransactionTemplate tx;
  private final SourceUpsert upsert;
  private final Json json;

  public WritingImport(JdbcClient db, TransactionTemplate tx, SourceUpsert upsert, Json json) {
    this.db = db;
    this.tx = tx;
    this.upsert = upsert;
    this.json = json;
  }

  public Counts run(long runId, Path root, boolean force, Set<String> seenPaths, SpeakingImport.Issues issues)
      throws IOException {
    Path dir = root.resolve(DIR);
    int[] c = new int[4];
    if (!Files.isDirectory(dir)) return new Counts(0, 0, 0, 0);
    List<Path> files;
    try (Stream<Path> s = Files.list(dir)) {
      files = s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".docx")
          && !p.getFileName().toString().startsWith("~$")).sorted().toList();
    }
    for (Path f : files) {
      String rel = root.relativize(f).toString().replace('\\', '/');
      seenPaths.add(rel);
      c[0]++;
      try {
        importFile(runId, f, rel, force, c, issues);
      } catch (Exception e) {
        issues.add(null, null, "ERROR", null, null, "Không đọc được " + rel + ": " + e.getMessage());
      }
    }
    return new Counts(c[0], c[1], c[2], c[3]);
  }

  private void importFile(long runId, Path file, String rel, boolean force, int[] c, SpeakingImport.Issues issues)
      throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    String sha = Text.sha256(bytes);
    var existing = db.sql("select id, sha256, last_run_id from source_file where path = :p").param("p", rel)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3)}).optional();
    if (!force && existing.isPresent() && sha.equals(existing.get()[1]) && existing.get()[2] != null) {
      db.sql("update source_file set status = 'ACTIVE', last_run_id = :r where id = :id")
          .param("r", runId).param("id", existing.get()[0]).update();
      return;
    }
    List<String> paras = paragraphs(bytes);
    List<Prompt> prompts = prompts(paras);
    String name = file.getFileName().toString().replaceAll("(?i)\\.docx$", "")
        .replaceAll("^\\d+\\.\\s*", "").replaceAll("\\s*\\(\\d+\\)", "").trim();
    String title = Text.titleCase(name);

    tx.executeWithoutResult(st -> {
      long fileId = db.sql("""
          insert into source_file (path, sha256, size_bytes, status, last_run_id, updated_at)
          values (:p, :s, :z, 'ACTIVE', :r, now())
          on conflict (path) do update set sha256 = excluded.sha256, size_bytes = excluded.size_bytes,
            status = 'ACTIVE', last_run_id = excluded.last_run_id, updated_at = now()
          returning id
          """).param("p", rel).param("s", sha).param("z", (long) bytes.length).param("r", runId)
          .query(Long.class).single();
      if (prompts.isEmpty()) return; // file phương pháp, không có đề
      Map<String, Object> tv = new LinkedHashMap<>();
      tv.put("slug", Text.slug(title));
      tv.put("title", title);
      var topic = upsert.upsert("idea_topic", fileId, "topic", Text.sha256(title), tv);
      count(c, topic.outcome());

      Set<String> seen = new HashSet<>();
      Map<String, Integer> dup = new HashMap<>();
      for (Prompt p : prompts) {
        String key = "prompt:" + shortSlug(p.text());
        int d = dup.merge(key, 1, Integer::sum);
        String ref = d == 1 ? key : key + "~" + d;
        seen.add(ref);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("idea_topic_id", topic.id());
        v.put("task", "T2");
        v.put("question_type", p.type());
        v.put("prompt_md", p.text());
        v.put("outline_md", p.outline());
        v.put("min_words", 250);
        v.put("time_minutes", 40);
        var r = upsert.upsert("writing_prompt", fileId, ref,
            Text.sha256(json.write(List.of(p.text(), String.valueOf(p.outline())))), v);
        count(c, r.outcome());
      }
      List<Object[]> rows = db.sql("select id, source_ref from writing_prompt where source_file_id = :f and not hidden")
          .param("f", fileId).query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}).list();
      for (Object[] r : rows) {
        if (!seen.contains((String) r[1])) {
          db.sql("update writing_prompt set hidden = true where id = :id").param("id", r[0]).update();
          c[3]++;
        }
      }
    });
  }

  private static void count(int[] c, SourceUpsert.Outcome o) {
    if (o == SourceUpsert.Outcome.ADDED) c[1]++;
    else if (o == SourceUpsert.Outcome.UPDATED) c[2]++;
  }

  static List<String> paragraphs(byte[] docx) throws IOException {
    List<String> out = new ArrayList<>();
    try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
      for (IBodyElement el : doc.getBodyElements()) {
        if (el instanceof XWPFParagraph p) add(out, p.getText());
        else if (el instanceof XWPFTable t) {
          for (XWPFTableRow row : t.getRows()) {
            for (XWPFTableCell cell : row.getTableCells()) {
              for (XWPFParagraph p : cell.getParagraphs()) add(out, p.getText());
            }
          }
        }
      }
    }
    return out;
  }

  private static void add(List<String> out, String s) {
    String t = Text.clean(s);
    if (t != null) out.add(t);
  }

  /** Tách đề trong các mục "Đề bài gợi ý/tham khảo"; các dòng sau đề (dàn ý, bài chữa, nhận xét) là phần tham khảo. */
  static List<Prompt> prompts(List<String> paras) {
    List<Prompt> out = new ArrayList<>();
    boolean inSection = false;
    String current = null;
    List<String> outline = new ArrayList<>();
    for (String p : paras) {
      boolean heading = p.startsWith("(*)") || p.matches("^[IVX]+\\.\\s+.+") || p.matches("^[A-Z]\\.\\s+[A-Z][A-Z &,/-]+$");
      if (heading) {
        if (current != null) out.add(prompt(current, outline));
        current = null;
        outline = new ArrayList<>();
        inSection = p.toLowerCase().contains("đề bài");
        continue;
      }
      if (!inSection) continue;
      boolean isPrompt = p.length() > 50 && INSTRUCTION.matcher(p).find() && !NOT_PROMPT.matcher(p).matches()
          && (p.endsWith("?") || p.endsWith(".") || p.toLowerCase().contains("opinion"));
      if (isPrompt) {
        if (current != null) out.add(prompt(current, outline));
        current = p;
        outline = new ArrayList<>();
      } else if (current != null) {
        outline.add(p);
      }
    }
    if (current != null) out.add(prompt(current, outline));
    return out;
  }

  private static Prompt prompt(String text, List<String> outline) {
    String l = text.toLowerCase();
    String type = l.contains("discuss both") ? "DISCUSS"
        : l.contains("outweigh") ? "ADV_OUTWEIGH"
        : l.contains("advantages and disadvantages") ? "ADV_DIS"
        : l.contains("positive or negative") ? "POS_NEG"
        : l.contains("agree") ? "AGREE"
        : "OTHER";
    return new Prompt(text, type, outline.isEmpty() ? null : String.join("\n", outline));
  }

  private static String shortSlug(String s) {
    String slug = Text.slug(s);
    return slug.length() > 80 ? slug.substring(0, 80) : slug;
  }
}
