package com.wordpractice.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;

/** Chuẩn hoá chuỗi, slug, băm. */
public final class Text {
  private Text() {}

  /** Chữ thường, bỏ dấu câu ở hai đầu, gộp khoảng trắng. Giữ dấu tiếng Việt. */
  public static String norm(String s) {
    if (s == null) return "";
    String t = s.replace(' ', ' ').replace('’', '\'').replace('‘', '\'')
        .toLowerCase(Locale.ROOT).trim();
    t = t.replaceAll("\\s+", " ");
    t = t.replaceAll("^[\\p{Punct}\\s]+|[\\p{Punct}\\s]+$", "");
    return t;
  }

  /** Slug ASCII: bỏ dấu, nối bằng gạch ngang. */
  public static String slug(String s) {
    String t = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D')
        .toLowerCase(Locale.ROOT);
    t = t.replace("&", " and ").replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    return t.isEmpty() ? "x" : t;
  }

  /** Gộp khoảng trắng, bỏ khoảng trắng hai đầu; null nếu rỗng. */
  public static String clean(String s) {
    if (s == null) return null;
    String t = s.replace(' ', ' ').replaceAll("[\\t\\x0B\\f\\r]+", " ").replaceAll(" {2,}", " ").trim();
    return t.isEmpty() ? null : t;
  }

  public static String sha256(byte[] data) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public static String sha256(String s) {
    return sha256(s.getBytes(StandardCharsets.UTF_8));
  }

  /** Viết hoa chữ đầu mỗi từ cho tiêu đề toàn chữ hoa: "URBANISATION, CITIES & TRANSPORT". */
  public static String titleCase(String s) {
    if (s == null) return null;
    if (!s.equals(s.toUpperCase(Locale.ROOT))) return s.trim();
    StringBuilder b = new StringBuilder();
    boolean start = true;
    for (char c : s.trim().toLowerCase(Locale.ROOT).toCharArray()) {
      b.append(start && Character.isLetter(c) ? Character.toUpperCase(c) : c);
      start = !Character.isLetterOrDigit(c) && c != '\'';
    }
    return b.toString().replace(" And ", " and ").replace(" Of ", " of ");
  }

  public static boolean hasNonAscii(String s) {
    return s != null && s.chars().anyMatch(c -> c > 127);
  }
}
