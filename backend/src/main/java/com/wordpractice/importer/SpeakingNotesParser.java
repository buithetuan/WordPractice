package com.wordpractice.importer;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Đọc câu trả lời mẫu từ biên bản luyện Speaking (PDF xuất từ cuộc trò chuyện, bảng 2 cột
 * "Câu hỏi | Câu trả lời"). Tách cột theo toạ độ chữ; các dòng cách nhau xa hơn khoảng dòng
 * thường là sang hàng mới. Xem inventory §6.2.
 */
public class SpeakingNotesParser {

  /** Một hàng bảng. extraMarked: câu có ghi "(mở rộng)"; extraTopic: nằm dưới tiêu đề "Câu mở rộng của chủ đề X". */
  public record Row(String question, String main, String why, boolean extraMarked, String extraTopic, int page) {}

  private record Seg(int page, float y, float x, String text) {}

  private record Line(int page, float y, List<Seg> segs) {
    float firstX() {
      return segs.get(0).x();
    }

    String text() {
      StringBuilder b = new StringBuilder();
      for (Seg x : segs) b.append(x.text());
      return norm(b.toString());
    }
  }

  private static final Pattern EXTRA_MARK = Pattern.compile("\\(\\s*(?:c\\s*â\\s*u\\s+)?m\\s*ở\\s*r\\s*ộ\\s*n\\s*g\\s*\\)",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  private static final Pattern EXTRA_HEADING = Pattern.compile("^Câu mở rộng của chủ đề\\s+(.+)$");
  /** "Why?", "Why online?", "Why so rarely?", "Why that age?"… mở đầu phần để dành cho câu hỏi tiếp. */
  private static final Pattern WHY = Pattern.compile("(?<=[.!?]\\s|^)Why[^.?!]{0,25}\\?");

  public List<Row> parse(byte[] pdf) throws IOException {
    List<Seg> segs = new ArrayList<>();
    try (var doc = Loader.loadPDF(pdf)) {
      var s = new PDFTextStripper() {
        @Override
        protected void writeString(String text, List<TextPosition> tp) {
          if (tp.isEmpty()) return;
          StringBuilder b = new StringBuilder();
          float sx = tp.get(0).getXDirAdj();
          float last = sx;
          float y = tp.get(0).getYDirAdj();
          for (TextPosition t : tp) {
            if (t.getXDirAdj() - last > 12 && b.length() > 0) {
              segs.add(new Seg(getCurrentPageNo(), y, sx, b.toString()));
              b.setLength(0);
              sx = t.getXDirAdj();
            }
            b.append(t.getUnicode());
            last = t.getXDirAdj() + t.getWidthDirAdj();
          }
          segs.add(new Seg(getCurrentPageNo(), y, sx, b.toString()));
        }
      };
      s.getText(doc);
    }
    return rows(lines(segs));
  }

  /** Gộp các đoạn cùng trang, cùng toạ độ y thành một dòng. */
  private static List<Line> lines(List<Seg> segs) {
    segs.sort(Comparator.comparingInt(Seg::page).thenComparingDouble(Seg::y).thenComparingDouble(Seg::x));
    List<Line> out = new ArrayList<>();
    int i = 0;
    while (i < segs.size()) {
      Seg first = segs.get(i);
      List<Seg> line = new ArrayList<>();
      int j = i;
      while (j < segs.size() && segs.get(j).page() == first.page() && Math.abs(segs.get(j).y() - first.y()) < 2.5f) {
        line.add(segs.get(j));
        j++;
      }
      out.add(new Line(first.page(), first.y(), line));
      i = j;
    }
    return out;
  }

  private static List<Row> rows(List<Line> lines) {
    List<Row> out = new ArrayList<>();
    boolean inTable = false;
    float colX = 300; // mép trái cột "Câu trả lời" của bảng đang đọc
    String extraTopic = null;
    StringBuilder q = null;
    StringBuilder a = null;
    float lastY = 0;
    int lastPage = 0;

    for (Line l : lines) {
      String whole = l.text();
      if (whole.matches("\\d+ / \\d+")) continue; // số trang
      Seg answerHead = l.segs().stream().filter(x -> norm(x.text()).startsWith("Câu trả lời")).findFirst().orElse(null);
      if (whole.startsWith("Câu hỏi") && answerHead != null) {
        inTable = true;
        colX = answerHead.x() - 4;
        lastPage = l.page();
        lastY = l.y();
        continue;
      }
      boolean qCol = l.firstX() >= 58 && l.firstX() <= 68;
      boolean cellLine = qCol || inTable && l.firstX() >= colX;
      if (!cellLine) {
        // Tiêu đề hoặc đoạn văn ngoài bảng.
        if (q != null) out.add(row(q, a, extraTopic, lastPage));
        q = null;
        a = null;
        inTable = false;
        Matcher h = EXTRA_HEADING.matcher(whole);
        if (h.matches()) extraTopic = h.group(1).trim();
        else if (whole.matches("^\\d+\\.\\s+.+") || whole.startsWith("Frame") || whole.startsWith("Chủ đề")) {
          extraTopic = null;
        }
        continue;
      }
      if (!inTable) continue;

      StringBuilder left = new StringBuilder();
      StringBuilder right = new StringBuilder();
      for (Seg x : l.segs()) (x.x() >= colX ? right : left).append(x.text());
      String lt = norm(left.toString());
      String rt = norm(right.toString());

      boolean newPage = l.page() != lastPage;
      boolean gap = !newPage && l.y() - lastY > 21;
      if (q == null || !lt.isEmpty() && (gap || newPage)) {
        if (q != null) out.add(row(q, a, extraTopic, lastPage));
        q = new StringBuilder();
        a = new StringBuilder();
      }
      if (!lt.isEmpty()) q.append(' ').append(lt);
      if (!rt.isEmpty()) a.append(' ').append(rt);
      lastY = l.y();
      lastPage = l.page();
    }
    if (q != null) out.add(row(q, a, extraTopic, lastPage));
    return out.stream().filter(r -> !r.question().isEmpty() && !r.main().isEmpty()).toList();
  }

  private static Row row(StringBuilder q, StringBuilder a, String extraTopic, int page) {
    String question = norm(q.toString());
    boolean marked = EXTRA_MARK.matcher(question).find();
    question = EXTRA_MARK.matcher(question).replaceAll("").replaceAll("\\s+", " ").trim();
    String answer = norm(a.toString());
    Matcher w = WHY.matcher(answer);
    String main = answer;
    String why = null;
    if (w.find()) {
      main = answer.substring(0, w.start()).trim();
      why = answer.substring(w.start()).trim();
      if (main.isEmpty()) {
        main = why;
        why = null;
      }
    }
    return new Row(question, main, why, marked, extraTopic, page);
  }

  private static String norm(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFC).replace(' ', ' ').replaceAll("\\s+", " ").trim();
  }
}
