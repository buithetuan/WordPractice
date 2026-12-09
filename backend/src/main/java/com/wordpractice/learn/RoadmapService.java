package com.wordpractice.learn;

import com.wordpractice.common.ApiException;
import com.wordpractice.common.Json;
import com.wordpractice.common.StudyClock;
import com.wordpractice.review.CardView;
import com.wordpractice.review.Fsrs;
import com.wordpractice.review.ReviewService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lộ trình từ vựng: chủ đề → nhóm → bài, và dữ liệu thẻ của bài. */
@Service
public class RoadmapService {
  private final JdbcClient db;
  private final Json json;
  private final StudyClock clock;

  public RoadmapService(JdbcClient db, Json json, StudyClock clock) {
    this.db = db;
    this.json = json;
    this.clock = clock;
  }

  /** collection = null: mọi bộ. */
  public List<Map<String, Object>> vocabTracks(String collection) {
    return db.sql("""
        select t.id, t.slug, t.title, t.collection, t.description, sf.path,
          (select count(distinct lv.entry_id) from lesson l join lesson_vocab lv on lv.lesson_id = l.id
             join vocab_entry e on e.id = lv.entry_id
             where l.track_id = t.id and not l.hidden and not e.hidden and e.entry_type <> 'COLLOCATION') as words,
          (select count(distinct lv.entry_id) from lesson l join lesson_vocab lv on lv.lesson_id = l.id
             join vocab_entry e on e.id = lv.entry_id
             where l.track_id = t.id and not l.hidden and not e.hidden and e.entry_type = 'COLLOCATION') as collocations,
          (select count(*) from lesson l join lesson_vocab lv on lv.lesson_id = l.id
             join vocab_entry e on e.id = lv.entry_id
             where l.track_id = t.id and not l.hidden and not e.hidden and e.ipa is not null) as with_ipa,
          (select count(*) from lesson l where l.track_id = t.id and not l.hidden) as lessons,
          (select count(*) from lesson l join lesson_progress p on p.lesson_id = l.id
             where l.track_id = t.id and not l.hidden and p.status = 'DONE') as done,
          (select coalesce(sum(p.best_stars), 0) from lesson l join lesson_progress p on p.lesson_id = l.id
             where l.track_id = t.id and not l.hidden) as stars,
          (select count(*) from review_deck d join review_card c on c.deck_id = d.id
             join review_state s on s.card_id = c.id
             where d.kind = 'TRACK' and d.track_id = t.id and not d.archived
               and s.state <> 'NEW' and s.due_at <= :now) as due
        from track t left join source_file sf on sf.id = t.source_file_id
        where t.skill = 'VOCAB' and not t.hidden and (cast(:c as text) is null or t.collection = :c)
        order by t.ord, t.title
        """).param("now", Timestamp.from(Instant.now())).param("c", collection).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("slug", rs.getString("slug"));
          m.put("title", rs.getString("title"));
          m.put("collection", rs.getString("collection"));
          m.put("description", rs.getString("description"));
          m.put("sourcePath", rs.getString("path"));
          m.put("words", rs.getInt("words"));
          m.put("collocations", rs.getInt("collocations"));
          m.put("hasIpa", rs.getInt("with_ipa") > 0);
          m.put("lessons", rs.getInt("lessons"));
          m.put("done", rs.getInt("done"));
          m.put("stars", rs.getInt("stars"));
          m.put("due", rs.getInt("due"));
          return m;
        }).list();
  }

  public Map<String, Object> trackDetail(long trackId) {
    Map<String, Object> track = vocabTracks(null).stream().filter(t -> ((Long) t.get("id")) == trackId)
        .findFirst().orElseThrow(() -> ApiException.notFound("chủ đề"));

    List<Map<String, Object>> lessons = db.sql("""
        select l.id, l.title, l.ord, g.id as group_id, g.title as group_title, g.ord as group_ord,
          (select count(*) from lesson_vocab lv join vocab_entry e on e.id = lv.entry_id
             where lv.lesson_id = l.id and not e.hidden) as words,
          (select string_agg(x.headword, ', ') from (
             select e.headword from lesson_vocab lv join vocab_entry e on e.id = lv.entry_id
             where lv.lesson_id = l.id and not e.hidden order by lv.ord limit 5) x) as preview,
          coalesce(p.status, 'NOT_STARTED') as status, coalesce(p.best_stars, 0) as best_stars,
          p.last_score_pct, coalesce(p.cards_seen, 0) as cards_seen,
          (select a.id from attempt a where a.lesson_id = l.id and a.kind = 'PRACTICE'
             and a.status = 'IN_PROGRESS' order by a.started_at desc limit 1) as open_attempt
        from lesson l left join lesson_group g on g.id = l.group_id
        left join lesson_progress p on p.lesson_id = l.id
        where l.track_id = :t and not l.hidden
        order by l.ord
        """).param("t", trackId).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("no", i + 1);
          m.put("title", rs.getString("title"));
          m.put("groupId", rs.getObject("group_id"));
          m.put("groupTitle", rs.getString("group_title"));
          m.put("words", rs.getInt("words"));
          m.put("preview", rs.getString("preview"));
          m.put("status", rs.getString("status"));
          m.put("bestStars", rs.getInt("best_stars"));
          m.put("lastScorePct", rs.getObject("last_score_pct"));
          m.put("cardsSeen", rs.getInt("cards_seen"));
          m.put("openAttemptId", rs.getObject("open_attempt"));
          return m;
        }).list();

    List<Map<String, Object>> groups = new ArrayList<>();
    Map<Object, Map<String, Object>> byId = new LinkedHashMap<>();
    for (Map<String, Object> l : lessons) {
      Object gid = l.get("groupId");
      Map<String, Object> g = byId.get(gid);
      if (g == null) {
        g = new LinkedHashMap<>();
        g.put("id", gid);
        g.put("title", l.get("groupTitle"));
        g.put("lessons", new ArrayList<Map<String, Object>>());
        byId.put(gid, g);
        groups.add(g);
      }
      @SuppressWarnings("unchecked")
      List<Map<String, Object>> list = (List<Map<String, Object>>) g.get("lessons");
      list.add(l);
    }

    Object next = lessons.stream().filter(l -> !"DONE".equals(l.get("status"))).map(l -> l.get("id")).findFirst()
        .orElse(null);
    Map<String, Object> out = new LinkedHashMap<>(track);
    out.put("groups", groups);
    out.put("nextLessonId", next);
    out.put("starsMax", lessons.size() * 3);
    return out;
  }

  // ------------------------------------------------------------ thẻ của bài

  private static final String CARD_SELECT = """
      select e.id as entry_id, e.headword, e.ipa, e.pos, e.pos_raw, e.entry_type, e.meaning_vi as meaning,
        e.example_en as example, e.glosses::text as glosses, e.note, e.usage_note as usage,
        c.id as card_id, d.id as deck_id, d.name as deck_name,
        s.state, s.stability, s.difficulty, s.reps, s.lapses, s.last_reviewed_at
      from lesson_vocab lv
      join vocab_entry e on e.id = lv.entry_id
      join lesson l on l.id = lv.lesson_id
      left join review_deck d on d.kind = 'TRACK' and d.track_id = l.track_id
      left join review_card c on c.deck_id = d.id and c.entry_id = e.id
      left join review_state s on s.card_id = c.id
      """;

  public Map<String, Object> lessonCards(long lessonId) {
    Map<String, Object> lesson = lessonMeta(lessonId);
    Instant now = Instant.now();
    List<CardView> cards = db.sql(CARD_SELECT + " where lv.lesson_id = :l and not e.hidden order by lv.ord")
        .param("l", lessonId).query((rs, i) -> card(rs, now)).list();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("lesson", lesson);
    out.put("cards", cards);
    out.put("ratingLevels", db.sql("select card_rating_levels from app_settings where id = 1").query(Integer.class).single());
    return out;
  }

  public Map<String, Object> trackCards(long trackId) {
    Instant now = Instant.now();
    String title = db.sql("select title from track where id = :t").param("t", trackId).query(String.class)
        .optional().orElseThrow(() -> ApiException.notFound("chủ đề"));
    List<CardView> cards = db.sql(CARD_SELECT + " where l.track_id = :t and not l.hidden and not e.hidden order by l.ord, lv.ord")
        .param("t", trackId).query((rs, i) -> card(rs, now)).list();
    Map<String, Object> lesson = new LinkedHashMap<>();
    lesson.put("trackId", trackId);
    lesson.put("trackTitle", title);
    lesson.put("title", "Toàn bộ thẻ");
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("lesson", lesson);
    out.put("cards", cards);
    out.put("ratingLevels", db.sql("select card_rating_levels from app_settings where id = 1").query(Integer.class).single());
    return out;
  }

  private CardView card(ResultSet rs, Instant now) throws SQLException {
    Long cardId = (Long) rs.getObject("card_id");
    Fsrs.State st;
    if (cardId == null) {
      st = Fsrs.State.fresh();
    } else {
      Timestamp last = rs.getTimestamp("last_reviewed_at");
      Number s = (Number) rs.getObject("stability");
      Number d = (Number) rs.getObject("difficulty");
      st = new Fsrs.State(rs.getString("state"), s == null ? null : s.doubleValue(),
          d == null ? null : d.doubleValue(), rs.getInt("reps"), rs.getInt("lapses"),
          last == null ? null : last.toInstant());
    }
    return new CardView(cardId, rs.getLong("entry_id"), (Long) rs.getObject("deck_id"), rs.getString("deck_name"),
        rs.getString("headword"), rs.getString("ipa"), rs.getString("pos"), rs.getString("pos_raw"),
        rs.getString("entry_type"), rs.getString("meaning"), rs.getString("example"),
        json.read(rs.getString("glosses")), rs.getString("note"), rs.getString("usage"), st.state(), cardId != null,
        ReviewService.previews(st, now));
  }

  public Map<String, Object> lessonMeta(long lessonId) {
    Map<String, Object> m = db.sql("""
        select l.id, l.title, l.track_id, t.title as track_title, g.title as group_title, l.ord,
          (select count(*) from lesson_vocab lv join vocab_entry e on e.id = lv.entry_id
             where lv.lesson_id = l.id and not e.hidden) as words,
          (select x.id from lesson x where x.track_id = l.track_id and not x.hidden and x.ord < l.ord
             order by x.ord desc limit 1) as prev_id,
          (select x.id from lesson x where x.track_id = l.track_id and not x.hidden and x.ord > l.ord
             order by x.ord limit 1) as next_id
        from lesson l join track t on t.id = l.track_id left join lesson_group g on g.id = l.group_id
        where l.id = :l
        """).param("l", lessonId).query((rs, i) -> {
          Map<String, Object> x = new LinkedHashMap<>();
          x.put("id", rs.getLong("id"));
          x.put("title", rs.getString("title"));
          x.put("trackId", rs.getLong("track_id"));
          x.put("trackTitle", rs.getString("track_title"));
          x.put("groupTitle", rs.getString("group_title"));
          x.put("words", rs.getInt("words"));
          x.put("prevId", rs.getObject("prev_id"));
          x.put("nextId", rs.getObject("next_id"));
          return x;
        }).optional().orElseThrow(() -> ApiException.notFound("bài học"));
    return m;
  }

  @Transactional
  public void learned(long lessonId, int cardsSeen, int seconds) {
    lessonMeta(lessonId);
    db.sql("""
        insert into lesson_progress (lesson_id, status, cards_seen, updated_at)
        values (:l, 'IN_PROGRESS', :c, now())
        on conflict (lesson_id) do update set
          cards_seen = greatest(lesson_progress.cards_seen, excluded.cards_seen),
          status = case when lesson_progress.status = 'NOT_STARTED' then 'IN_PROGRESS' else lesson_progress.status end,
          updated_at = now()
        """).param("l", lessonId).param("c", cardsSeen).update();
    db.sql("""
        insert into attempt (lesson_id, kind, status, finished_at, time_spent_sec, total)
        values (:l, 'LEARN_CARDS', 'SUBMITTED', now(), :s, :c)
        """).param("l", lessonId).param("s", Math.max(0, seconds)).param("c", cardsSeen).update();
    clock.record(seconds, 0, 0);
  }
}
