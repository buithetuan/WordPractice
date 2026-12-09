package com.wordpractice.review;

import java.time.Duration;
import java.time.Instant;

/**
 * Lịch ôn FSRS (tham số mặc định FSRS-4.5, độ nhớ mục tiêu 90%).
 * Thẻ mới / đang học: Chưa nhớ gặp lại sau 1 phút, Khó sau 10 phút, Nhớ và Dễ chuyển sang ôn theo ngày.
 */
public final class Fsrs {
  private Fsrs() {}

  private static final double[] W = {
      0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031, 1.6474,
      0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755};
  private static final double DECAY = -0.5;
  private static final double FACTOR = 19.0 / 81.0;
  private static final double RETENTION = 0.9;
  private static final int MAX_DAYS = 36500;

  public static final Duration AGAIN_STEP = Duration.ofMinutes(1);
  public static final Duration HARD_STEP = Duration.ofMinutes(10);
  public static final Duration RELEARN_STEP = Duration.ofMinutes(10);

  public record State(String state, Double stability, Double difficulty, int reps, int lapses, Instant lastReviewedAt) {
    public static State fresh() {
      return new State("NEW", null, null, 0, 0, null);
    }
  }

  /** Kết quả sau một lần đánh giá. intervalDays: số ngày (có thể lẻ với bước phút). */
  public record Next(String state, double stability, double difficulty, int reps, int lapses,
                     Instant dueAt, double intervalDays) {}

  public static Next next(State s, int rating, Instant now) {
    if (rating < 1 || rating > 4) throw new IllegalArgumentException("rating 1..4");
    return switch (s.state()) {
      case "NEW" -> fromNew(s, rating, now);
      case "LEARNING", "RELEARNING" -> fromLearning(s, rating, now);
      default -> fromReview(s, rating, now);
    };
  }

  private static Next fromNew(State s, int r, Instant now) {
    double st = W[r - 1];
    double d = initD(r);
    return switch (r) {
      case 1 -> minutes("LEARNING", st, d, s, 0, now, AGAIN_STEP);
      case 2 -> minutes("LEARNING", st, d, s, 0, now, HARD_STEP);
      case 3 -> days(st, d, s, 0, now, interval(st));
      default -> days(st, d, s, 0, now, Math.max(interval(st), interval(W[2]) + 1));
    };
  }

  private static Next fromLearning(State s, int r, Instant now) {
    double st = s.stability() == null ? W[2] : s.stability();
    double d = nextD(s.difficulty() == null ? initD(3) : s.difficulty(), r);
    return switch (r) {
      case 1 -> minutes(s.state(), st, d, s, 0, now, AGAIN_STEP);
      case 2 -> minutes(s.state(), st, d, s, 0, now, HARD_STEP);
      case 3 -> days(st, d, s, 0, now, interval(st));
      default -> days(st, d, s, 0, now, interval(st) + 1);
    };
  }

  private static Next fromReview(State s, int r, Instant now) {
    double st = s.stability() == null ? W[2] : s.stability();
    double d0 = s.difficulty() == null ? initD(3) : s.difficulty();
    double elapsed = s.lastReviewedAt() == null ? 0
        : Math.max(0, Duration.between(s.lastReviewedAt(), now).toSeconds() / 86400.0);
    double ret = Math.pow(1 + FACTOR * elapsed / st, DECAY);
    double d = nextD(d0, r);
    if (r == 1) {
      double sf = Math.min(st, W[11] * Math.pow(d0, -W[12]) * (Math.pow(st + 1, W[13]) - 1) * Math.exp((1 - ret) * W[14]));
      return minutes("RELEARNING", sf, d, s, 1, now, RELEARN_STEP);
    }
    double hardS = recall(d0, st, ret, 2);
    double goodS = recall(d0, st, ret, 3);
    double easyS = recall(d0, st, ret, 4);
    int hard = interval(hardS);
    int good = interval(goodS);
    int easy = interval(easyS);
    hard = Math.min(hard, good);
    good = Math.max(good, hard + 1);
    easy = Math.max(easy, good + 1);
    return switch (r) {
      case 2 -> days(hardS, d, s, 0, now, hard);
      case 3 -> days(goodS, d, s, 0, now, good);
      default -> days(easyS, d, s, 0, now, easy);
    };
  }

  private static double recall(double d, double s, double r, int rating) {
    double hard = rating == 2 ? W[15] : 1;
    double easy = rating == 4 ? W[16] : 1;
    return s * (1 + Math.exp(W[8]) * (11 - d) * Math.pow(s, -W[9]) * (Math.exp((1 - r) * W[10]) - 1) * hard * easy);
  }

  private static double initD(int r) {
    return clampD(W[4] - (r - 3) * W[5]);
  }

  private static double nextD(double d, int r) {
    double nd = d - W[6] * (r - 3);
    return clampD(W[7] * initD(3) + (1 - W[7]) * nd);
  }

  private static double clampD(double d) {
    return Math.min(10, Math.max(1, d));
  }

  static int interval(double s) {
    double ivl = s / FACTOR * (Math.pow(RETENTION, 1 / DECAY) - 1);
    return (int) Math.min(MAX_DAYS, Math.max(1, Math.round(ivl)));
  }

  private static Next minutes(String state, double st, double d, State s, int lapse, Instant now, Duration step) {
    return new Next(state, st, d, s.reps() + 1, s.lapses() + lapse, now.plus(step), step.toSeconds() / 86400.0);
  }

  private static Next days(double st, double d, State s, int lapse, Instant now, int days) {
    return new Next("REVIEW", st, d, s.reps() + 1, s.lapses() + lapse, now.plus(Duration.ofDays(days)), days);
  }

  /** Nhãn khoảng cách cho nút đánh giá: "1 phút", "4 ngày", "2,5 tháng", "1,2 năm". */
  public static String label(double days) {
    if (days < 1) {
      long min = Math.max(1, Math.round(days * 1440));
      return min < 60 ? min + " phút" : Math.round(min / 60.0) + " giờ";
    }
    if (days < 30) return Math.round(days) + " ngày";
    if (days < 365) return trim(days / 30.0) + " tháng";
    return trim(days / 365.0) + " năm";
  }

  private static String trim(double v) {
    double r = Math.round(v * 10) / 10.0;
    return (r == Math.floor(r) ? String.valueOf((long) r) : String.valueOf(r)).replace('.', ',');
  }
}
