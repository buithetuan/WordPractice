package com.wordpractice.importer;

import com.wordpractice.common.AppProperties;
import com.wordpractice.common.Json;
import com.wordpractice.common.Text;
import com.wordpractice.importer.SourceUpsert.JsonValue;
import com.wordpractice.importer.SourceUpsert.Outcome;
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
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nhập lại kho học liệu (đợt này: bảng từ vựng). Mỗi file chạy trong một transaction;
 * kết quả ghi vào import_run / import_issue. Quy tắc: docs/DATABASE.md §5.
 */
@Service
public class ImportService {
  private static final Logger log = LoggerFactory.getLogger(ImportService.class);

  /** Thư mục chứa bảng từ, tương đối với materials-root. File có chữ PRACTICE là bài luyện, chưa nhập ở đợt này. */
  private static final List<String> VOCAB_DIRS = List.of("Vocab", "Writing/Vocab");
  private static final int LESSON_MAX = 14;
  private static final int LESSON_TARGET = 12;
  /** Bộ thẻ ForumFlash: một file CSV một chủ đề, chia bài cố định 20 mục như bản gốc. */
  private static final String FORUM_DIR = "Vocab/Forum";
  private static final int FORUM_LESSON_SIZE = 20;

  private final AppProperties props;
  private final JdbcClient db;
  private final TransactionTemplate tx;
  private final SourceUpsert upsert;
  private final QuestionGenerator generator;
  private final Json json;
  private final SpeakingImport speaking;
  private final WritingImport writing;

  public ImportService(AppProperties props, JdbcClient db, TransactionTemplate tx,
                       SourceUpsert upsert, QuestionGenerator generator, Json json, SpeakingImport speaking,
                       WritingImport writing) {
    this.speaking = speaking;
    this.writing = writing;
    this.props = props;
    this.db = db;
    this.tx = tx;
    this.upsert = upsert;
    this.generator = generator;
    this.json = json;
  }

  private static final class Counters {
    int files, added, updated, hidden, conflicts, errors;
  }

  public synchronized long run(boolean force) {
    long runId = db.sql("insert into import_run (status) values ('RUNNING') returning id").query(Long.class).single();
    Counters c = new Counters();
    Path root = Path.of(props.materialsRoot()).toAbsolutePath().normalize();
    try {
      if (!Files.isDirectory(root)) {
        issue(runId, null, null, "ERROR", null, null, "Không thấy thư mục học liệu: " + root);
        c.errors++;
      } else {
        Set<String> seenPaths = new HashSet<>();
        for (Path file : vocabFiles(root)) {
          String rel = root.relativize(file).toString().replace('\\', '/');
          seenPaths.add(rel);
          c.files++;
          try {
            importVocabFile(runId, root, file, rel, force, c);
          } catch (Exception e) {
            log.error("Nhập file lỗi: {}", rel, e);
            c.errors++;
            issue(runId, sourceFileId(rel), null, "ERROR", null, null, "Không đọc được file: " + e.getMessage());
          }
        }
        var sc = speaking.run(runId, root, force, seenPaths,
            (fileId, ref, sev, entity, entityId, msg) -> issue(runId, fileId, ref, sev, entity, entityId, msg));
        c.files += sc.files();
        c.added += sc.added();
        c.updated += sc.updated();
        c.hidden += sc.hidden();
        c.conflicts += sc.conflicts();
        var wc = writing.run(runId, root, force, seenPaths,
            (fileId, ref, sev, entity, entityId, msg) -> issue(runId, fileId, ref, sev, entity, entityId, msg));
        c.files += wc.files();
        c.added += wc.added();
        c.updated += wc.updated();
        c.hidden += wc.hidden();
        markMissing(runId, seenPaths, c);
      }
      finish(runId, "DONE", c);
    } catch (IOException e) {
      log.error("Không quét được thư mục học liệu", e);
      issue(runId, null, null, "ERROR", null, null, "Không quét được thư mục học liệu: " + e.getMessage());
      finish(runId, "FAILED", c);
    } catch (RuntimeException e) {
      log.error("Lần nhập thất bại", e);
      finish(runId, "FAILED", c);
      throw e;
    }
    return runId;
  }

  private List<Path> vocabFiles(Path root) throws IOException {
    List<Path> out = new ArrayList<>();
    for (String dir : VOCAB_DIRS) {
      Path d = root.resolve(dir);
      if (!Files.isDirectory(d)) continue;
      // Đọc cả thư mục con (vd Vocab/My newword/), trừ thư mục bộ Forum.
      Path forumDir = root.resolve(FORUM_DIR);
      try (Stream<Path> s = Files.walk(d)) {
        s.filter(Files::isRegularFile).filter(p -> !p.startsWith(forumDir)).filter(p -> {
              String n = p.getFileName().toString();
              return n.toLowerCase().endsWith(".docx") && !n.startsWith("~$")
                  && n.toUpperCase().startsWith("VOCABULARY") && !n.toUpperCase().contains("PRACTICE");
            })
            .sorted()
            .forEach(out::add);
      }
    }
    Path forum = root.resolve(FORUM_DIR);
    if (Files.isDirectory(forum)) {
      try (Stream<Path> s = Files.list(forum)) {
        s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".csv")).sorted().forEach(out::add);
      }
    }
    return out;
  }

  /**
   * File được chuyển sang thư mục khác (nội dung không đổi): gắn đường dẫn mới vào bản ghi cũ
   * để giữ nguyên chủ đề, bài, thẻ ôn và tiến độ đã có thay vì tạo bản mới.
   */
  private void adoptMovedFile(long runId, Path root, String rel, String sha) {
    if (sourceFileId(rel) != null) return;
    List<Object[]> old = db.sql("select id, path from source_file where sha256 = :s and path <> :p order by id")
        .param("s", sha).param("p", rel).query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}).list();
    for (Object[] o : old) {
      if (Files.exists(root.resolve((String) o[1]))) continue;
      db.sql("update source_file set path = :p, last_run_id = null, updated_at = now() where id = :id")
          .param("p", rel).param("id", o[0]).update();
      issue(runId, (Long) o[0], null, "WARNING", null, null, "File đã chuyển chỗ: " + o[1] + " → " + rel);
      return;
    }
  }

  private Long sourceFileId(String rel) {
    return db.sql("select id from source_file where path = :p").param("p", rel).query(Long.class).optional().orElse(null);
  }

  private void importVocabFile(long runId, Path root, Path file, String rel, boolean force, Counters c)
      throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    String sha = Text.sha256(bytes);
    adoptMovedFile(runId, root, rel, sha);
    var existing = db.sql("select id, sha256, last_run_id from source_file where path = :p").param("p", rel)
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3)}).optional();
    if (!force && existing.isPresent() && sha.equals(existing.get()[1]) && existing.get()[2] != null) {
      db.sql("update source_file set status = 'ACTIVE', last_run_id = :r where id = :id")
          .param("r", runId).param("id", existing.get()[0]).update();
      return;
    }

    boolean forum = rel.startsWith(FORUM_DIR + "/");
    String collection = forum ? "FORUM" : "MINE";
    VocabDocxParser.Parsed parsed = forum
        ? new ForumCsvParser().parse(bytes)
        : new VocabDocxParser().parse(new ByteArrayInputStream(bytes));

    tx.executeWithoutResult(status -> {
      long fileId = db.sql("""
          insert into source_file (path, sha256, size_bytes, status, last_run_id, updated_at)
          values (:p, :s, :z, 'ACTIVE', :r, now())
          on conflict (path) do update set sha256 = excluded.sha256, size_bytes = excluded.size_bytes,
            status = 'ACTIVE', last_run_id = excluded.last_run_id, updated_at = now()
          returning id
          """).param("p", rel).param("s", sha).param("z", (long) bytes.length).param("r", runId)
          .query(Long.class).single();

      for (String w : parsed.warnings()) {
        issue(runId, fileId, null, "WARNING", "vocab_entry", null, w);
      }
      if (parsed.title() == null || parsed.blocks().isEmpty()) {
        issue(runId, fileId, null, "WARNING", "track", null, "File không có bảng từ nhận ra được");
        return;
      }

      // ----- Chủ đề -----
      String title = parsed.title();
      String trackSlug = Text.slug(title);
      Map<String, Object> tv = new LinkedHashMap<>();
      tv.put("skill", "VOCAB");
      tv.put("collection", collection);
      tv.put("slug", trackSlug);
      tv.put("title", title);
      tv.put("description", forum ? "Bộ thẻ ForumFlash"
          : "Từ tài liệu Vocabulary " + (parsed.number() == null ? "" : parsed.number()));
      tv.put("ord", parsed.number() == null ? 99 : parsed.number());
      var track = upsert.upsert("track", fileId, "track", Text.sha256(json.write(tv)), tv);
      count(c, track.outcome(), runId, fileId, "track", track.id(), "track");
      long trackId = track.id();

      // ----- Nhóm và bài -----
      Map<String, Long> groupIds = new LinkedHashMap<>();
      Set<String> seenLessonRefs = new HashSet<>();
      Set<String> seenEntryRefs = new HashSet<>();
      Map<String, Integer> refCount = new HashMap<>();
      int lessonNo = 0;
      int lessonOrd = 0;
      Map<String, Integer> chunkCounter = new HashMap<>();

      for (VocabDocxParser.Block block : parsed.blocks()) {
        Long groupId = groupIds.get(block.group());
        if (groupId == null) {
          int gOrd = groupIds.size();
          groupId = db.sql("select id from lesson_group where track_id = :t and title = :g")
              .param("t", trackId).param("g", block.group()).query(Long.class).optional().orElse(null);
          if (groupId == null) {
            groupId = db.sql("insert into lesson_group (track_id, title, ord) values (:t, :g, :o) returning id")
                .param("t", trackId).param("g", block.group()).param("o", gOrd).query(Long.class).single();
          } else {
            db.sql("update lesson_group set ord = :o where id = :id").param("o", gOrd).param("id", groupId).update();
          }
          groupIds.put(block.group(), groupId);
        }

        List<List<VocabDocxParser.Entry>> chunks = forum
            ? chunkFixed(block.entries(), FORUM_LESSON_SIZE) : chunk(block.entries());
        for (int ci = 0; ci < chunks.size(); ci++) {
          lessonNo++;
          List<VocabDocxParser.Entry> part = chunks.get(ci);
          String base = Text.slug(block.group()) + (block.sub() == null ? "" : "-" + Text.slug(block.sub()));
          int n = chunkCounter.merge(base, 1, Integer::sum);
          String lessonSlug = base + "-" + n;
          String lessonTitle = "Bài " + lessonNo
              + (block.sub() == null ? "" : ": " + block.sub()
                 + (chunks.size() > 1 ? " (" + (ci + 1) + "/" + chunks.size() + ")" : ""));

          Map<String, Object> lv = new LinkedHashMap<>();
          lv.put("track_id", trackId);
          lv.put("group_id", groupId);
          lv.put("slug", lessonSlug);
          lv.put("title", lessonTitle);
          lv.put("kind", "VOCAB");
          lv.put("est_minutes", Math.max(5, (int) Math.round(part.size() * 0.8)));
          lv.put("ord", lessonOrd++);
          String lessonRef = "lesson:" + lessonSlug;
          seenLessonRefs.add(lessonRef);
          var lesson = upsert.upsert("lesson", fileId, lessonRef, Text.sha256(json.write(lv)), lv);
          count(c, lesson.outcome(), runId, fileId, "lesson", lesson.id(), lessonRef);
          if (lesson.outcome() == Outcome.CONFLICT) {
            // Bài đã sửa tay: vẫn cập nhật vị trí để lộ trình đúng thứ tự.
            db.sql("update lesson set group_id = :g, ord = :o where id = :id")
                .param("g", groupId).param("o", lv.get("ord")).param("id", lesson.id()).update();
          }

          db.sql("delete from lesson_vocab where lesson_id = :l").param("l", lesson.id()).update();
          int ord = 0;
          for (VocabDocxParser.Entry e : part) {
            String norm = Text.norm(e.headword());
            String key = "vocab:" + trackSlug + "/" + Text.slug(norm);
            int dup = refCount.merge(key, 1, Integer::sum);
            String entryRef = dup == 1 ? key : key + "~" + dup;
            seenEntryRefs.add(entryRef);

            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("headword", e.headword());
            ev.put("headword_norm", norm);
            ev.put("entry_type", e.entryType());
            ev.put("pos", e.pos());
            ev.put("pos_raw", e.posRaw());
            ev.put("ipa", e.ipa());
            ev.put("meaning_vi", e.meaningVi());
            ev.put("example_en", e.exampleEn());
            ev.put("glosses", new JsonValue(json.write(e.glosses())));
            ev.put("note", e.note());
            ev.put("usage_note", e.usage());
            List<String> hashParts = new ArrayList<>(List.of(e.headword(), e.entryType(), String.valueOf(e.pos()),
                String.valueOf(e.posRaw()), String.valueOf(e.ipa()), e.meaningVi(), String.valueOf(e.exampleEn()),
                json.write(e.glosses()), String.valueOf(e.note())));
            if (e.usage() != null) hashParts.add(e.usage());
            String hash = Text.sha256(json.write(hashParts));
            var entry = upsert.upsert("vocab_entry", fileId, entryRef, hash, ev);
            count(c, entry.outcome(), runId, fileId, "vocab_entry", entry.id(), entryRef);

            db.sql("""
                insert into lesson_vocab (lesson_id, entry_id, ord) values (:l, :e, :o)
                on conflict (lesson_id, entry_id) do nothing
                """).param("l", lesson.id()).param("e", entry.id()).param("o", ord++).update();
          }
        }
      }

      // ----- Ẩn phần không còn trong file -----
      c.hidden += hideMissing("vocab_entry", fileId, seenEntryRefs);
      c.hidden += hideMissing("lesson", fileId, seenLessonRefs);
      db.sql("""
          delete from lesson_group g where g.track_id = :t
            and not exists (select 1 from lesson l where l.group_id = g.id)
          """).param("t", trackId).update();

      QuestionGenerator.Counts qc = generator.generateForTrack(trackId);
      c.added += qc.added();
      c.updated += qc.updated();
      c.hidden += qc.hidden();
    });
  }

  /** Chia bảng dài thành các bài ~12 mục; bảng ngắn giữ nguyên một bài. */
  static <T> List<List<T>> chunk(List<T> items) {
    List<List<T>> out = new ArrayList<>();
    if (items.size() <= LESSON_MAX) {
      out.add(items);
      return out;
    }
    int k = (int) Math.ceil(items.size() / (double) LESSON_TARGET);
    int base = items.size() / k;
    int extra = items.size() % k;
    int from = 0;
    for (int i = 0; i < k; i++) {
      int size = base + (i < extra ? 1 : 0);
      out.add(items.subList(from, from + size));
      from += size;
    }
    return out;
  }

  /** Chia đều thành các bài đúng size mục (bài cuối có thể ít hơn). */
  static <T> List<List<T>> chunkFixed(List<T> items, int size) {
    List<List<T>> out = new ArrayList<>();
    for (int from = 0; from < items.size(); from += size) {
      out.add(items.subList(from, Math.min(items.size(), from + size)));
    }
    return out;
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

  private void markMissing(long runId, Set<String> seenPaths, Counters c) {
    List<Object[]> known = db.sql("select id, path from source_file where status = 'ACTIVE'")
        .query((rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}).list();
    for (Object[] f : known) {
      String path = (String) f[1];
      boolean inScope = VOCAB_DIRS.stream().anyMatch(d -> path.startsWith(d + "/"))
          || path.startsWith(SpeakingImport.DIR + "/") || path.startsWith(WritingImport.DIR + "/");
      if (!inScope || seenPaths.contains(path)) continue;
      long id = (Long) f[0];
      tx.executeWithoutResult(s -> {
        db.sql("update source_file set status = 'MISSING', updated_at = now() where id = :id").param("id", id).update();
        for (String t : List.of("vocab_entry", "lesson", "track", "question_group", "question",
            "speaking_sample", "speaking_question", "speaking_topic", "speaking_set", "writing_prompt", "idea_topic")) {
          c.hidden += db.sql("update " + t + " set hidden = true where source_file_id = :id and not hidden")
              .param("id", id).update();
        }
      });
      issue(runId, id, null, "WARNING", null, null, "File không còn trong kho, đã ẩn nội dung: " + path);
    }
  }

  private void count(Counters c, Outcome o, long runId, long fileId, String entity, long id, String ref) {
    switch (o) {
      case ADDED -> c.added++;
      case UPDATED -> c.updated++;
      case CONFLICT -> {
        c.conflicts++;
        issue(runId, fileId, ref, "CONFLICT", entity, id,
            "Nguồn đã thay đổi nhưng bạn đã sửa tay dòng này, giữ bản đã sửa");
      }
      case UNCHANGED -> { }
    }
  }

  private void issue(long runId, Long fileId, String ref, String severity, String entity, Long entityId, String msg) {
    db.sql("""
        insert into import_issue (run_id, source_file_id, source_ref, severity, entity, entity_id, message)
        values (:r, :f, :ref, :s, :e, :eid, :m)
        """).param("r", runId).param("f", fileId).param("ref", ref).param("s", severity)
        .param("e", entity).param("eid", entityId).param("m", msg).update();
  }

  private void finish(long runId, String status, Counters c) {
    int errors = db.sql("select count(*) from import_issue where run_id = :r and severity = 'ERROR'")
        .param("r", runId).query(Integer.class).single();
    db.sql("""
        update import_run set status = :s, finished_at = now(), files_scanned = :f, added = :a,
          updated = :u, hidden = :h, conflicts = :c, errors = :e where id = :id
        """).param("s", status).param("f", c.files).param("a", c.added).param("u", c.updated)
        .param("h", c.hidden).param("c", c.conflicts).param("e", errors).param("id", runId).update();
  }
}
