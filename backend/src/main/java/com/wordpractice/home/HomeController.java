package com.wordpractice.home;

import com.wordpractice.common.StudyClock;
import com.wordpractice.learn.RoadmapService;
import com.wordpractice.review.ReviewService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Trang chủ (việc hôm nay, chuỗi ngày, tiến độ) và Lịch sử. */
@RestController
@RequestMapping("/api")
public class HomeController {
  private final JdbcClient db;
  private final StudyClock clock;
  private final ReviewService review;
  private final RoadmapService roadmap;

  public HomeController(JdbcClient db, StudyClock clock, ReviewService review, RoadmapService roadmap) {
    this.db = db;
    this.clock = clock;
    this.review = review;
    this.roadmap = roadmap;
  }

  @GetMapping("/home")
  Map<String, Object> home() {
    Map<String, Object> out = new LinkedHashMap<>();
    LocalDate today = clock.today();
    out.put("today", today.toString());

    Map<String, Object> rv = review.summary();
    out.put("reviewDue", rv.get("due"));
    out.put("reviewNew", rv.get("newToday"));
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> decks = (List<Map<String, Object>>) rv.get("decks");
    out.put("reviewDecks", decks.stream().filter(d -> ((Integer) d.get("due")) > 0)
        .map(d -> d.get("name")).toList());

    // Bài đang làm dở
    Map<String, Object> open = db.sql("""
        select a.id, a.lesson_id, l.title, t.title as track_title, a.total,
          (select count(*) from attempt_answer aa where aa.attempt_id = a.id) as answered
        from attempt a join lesson l on l.id = a.lesson_id join track t on t.id = l.track_id
        where a.kind = 'PRACTICE' and a.status = 'IN_PROGRESS' and a.started_at > now() - interval '12 hours'
        order by a.started_at desc limit 1
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("attemptId", rs.getLong("id"));
          m.put("lessonId", rs.getLong("lesson_id"));
          m.put("lessonTitle", rs.getString("title"));
          m.put("trackTitle", rs.getString("track_title"));
          m.put("total", rs.getInt("total"));
          m.put("answered", rs.getInt("answered"));
          return m;
        }).optional().orElse(null);
    out.put("inProgress", open);

    // Bài kế tiếp trong lộ trình Từ vựng
    Map<String, Object> next = db.sql("""
        select l.id, l.title, t.id as track_id, t.title as track_title, coalesce(p.cards_seen, 0) as cards_seen,
          (select count(*) from lesson_vocab lv where lv.lesson_id = l.id) as words
        from lesson l join track t on t.id = l.track_id
        left join lesson_progress p on p.lesson_id = l.id
        where t.skill = 'VOCAB' and not t.hidden and not l.hidden and coalesce(p.status, 'NOT_STARTED') <> 'DONE'
        order by t.id = (select l2.track_id from attempt a join lesson l2 on l2.id = a.lesson_id
                           order by a.started_at desc limit 1) desc nulls last,
          t.collection = 'MINE' desc, t.ord, t.title, l.ord limit 1
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("lessonId", rs.getLong("id"));
          m.put("lessonTitle", rs.getString("title"));
          m.put("trackId", rs.getLong("track_id"));
          m.put("trackTitle", rs.getString("track_title"));
          m.put("cardsSeen", rs.getInt("cards_seen"));
          m.put("words", rs.getInt("words"));
          return m;
        }).optional().orElse(null);
    out.put("nextLesson", next);

    out.put("streak", streak(today));

    // Tiến độ Từ vựng
    List<Map<String, Object>> tracks = roadmap.vocabTracks(null);
    int done = tracks.stream().mapToInt(t -> (Integer) t.get("done")).sum();
    int total = tracks.stream().mapToInt(t -> (Integer) t.get("lessons")).sum();
    Map<String, Object> vocab = new LinkedHashMap<>();
    vocab.put("done", done);
    vocab.put("total", total);
    vocab.put("tracks", tracks.size());
    vocab.put("wordsLearned", db.sql("""
        select count(*) from review_state s join review_card c on c.id = s.card_id
        where c.entry_id is not null and s.reps > 0
        """).query(Integer.class).single());
    vocab.put("wordsTotal", tracks.stream().mapToInt(t -> (Integer) t.get("words") + (Integer) t.get("collocations")).sum());
    out.put("vocab", vocab);

    // Writing: số đề đã viết, band gần nhất, bài nháp đang dở
    Map<String, Object> writing = db.sql("""
        select (select count(*) from writing_prompt where not hidden and task in ('T1','T2')),
          (select count(distinct prompt_id) from writing_submission where status <> 'DRAFT'),
          (select band_overall from writing_submission where status = 'GRADED' order by submitted_at desc nulls last limit 1)
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("prompts", rs.getInt(1));
          m.put("written", rs.getInt(2));
          m.put("lastBand", rs.getBigDecimal(3));
          return m;
        }).single();
    writing.put("draft", db.sql("""
        select s.prompt_id, p.task, left(p.prompt_md, 90), s.word_count from writing_submission s
        join writing_prompt p on p.id = s.prompt_id
        where s.status = 'DRAFT' and s.word_count > 0 and not p.hidden order by s.created_at desc limit 1
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("promptId", rs.getLong(1));
          m.put("task", rs.getString(2));
          m.put("prompt", rs.getString(3));
          m.put("words", rs.getInt(4));
          return m;
        }).optional().orElse(null));
    out.put("writing", writing);

    // Speaking: chủ đề đã luyện trong bộ đề mới nhất, band gần nhất
    out.put("speaking", db.sql("""
        with cur as (select id from speaking_set where not hidden order by period_from desc nulls last, id desc limit 1)
        select (select count(*) from speaking_topic t where t.set_id = (select id from cur) and not t.hidden),
          (select count(distinct q.topic_id) from speaking_submission s join speaking_question q on q.id = s.question_id
             join speaking_topic t on t.id = q.topic_id where t.set_id = (select id from cur)),
          (select band_overall from speaking_submission where band_overall is not null order by created_at desc limit 1)
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("topics", rs.getInt(1));
          m.put("practiced", rs.getInt(2));
          m.put("lastBand", rs.getBigDecimal(3));
          return m;
        }).single());

    Map<String, Object> todayStats = db.sql("select active_seconds, lessons_done, cards_reviewed from study_day where day = :d")
        .param("d", Date.valueOf(today)).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("activeSeconds", rs.getInt(1));
          m.put("lessonsDone", rs.getInt(2));
          m.put("cardsReviewed", rs.getInt(3));
          return m;
        }).optional().orElse(Map.of("activeSeconds", 0, "lessonsDone", 0, "cardsReviewed", 0));
    out.put("todayStats", todayStats);
    return out;
  }

  /** Số liệu cho thanh trên cùng: thẻ đến hạn và chuỗi ngày. */
  @GetMapping("/nav")
  Map<String, Object> nav() {
    Map<String, Object> rv = review.summary();
    Map<String, Object> st = streak(clock.today());
    return Map.of("due", (Integer) rv.get("due") + (Integer) rv.get("newToday"), "streak", st.get("current"));
  }

  /** Chuỗi ngày học: hôm nay chưa học thì vẫn tính chuỗi đến hôm qua. */
  private Map<String, Object> streak(LocalDate today) {
    List<LocalDate> days = db.sql("""
        select day from study_day
        where active_seconds > 0 or lessons_done > 0 or cards_reviewed > 0
        order by day
        """).query((rs, i) -> rs.getDate(1).toLocalDate()).list();
    Set<LocalDate> set = new HashSet<>(days);
    int current = 0;
    LocalDate d = set.contains(today) ? today : today.minusDays(1);
    while (set.contains(d)) {
      current++;
      d = d.minusDays(1);
    }
    int best = 0;
    int run = 0;
    LocalDate prev = null;
    for (LocalDate x : days) {
      run = prev != null && prev.plusDays(1).equals(x) ? run + 1 : 1;
      best = Math.max(best, run);
      prev = x;
    }
    LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
    List<Map<String, Object>> week = new ArrayList<>();
    String[] labels = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    for (int i = 0; i < 7; i++) {
      LocalDate x = monday.plusDays(i);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("date", x.toString());
      m.put("label", labels[i]);
      m.put("day", x.getDayOfMonth());
      m.put("done", set.contains(x));
      m.put("today", x.equals(today));
      week.add(m);
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("current", current);
    out.put("best", Math.max(best, current));
    out.put("studiedToday", set.contains(today));
    out.put("week", week);
    return out;
  }

  @GetMapping("/history")
  Map<String, Object> history(@RequestParam(defaultValue = "60") int limit) {
    List<Map<String, Object>> attempts = db.sql("""
        select a.id, a.kind, a.status, a.started_at, a.finished_at, a.time_spent_sec, a.correct, a.counted_total,
          a.total, a.score_pct, a.stars, l.id as lesson_id, l.title, t.title as track_title
        from attempt a join lesson l on l.id = a.lesson_id join track t on t.id = l.track_id
        where a.status <> 'ABANDONED'
        order by a.started_at desc limit :n
        """).param("n", Math.min(200, Math.max(1, limit))).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("kind", rs.getString("kind"));
          m.put("status", rs.getString("status"));
          m.put("startedAt", rs.getTimestamp("started_at").toInstant().toString());
          m.put("timeSpentSec", rs.getInt("time_spent_sec"));
          m.put("correct", rs.getObject("correct"));
          m.put("countedTotal", rs.getObject("counted_total"));
          m.put("total", rs.getObject("total"));
          m.put("scorePct", rs.getObject("score_pct"));
          m.put("stars", rs.getObject("stars"));
          m.put("lessonId", rs.getLong("lesson_id"));
          m.put("lessonTitle", rs.getString("title"));
          m.put("trackTitle", rs.getString("track_title"));
          return m;
        }).list();
    List<Map<String, Object>> days = db.sql("""
        select day, active_seconds, lessons_done, cards_reviewed from study_day order by day desc limit 30
        """).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("day", rs.getDate(1).toLocalDate().toString());
          m.put("activeSeconds", rs.getInt(2));
          m.put("lessonsDone", rs.getInt(3));
          m.put("cardsReviewed", rs.getInt(4));
          return m;
        }).list();
    // Bài Writing đã nộp và các buổi luyện Speaking có câu trả lời
    List<Map<String, Object>> skills = db.sql("""
        select * from (
          select 'WRITING' as kind, s.id, coalesce(s.submitted_at, s.created_at) as at, p.task as sub,
            left(p.prompt_md, 140) as title, s.band_overall as band, s.status, s.word_count as n, s.time_spent_sec as secs
          from writing_submission s join writing_prompt p on p.id = s.prompt_id where s.status <> 'DRAFT'
          union all
          select 'SPEAKING', t.id, sp.started_at, t.kind,
            case when t.kind = 'P2' then 'Đề ' || t.no || ': ' || t.title else t.no || '. ' || t.title end,
            round(avg(s.band_overall) * 2) / 2, case when count(s.band_overall) > 0 then 'GRADED' else 'SAVED' end,
            count(s.id)::int, extract(epoch from coalesce(sp.finished_at, max(s.created_at)) - sp.started_at)::int
          from speaking_practice sp join speaking_topic t on t.id = sp.topic_id
          join speaking_submission s on s.practice_id = sp.id
          group by sp.id, t.id
        ) x order by at desc limit :n
        """).param("n", Math.min(200, Math.max(1, limit))).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("kind", rs.getString("kind"));
          m.put("id", rs.getLong("id"));
          m.put("at", rs.getTimestamp("at").toInstant().toString());
          m.put("sub", rs.getString("sub"));
          m.put("title", rs.getString("title"));
          m.put("band", rs.getBigDecimal("band"));
          m.put("status", rs.getString("status"));
          m.put("count", rs.getInt("n"));
          m.put("timeSpentSec", rs.getObject("secs"));
          return m;
        }).list();
    return Map.of("attempts", attempts, "days", days, "skills", skills);
  }
}
