package com.wordpractice.importer;

import com.wordpractice.common.Text;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

/**
 * Đọc file bảng từ (Vocab/VOCABULARY N_ ….docx): tiêu đề bộ, các nhóm (danh sách 1/2/3, PART N),
 * nhóm con (Nouns/Adjectives/Verbs, Collocations) và các bảng từ. Cột được nhận theo tên.
 */
public class VocabDocxParser {

  public record Gloss(String term, String meaning) {}

  public record Entry(String headword, String ipa, String posRaw, String pos, String entryType,
                      String meaningVi, String exampleEn, List<Gloss> glosses, String note, String sourceNo,
                      String usage) {}

  /** Một bảng trong tài liệu, kèm nhóm và nhóm con đang áp dụng. */
  public record Block(String group, String sub, boolean collocation, List<Entry> entries) {}

  public record Parsed(Integer number, String title, List<Block> blocks, List<String> warnings) {}

  private static final Pattern TITLE = Pattern.compile("(?i)^VOCABULARY\\s*(\\d+)?\\s*[:_\\-.]?\\s*(.+)$");
  private static final Pattern LIST_NO = Pattern.compile("^(\\d+)\\s*\\.?$");
  private static final Pattern PART = Pattern.compile("(?i)^PART\\s*(\\d+)\\s*[:.\\-–]\\s*(.+)$");
  private static final Pattern COLLOC = Pattern.compile("(?i)^(useful\\s+)?collocations?$");
  private static final Pattern GLOSS = Pattern.compile("([\\p{L}'’\\-]+)\\s*\\(([^()]+)\\)");
  private static final Pattern NOTE = Pattern.compile("\\(?\\s*=\\s*([^()]+?)\\s*\\)?\\s*$");
  private static final Map<String, String> SUB_VI = Map.of(
      "noun", "Danh từ", "nouns", "Danh từ",
      "adjective", "Tính từ", "adjectives", "Tính từ",
      "verb", "Động từ", "verbs", "Động từ",
      "adverb", "Trạng từ", "adverbs", "Trạng từ");

  public Parsed parse(InputStream in) throws IOException {
    try (XWPFDocument doc = new XWPFDocument(in)) {
      Integer number = null;
      String title = null;
      String group = null;
      String sub = null;
      List<Block> blocks = new ArrayList<>();
      List<String> warnings = new ArrayList<>();
      int tableNo = 0;

      for (IBodyElement el : doc.getBodyElements()) {
        if (el instanceof XWPFParagraph p) {
          String t = Text.clean(p.getText());
          if (t == null) continue;
          Matcher m;
          if (title == null && (m = TITLE.matcher(t)).matches()) {
            number = m.group(1) == null ? null : Integer.parseInt(m.group(1));
            title = Text.titleCase(m.group(2).trim());
          } else if ((m = LIST_NO.matcher(t)).matches()) {
            group = "Danh sách " + m.group(1);
            sub = null;
          } else if ((m = PART.matcher(t)).matches()) {
            group = "Part " + m.group(1) + ": " + Text.titleCase(m.group(2).trim());
            sub = null;
          } else if (COLLOC.matcher(t).matches()) {
            sub = "Collocations";
          } else if (SUB_VI.containsKey(t.toLowerCase(Locale.ROOT))) {
            sub = SUB_VI.get(t.toLowerCase(Locale.ROOT));
          }
        } else if (el instanceof XWPFTable table) {
          tableNo++;
          List<XWPFTableRow> rows = table.getRows();
          if (rows.isEmpty()) continue;
          Map<String, Integer> cols = columns(rows.get(0));
          if (!cols.containsKey("word") || !cols.containsKey("meaning")) {
            warnings.add("Bảng " + tableNo + ": không nhận ra cột Từ / Nghĩa, bỏ qua");
            continue;
          }
          boolean colloc = "Collocations".equals(sub) || cols.getOrDefault("collocHeader", 0) == 1;
          List<Entry> entries = new ArrayList<>();
          for (int r = 1; r < rows.size(); r++) {
            Entry e = entry(rows.get(r), cols, colloc);
            if (e == null) continue;
            if (e.meaningVi() == null) {
              warnings.add("Bảng " + tableNo + ", dòng " + r + " (" + e.headword() + "): thiếu nghĩa tiếng Việt, bỏ qua");
              continue;
            }
            entries.add(e);
          }
          if (!entries.isEmpty()) {
            blocks.add(new Block(group == null ? "Danh sách 1" : group, sub, colloc, entries));
          }
        }
      }
      return new Parsed(number, title, blocks, warnings);
    }
  }

  private static Map<String, Integer> columns(XWPFTableRow header) {
    Map<String, Integer> cols = new HashMap<>();
    List<XWPFTableCell> cells = header.getTableCells();
    for (int i = 0; i < cells.size(); i++) {
      String h = Text.norm(cells.get(i).getText());
      if (h.contains("meaning") || h.contains("nghĩa")) cols.putIfAbsent("meaning", i);
      else if (h.contains("pronunciation") || h.equals("ipa")) cols.putIfAbsent("ipa", i);
      else if (h.equals("type") || h.contains("part of speech") || h.contains("từ loại")) cols.putIfAbsent("type", i);
      else if (h.contains("example") || h.contains("ví dụ")) cols.putIfAbsent("example", i);
      else if (h.equals("no") || h.equals("stt")) cols.putIfAbsent("no", i);
      else if (h.contains("collocation") || h.equals("phrase")) {
        cols.putIfAbsent("word", i);
        cols.put("collocHeader", 1);
      } else if (h.contains("word") || h.contains("phrase") || h.equals("column a")) cols.putIfAbsent("word", i);
    }
    return cols;
  }

  private static String cell(XWPFTableRow row, Map<String, Integer> cols, String key) {
    Integer i = cols.get(key);
    if (i == null || i >= row.getTableCells().size()) return null;
    return Text.clean(row.getCell(i).getText());
  }

  private static Entry entry(XWPFTableRow row, Map<String, Integer> cols, boolean colloc) {
    String word = cell(row, cols, "word");
    if (word == null) return null;
    String meaning = cell(row, cols, "meaning");
    String note = null;

    Matcher nm = NOTE.matcher(word);
    if (nm.find() && nm.start() > 0) {
      note = "= " + nm.group(1).trim();
      word = word.substring(0, nm.start()).trim();
    }
    if (meaning != null) {
      Matcher mm = NOTE.matcher(meaning);
      if (mm.find() && mm.start() > 0 && !Text.hasNonAscii(mm.group(1))) {
        note = "= " + mm.group(1).trim();
        meaning = Text.clean(meaning.substring(0, mm.start()));
      }
    }

    String posRaw = cell(row, cols, "type");
    String pos = normalizePos(posRaw);
    String type;
    if (colloc) type = "COLLOCATION";
    else if (posRaw != null && posRaw.toLowerCase(Locale.ROOT).contains("phr")) type = "PHRASE";
    else type = "WORD";

    String example = cell(row, cols, "example");
    List<Gloss> glosses = new ArrayList<>();
    if (example != null) {
      StringBuilder out = new StringBuilder();
      Matcher gm = GLOSS.matcher(example);
      int last = 0;
      while (gm.find()) {
        String inside = gm.group(2).trim();
        if (!Text.hasNonAscii(inside)) continue;
        glosses.add(new Gloss(gm.group(1), inside));
        out.append(example, last, gm.start()).append(gm.group(1));
        last = gm.end();
      }
      out.append(example.substring(last));
      example = Text.clean(out.toString().replaceAll("\\s+([,.;:!?])", "$1"));
    }

    String ipa = cell(row, cols, "ipa");
    return new Entry(word, ipa, posRaw, pos, type, meaning, example, glosses, note, cell(row, cols, "no"), null);
  }

  /** Mã từ loại chuẩn từ nhãn lộn xộn: 'n.', 'noun', 'n. phr.', 'phr. (n)', 'v. phr.'. */
  static String normalizePos(String raw) {
    if (raw == null) return null;
    String s = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").trim();
    if (s.isEmpty()) return null;
    if (s.matches(".*\\badj(ective)?\\b.*")) return "adj";
    if (s.matches(".*\\badv(erb)?\\b.*")) return "adv";
    if (s.matches(".*\\bprep(osition)?\\b.*")) return "prep";
    if (s.matches(".*\\b(v|verb)\\b.*")) return "v";
    if (s.matches(".*\\b(n|noun)\\b.*")) return "n";
    if (s.contains("phr")) return "phr";
    return s;
  }
}
