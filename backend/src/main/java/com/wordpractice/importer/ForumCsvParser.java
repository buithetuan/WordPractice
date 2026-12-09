package com.wordpractice.importer;

import com.wordpractice.importer.VocabDocxParser.Block;
import com.wordpractice.importer.VocabDocxParser.Entry;
import com.wordpractice.importer.VocabDocxParser.Parsed;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Đọc bộ thẻ ForumFlash tải về (CSV UTF-8, một file một chủ đề).
 * Cột: Term, Definition, Part of speech, Pattern, Examples (ngăn bằng " | "), Topic, Phonetic.
 */
public class ForumCsvParser {
  static final String GROUP = "Danh sách từ";

  public Parsed parse(byte[] bytes) {
    String text = new String(bytes, StandardCharsets.UTF_8);
    if (text.startsWith("﻿")) text = text.substring(1);
    List<List<String>> rows = csv(text);
    List<String> warnings = new ArrayList<>();
    if (rows.isEmpty()) return new Parsed(null, null, List.of(), warnings);

    Map<String, Integer> col = new HashMap<>();
    List<String> head = rows.get(0);
    for (int i = 0; i < head.size(); i++) col.put(head.get(i).trim().toLowerCase(Locale.ROOT), i);
    for (String need : List.of("term", "definition")) {
      if (!col.containsKey(need)) {
        warnings.add("Thiếu cột " + need);
        return new Parsed(null, null, List.of(), warnings);
      }
    }

    String topic = null;
    List<Entry> entries = new ArrayList<>();
    for (int r = 1; r < rows.size(); r++) {
      List<String> row = rows.get(r);
      String term = get(row, col, "term");
      String meaning = get(row, col, "definition");
      if (term == null && meaning == null) continue;
      if (term == null || meaning == null) {
        warnings.add("Dòng " + (r + 1) + " thiếu từ hoặc nghĩa, đã bỏ qua");
        continue;
      }
      if (topic == null) topic = get(row, col, "topic");

      String posRaw = get(row, col, "part of speech");
      String[] kind = kind(posRaw, term);
      String ipa = get(row, col, "phonetic");
      if (ipa != null && !ipa.startsWith("/")) ipa = "/" + ipa + "/";
      String examples = get(row, col, "examples");
      if (examples != null) {
        examples = String.join("\n", java.util.Arrays.stream(examples.split("\\s*\\|\\s*"))
            .map(String::trim).filter(x -> !x.isEmpty()).toList());
      }
      entries.add(new Entry(term, ipa, posRaw, kind[0], kind[1], meaning, examples, List.of(), null,
          String.valueOf(r), get(row, col, "pattern")));
    }
    return new Parsed(null, topic, entries.isEmpty() ? List.of() : List.of(new Block(GROUP, null, false, entries)),
        warnings);
  }

  /** Từ loại tiếng Việt → [pos, entry_type]. */
  static String[] kind(String posRaw, String term) {
    String p = posRaw == null ? "" : posRaw.trim().toLowerCase(Locale.ROOT);
    boolean phrase = term.trim().contains(" ");
    return switch (p) {
      case "danh từ" -> new String[] {"n", phrase ? "PHRASE" : "WORD"};
      case "cụm danh từ" -> new String[] {"n", "PHRASE"};
      case "động từ" -> new String[] {"v", phrase ? "PHRASE" : "WORD"};
      case "cụm động từ" -> new String[] {"v", "PHRASAL_VERB"};
      case "tính từ" -> new String[] {"adj", phrase ? "PHRASE" : "WORD"};
      case "cụm tính từ" -> new String[] {"adj", "PHRASE"};
      case "trạng từ" -> new String[] {"adv", phrase ? "PHRASE" : "WORD"};
      case "cụm giới từ" -> new String[] {"prep", "PHRASE"};
      case "thành ngữ" -> new String[] {"idiom", "PHRASE"};
      default -> new String[] {null, phrase ? "PHRASE" : "WORD"};
    };
  }

  private static String get(List<String> row, Map<String, Integer> col, String name) {
    Integer i = col.get(name);
    if (i == null || i >= row.size()) return null;
    String v = row.get(i).trim();
    return v.isEmpty() ? null : v;
  }

  /** CSV theo RFC 4180: ô trong ngoặc kép, "" là một dấu ngoặc kép, ô được xuống dòng. */
  static List<List<String>> csv(String text) {
    List<List<String>> rows = new ArrayList<>();
    List<String> row = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < text.length(); i++) {
      char ch = text.charAt(i);
      if (quoted) {
        if (ch == '"') {
          if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
            cell.append('"');
            i++;
          } else {
            quoted = false;
          }
        } else {
          cell.append(ch);
        }
      } else if (ch == '"') {
        quoted = true;
      } else if (ch == ',') {
        row.add(cell.toString());
        cell.setLength(0);
      } else if (ch == '\n' || ch == '\r') {
        if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
        row.add(cell.toString());
        cell.setLength(0);
        if (!(row.size() == 1 && row.get(0).isEmpty())) rows.add(row);
        row = new ArrayList<>();
      } else {
        cell.append(ch);
      }
    }
    if (cell.length() > 0 || !row.isEmpty()) {
      row.add(cell.toString());
      rows.add(row);
    }
    return rows;
  }
}
