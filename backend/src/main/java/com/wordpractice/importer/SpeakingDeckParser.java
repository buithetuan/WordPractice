package com.wordpractice.importer;

import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Đọc bộ đề Speaking dự đoán theo quý (PDF có chữ). Cấu trúc: I. COMPULSORY FRAMES → II. SPECIFIC TOPICS →
 * PART 2 & PART 3; mỗi chủ đề/đề mở bằng dòng "N. Tên" với N tăng dần. Xem inventory §6.1.
 */
public class SpeakingDeckParser {

  public record Question(String part, String branch, String prompt) {}

  public record Topic(String kind, int no, String title, String intro, List<String> cue, List<Question> questions) {}

  public record Deck(String title, LocalDate from, LocalDate to, List<Topic> topics, List<String> warnings) {}

  private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,3})\\.\\s+(.+)$");
  private static final Pattern QUARTER = Pattern.compile(
      "QUÝ\\s*(\\d)\\s*\\(\\s*THÁNG\\s*(\\d{1,2})\\s*[–-]\\s*THÁNG\\s*(\\d{1,2})\\s*\\)\\s*NĂM\\s*(\\d{4})",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  public Deck parse(byte[] pdf, String fallbackTitle) throws IOException {
    String text;
    try (var doc = Loader.loadPDF(pdf)) {
      text = new PDFTextStripper().getText(doc);
    }
    return parseText(text, fallbackTitle);
  }

  Deck parseText(String text, String fallbackTitle) {
    List<String> lines = cleanLines(text);
    List<String> warnings = new ArrayList<>();
    String title = fallbackTitle;
    LocalDate from = null;
    LocalDate to = null;
    for (String l : lines) {
      Matcher m = QUARTER.matcher(l);
      if (m.find()) {
        int year = Integer.parseInt(m.group(4));
        int m1 = Integer.parseInt(m.group(2));
        int m2 = Integer.parseInt(m.group(3));
        title = "Quý " + m.group(1) + "/" + year + " (tháng " + m1 + "–" + m2 + ")";
        from = LocalDate.of(year, m1, 1);
        to = YearMonth.of(year, m2).atEndOfMonth();
        break;
      }
    }

    List<Topic> topics = new ArrayList<>();
    String kind = null;
    int lastNo = 0;
    // Chủ đề đang đọc
    Integer no = null;
    StringBuilder tTitle = null;
    String intro = null;
    List<String> cue = null;
    List<Question> qs = null;
    String branch = null;
    String phase = null; // P2: TITLE → CUE → P3

    for (String raw : lines) {
      String l = raw;
      String up = l.toUpperCase();
      String section = up.startsWith("I. COMPULSORY FRAMES") ? "P1_FRAME"
          : up.startsWith("II. SPECIFIC TOPICS") ? "P1_TOPIC"
          : up.startsWith("PART 2 & PART 3") || up.startsWith("PART 2 AND PART 3") ? "P2" : null;
      if (section != null) {
        if (no != null) topics.add(finish(kind, no, tTitle, intro, cue, qs, warnings));
        no = null;
        kind = section;
        lastNo = 0;
        continue;
      }
      if (kind == null) continue;

      Matcher num = NUMBERED.matcher(l);
      if (num.matches() && Integer.parseInt(num.group(1)) == lastNo + 1
          && !(kind.equals("P2") && "P3".equals(phase) && looksLikeQuestion(num.group(2)))) {
        if (no != null) topics.add(finish(kind, no, tTitle, intro, cue, qs, warnings));
        no = Integer.parseInt(num.group(1));
        lastNo = no;
        tTitle = new StringBuilder(num.group(2).trim());
        intro = null;
        cue = new ArrayList<>();
        qs = new ArrayList<>();
        branch = null;
        phase = kind.equals("P2") ? "TITLE" : null;
        continue;
      }
      if (no == null) continue;

      if (kind.equals("P2")) {
        if (l.matches("(?i)you should say:?")) {
          phase = "CUE";
          continue;
        }
        if (l.matches("(?i)part 3:?")) {
          phase = "P3";
          continue;
        }
        switch (phase) {
          case "TITLE" -> tTitle.append(' ').append(l);
          case "CUE" -> {
            if (l.startsWith("•")) cue.add(stripBullet(l));
            else if (!cue.isEmpty()) cue.set(cue.size() - 1, cue.get(cue.size() - 1) + " " + l);
            else tTitle.append(' ').append(l);
          }
          default -> addQuestion(qs, "P3", null, num.matches() ? num.group(2) : l);
        }
        continue;
      }

      // Part 1
      if (l.matches("(?i)\\((work|study)\\)")) {
        branch = l.toUpperCase().contains("WORK") ? "WORK" : "STUDY";
        continue;
      }
      if (qs.isEmpty() && intro == null && l.toLowerCase().startsWith("let's talk")) {
        int q = l.indexOf('?');
        if (q > 0) {
          int cut = Math.max(l.lastIndexOf(". ", q), -1);
          intro = cut > 0 ? l.substring(0, cut + 1).trim() : null;
          addQuestion(qs, "P1", null, cut > 0 ? l.substring(cut + 1) : l);
        } else {
          intro = l;
        }
        continue;
      }
      addQuestion(qs, "P1", branch, l);
    }
    if (no != null) topics.add(finish(kind, no, tTitle, intro, cue, qs, warnings));

    flagReusedPart3(topics, warnings);
    return new Deck(title, from, to, topics, warnings);
  }

  private static boolean looksLikeQuestion(String s) {
    return s.trim().endsWith("?");
  }

  private static void addQuestion(List<Question> qs, String part, String branch, String line) {
    String l = stripBullet(line).trim();
    if (l.isEmpty()) return;
    // Dòng bị xuống hàng giữa câu: bắt đầu bằng chữ thường thì nối vào câu trước.
    if (!qs.isEmpty() && Character.isLowerCase(l.charAt(0))) {
      Question last = qs.remove(qs.size() - 1);
      qs.add(new Question(last.part(), last.branch(), last.prompt() + " " + l));
      return;
    }
    qs.add(new Question(part, branch, l));
  }

  private static Topic finish(String kind, int no, StringBuilder title, String intro, List<String> cue,
                              List<Question> qs, List<String> warnings) {
    String t = title.toString().replaceAll("\\s+", " ").trim();
    List<Question> all = new ArrayList<>();
    if (kind.equals("P2")) {
      if (!t.toLowerCase().startsWith("describe")) {
        t = "Describe " + Character.toLowerCase(t.charAt(0)) + t.substring(1);
      }
      t = t.replaceAll("\\.$", "");
      all.add(new Question("P2", null, t));
      all.addAll(qs);
      if (cue.isEmpty()) warnings.add("Đề Part 2 số " + no + " thiếu phần \"You should say\"");
      if (qs.isEmpty()) warnings.add("Đề Part 2 số " + no + " không có câu Part 3");
    } else {
      for (Question q : qs) {
        for (String p : splitQuestions(q.prompt())) all.add(new Question(q.part(), q.branch(), p));
      }
      if (qs.isEmpty()) warnings.add("Chủ đề Part 1 số " + no + " (" + t + ") không có câu hỏi");
    }
    return new Topic(kind, no, t, intro, List.copyOf(cue), all);
  }

  /** Đề Part 2 có cụm Part 3 trùng với đề trước (vd đề luật dùng lại câu về chụp ảnh). */
  private static void flagReusedPart3(List<Topic> topics, List<String> warnings) {
    List<Topic> p2 = topics.stream().filter(t -> t.kind().equals("P2")).toList();
    for (int i = 0; i < p2.size(); i++) {
      Set<String> a = p3Set(p2.get(i));
      if (a.size() < 3) continue;
      for (int j = 0; j < i; j++) {
        Set<String> b = p3Set(p2.get(j));
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b);
        if (inter.size() >= 3) {
          warnings.add("Đề Part 2 số " + p2.get(i).no() + " dùng lại " + inter.size()
              + " câu Part 3 của đề số " + p2.get(j).no() + ", nên kiểm tra lại với tài liệu gốc");
          break;
        }
      }
    }
  }

  private static Set<String> p3Set(Topic t) {
    Set<String> s = new HashSet<>();
    for (Question q : t.questions()) if (q.part().equals("P3")) s.add(promptNorm(q.prompt()));
    return s;
  }

  /**
   * Một dòng chứa hai câu hỏi đầy đủ ("Have you ever bought shoes online? How often do you buy shoes?")
   * được tách làm hai. Giữ nguyên câu hỏi tiếp ngắn như "Why?", "How often?" và phần trong ngoặc.
   */
  static List<String> splitQuestions(String s) {
    List<String> out = new ArrayList<>();
    int depth = 0;
    int start = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '(') depth++;
      else if (c == ')') depth = Math.max(0, depth - 1);
      else if (c == '?' && depth == 0 && i + 2 < s.length() && s.charAt(i + 1) == ' ') {
        String rest = s.substring(i + 2);
        String next = rest.contains("?") ? rest.substring(0, rest.indexOf('?')) : rest;
        boolean full = Character.isUpperCase(rest.charAt(0)) && !rest.startsWith("Why")
            && !rest.startsWith("(") && next.trim().split("\\s+").length >= 3;
        if (full) {
          out.add(s.substring(start, i + 1).trim());
          start = i + 2;
        }
      }
    }
    out.add(s.substring(start).trim());
    return out;
  }

  static List<String> cleanLines(String text) {
    List<String> out = new ArrayList<>();
    for (String raw : Normalizer.normalize(text, Normalizer.Form.NFC).split("\\R")) {
      String l = raw.replace("\\'", "'").replace(' ', ' ').replaceAll("\\s+", " ").trim();
      if (l.isEmpty()) continue;
      if (l.startsWith("+ Thông tin") || l.startsWith("+ Hotline")) continue;
      out.add(l);
    }
    return out;
  }

  static String stripBullet(String s) {
    return s.replaceFirst("^[•\\-–]\\s*", "").trim();
  }

  /** Khoá so khớp câu hỏi: chữ thường, bỏ phần ngoặc kiểu "(Why?)", chuẩn chính tả Anh–Mỹ, bỏ dấu câu. */
  public static String promptNorm(String s) {
    String t = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFC)
        .replace('’', '\'').replace('‘', '\'').toLowerCase();
    t = t.replaceAll("\\([^)]*\\)", " ");
    t = t.replace("favourite", "favorite").replace("neighbour", "neighbor").replace("colour", "color")
        .replace("programme", "program").replace("travelling", "traveling").replace("organis", "organiz");
    t = t.replaceAll("[^\\p{L}\\p{N}' ]+", " ").replaceAll("\\s+", " ").trim();
    return t;
  }
}
