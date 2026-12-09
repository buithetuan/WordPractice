package com.wordpractice.review;

import com.wordpractice.common.ApiException;
import com.wordpractice.common.Json;
import com.wordpractice.common.StudyClock;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bộ thẻ, thẻ, lịch ôn FSRS. */
@Service
public class ReviewService {
  private final JdbcClient db;
  private final Json json;
  private final StudyClock clock;

  public ReviewService(JdbcClient db, Json json, StudyClock clock) {
    this.db = db;
    this.json = json;
    this.clock = clock;
  }

  // ---------------------------------------------------------------- cài đặt

  public int ratingLevels() {
    return db.sql("select card_rating_levels from app_settings where id = 1").query(Integer.class).optional().orElse(4);
  }

  int newPerDay() {
    return db.sql("select new_cards_per_day from app_settings where id = 1").query(Integer.class).optional().orElse(20);
  }

  int newIntroducedToday() {
    return db.sql("select count(*) from review_log where state_before = 'NEW' and reviewed_at >= :d")
        .param("d", Timestamp.from(clock.startOfToday())).query(Integer.class).single();
  }

  // ---------------------------------------------------------------- tổng quan

  public Map<String, Object> summary() {
    Instant now = Instant.now();
    int due = db.sql("select count(*) from review_state s join review_card c on c.id = s.card_id "
            + "join review_deck d on d.id = c.deck_id where not d.archived and s.state <> 'NEW' and s.due_at <= :n")
        .param("n", Timestamp.from(now)).query(Integer.class).single();
    int newWaiting = db.sql("select count(*) from review_state s join review_card c on c.id = s.card_id "
            + "join review_deck d on d.id = c.deck_id where not d.archived and s.state = 'NEW'")
        .query(Integer.class).single();
    int newToday = Math.max(0, Math.min(newWaiting, newPerDay() - newIntroducedToday()));

    List<Map<String, Object>> forecast = new ArrayList<>();
    LocalDate today = clock.today();
    for (int i = 0; i < 7; i++) {
      LocalDate day = today.plusDays(i);
      Instant end = day.plusDays(1).atStartOfDay(clock.zone()).toInstant();
      Instant start = day.atStartOfDay(clock.zone()).toInstant();
      int n = db.sql("select count(*) from review_state s join review_card c on c.id = s.card_id "
              + "join review_deck d on d.id = c.deck_id where not d.archived and s.state <> 'NEW' "
              + "and s.due_at < :e and (:first or s.due_at >= :s)")
          .param("e", Timestamp.from(end)).param("s", Timestamp.from(start)).param("first", i == 0)
          .query(Integer.class).single();
      Map<String, Object> f = new LinkedHashMap<>();
      f.put("date", day.toString());
      f.put("count", n + (i == 0 ? newToday : 0));
      forecast.add(f);
    }

    List<Map<String, Object>> decks = db.sql("""
        select d.id, d.name, d.kind, d.track_id, max(t.collection) as collection,
          count(c.id) as total,
          count(*) filter (where s.state <> 'NEW' and s.due_at <= :n) as due,
          count(*) filter (where s.state = 'NEW') as fresh,
          count(*) filter (where s.state = 'REVIEW' and s.stability >= 21) as known
        from review_deck d
        left join review_card c on c.deck_id = d.id
        left join review_state s on s.card_id = c.id
        left join track t on t.id = d.track_id
        where not d.archived
        group by d.id order by d.kind = 'MANUAL', d.created_at
        """).param("n", Timestamp.from(now)).query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getLong("id"));
          m.put("name", rs.getString("name"));
          m.put("kind", rs.getString("kind"));
          m.put("collection", rs.getString("collection"));
          m.put("total", rs.getInt("total"));
          m.put("due", rs.getInt("due"));
          m.put("fresh", rs.getInt("fresh"));
          int total = rs.getInt("total");
          m.put("knownPct", total == 0 ? 0 : Math.round(rs.getInt("known") * 100.0 / total));
          return m;
        }).list();

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("due", due);
    out.put("newToday", newToday);
    out.put("ratingLevels", ratingLevels());
    out.put("forecast", forecast);
    out.put("decks", decks);
    return out;
  }

  // ---------------------------------------------------------------- phiên ôn

  private static final String CARD_SELECT = """
      select c.id as card_id, c.entry_id, d.id as deck_id, d.name as deck_name,
        coalesce(e.headword, c.front) as headword, e.ipa, e.pos, e.pos_raw, e.entry_type,
        coalesce(e.meaning_vi, c.back) as meaning, coalesce(e.example_en, c.example) as example,
        coalesce(e.glosses, '[]'::jsonb)::text as glosses, e.note, e.usage_note as usage,
        s.state, s.stability, s.difficulty, s.reps, s.lapses, s.last_reviewed_at, s.due_at
      from review_card c
      join review_deck d on d.id = c.deck_id
      join review_state s on s.card_id = c.id
      left join vocab_entry e on e.id = c.entry_id
      """;

  public Map<String, Object> session(Long deckId) {
    Instant now = Instant.now();
    String deckFilter = deckId == null ? "" : " and d.id = :deck";
    var dueQ = db.sql(CARD_SELECT + " where not d.archived and s.state <> 'NEW' and s.due_at <= :n" + deckFilter
            + " order by s.due_at limit 200")
        .param("n", Timestamp.from(now));
    if (deckId != null) dueQ = dueQ.param("deck", deckId);
    List<CardView> cards = new ArrayList<>(dueQ.query((rs, i) -> card(rs, now)).list());

    int newLimit = Math.max(0, newPerDay() - newIntroducedToday());
    if (newLimit > 0) {
      var newQ = db.sql(CARD_SELECT + " where not d.archived and s.state = 'NEW'" + deckFilter
              + " order by c.created_at, c.id limit :lim")
          .param("lim", newLimit);
      if (deckId != null) newQ = newQ.param("deck", deckId);
      cards.addAll(newQ.query((rs, i) -> card(rs, now)).list());
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("ratingLevels", ratingLevels());
    out.put("cards", cards);
    if (deckId != null) {
      out.put("deckName", db.sql("select name from review_deck where id = :id").param("id", deckId)
          .query(String.class).optional().orElse(null));
    }
    return out;
  }

  private CardView card(ResultSet rs, Instant now) throws SQLException {
    Fsrs.State st = state(rs);
    return new CardView(rs.getLong("card_id"), (Long) rs.getObject("entry_id"), rs.getLong("deck_id"),
        rs.getString("deck_name"), rs.getString("headword"), rs.getString("ipa"), rs.getString("pos"),
        rs.getString("pos_raw"), rs.getString("entry_type"), rs.getString("meaning"), rs.getString("example"),
        json.read(rs.getString("glosses")), rs.getString("note"), rs.getString("usage"), st.state(), true,
        previews(st, now));
  }

  static Fsrs.State state(ResultSet rs) throws SQLException {
    Timestamp last = rs.getTimestamp("last_reviewed_at");
    Number s = (Number) rs.getObject("stability");
    Number d = (Number) rs.getObject("difficulty");
    return new Fsrs.State(rs.getString("state"), s == null ? null : s.doubleValue(), d == null ? null : d.doubleValue(),
        rs.getInt("reps"), rs.getInt("lapses"), last == null ? null : last.toInstant());
  }

  public static List<CardView.Preview> previews(Fsrs.State st, Instant now) {
    List<CardView.Preview> out = new ArrayList<>();
    for (int r = 1; r <= 4; r++) out.add(new CardView.Preview(r, Fsrs.label(Fsrs.next(st, r, now).intervalDays())));
    return out;
  }

  // ---------------------------------------------------------------- đánh giá

  @Transactional
  public Map<String, Object> rate(long cardId, int rating, Integer durationMs) {
    if (ratingLevels() == 2 && rating != 1 && rating != 3) throw ApiException.bad("Chế độ 2 mức chỉ có Chưa nhớ / Nhớ");
    Instant now = Instant.now();
    Fsrs.State st = db.sql("select * from review_state where card_id = :c for update").param("c", cardId)
        .query((rs, i) -> state(rs)).optional().orElseThrow(() -> ApiException.notFound("thẻ"));
    Fsrs.Next next = Fsrs.next(st, rating, now);
    db.sql("""
        update review_state set state = :s, due_at = :due, stability = :st, difficulty = :d,
          reps = :reps, lapses = :lapses, last_reviewed_at = :now where card_id = :c
        """).param("s", next.state()).param("due", Timestamp.from(next.dueAt()))
        .param("st", (float) next.stability()).param("d", (float) next.difficulty())
        .param("reps", next.reps()).param("lapses", next.lapses()).param("now", Timestamp.from(now))
        .param("c", cardId).update();
    db.sql("insert into review_log (card_id, rating, state_before, interval_days, duration_ms) values (:c, :r, :b, :i, :ms)")
        .param("c", cardId).param("r", rating).param("b", st.state()).param("i", (float) next.intervalDays())
        .param("ms", durationMs).update();
    int seconds = durationMs == null ? 0 : (int) Math.min(120, Math.round(durationMs / 1000.0));
    clock.record(seconds, 0, 1);

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("cardId", cardId);
    out.put("state", next.state());
    out.put("dueAt", next.dueAt().toString());
    out.put("intervalLabel", Fsrs.label(next.intervalDays()));
    out.put("againSoon", next.intervalDays() < 1);
    out.put("previews", previews(new Fsrs.State(next.state(), next.stability(), next.difficulty(),
        next.reps(), next.lapses(), now), now.plus(java.time.Duration.ofSeconds(Math.round(next.intervalDays() * 86400)))));
    return out;
  }

  // ---------------------------------------------------------------- thêm thẻ

  /** Bộ tự động của chủ đề, tạo khi dùng lần đầu. */
  long trackDeck(long trackId) {
    return db.sql("select id from review_deck where kind = 'TRACK' and track_id = :t").param("t", trackId)
        .query(Long.class).optional().orElseGet(() -> {
          String name = db.sql("select title || case when collection = 'FORUM' then ' (Forum)' else '' end from track where id = :t")
              .param("t", trackId).query(String.class).single();
          return db.sql("""
              insert into review_deck (name, kind, track_id) values (:n, 'TRACK', :t)
              on conflict (track_id) where kind = 'TRACK' do update set archived = false
              returning id
              """).param("n", name).param("t", trackId).query(Long.class).single();
        });
  }

  Long trackOfEntry(long entryId) {
    return db.sql("""
        select l.track_id from lesson_vocab lv join lesson l on l.id = lv.lesson_id
        where lv.entry_id = :e order by l.hidden, l.ord limit 1
        """).param("e", entryId).query(Long.class).optional().orElse(null);
  }

  /** Thêm từ vào bộ ôn của chủ đề chứa nó. Trả về id thẻ. */
  @Transactional
  public long addEntry(long entryId) {
    Long trackId = trackOfEntry(entryId);
    if (trackId == null) throw ApiException.notFound("chủ đề của từ");
    long deckId = trackDeck(trackId);
    db.sql("update review_deck set archived = false where id = :d").param("d", deckId).update();
    Long cardId = db.sql("""
        insert into review_card (deck_id, entry_id) values (:d, :e)
        on conflict (deck_id, entry_id) do nothing returning id
        """).param("d", deckId).param("e", entryId).query(Long.class).optional().orElse(null);
    if (cardId == null) {
      return db.sql("select id from review_card where deck_id = :d and entry_id = :e")
          .param("d", deckId).param("e", entryId).query(Long.class).single();
    }
    db.sql("insert into review_state (card_id) values (:c)").param("c", cardId).update();
    return cardId;
  }

  @Transactional
  public Map<String, Object> addEntries(List<Long> entryIds) {
    int added = 0;
    for (Long id : entryIds) {
      int before = db.sql("select count(*) from review_card").query(Integer.class).single();
      addEntry(id);
      int after = db.sql("select count(*) from review_card").query(Integer.class).single();
      added += after - before;
    }
    return Map.of("added", added, "total", entryIds.size());
  }

  /** Đánh giá ngay trên màn học thẻ: thêm vào bộ ôn của chủ đề nếu chưa có rồi xếp lịch. */
  @Transactional
  public Map<String, Object> rateEntry(long entryId, int rating, Integer durationMs) {
    long cardId = addEntry(entryId);
    return rate(cardId, rating, durationMs);
  }

  /** Bộ tự tạo từ danh sách dán vào: mỗi dòng "từ<ngăn cách>nghĩa[<ngăn cách>ví dụ]". */
  @Transactional
  public Map<String, Object> createManualDeck(String name, String text, String separator) {
    if (name == null || name.isBlank()) throw ApiException.bad("Cần tên bộ thẻ");
    String sep = separator == null || separator.isEmpty() ? "\t" : separator.replace("\\t", "\t");
    List<String[]> rows = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    for (String line : (text == null ? "" : text).split("\\R")) {
      if (line.isBlank()) continue;
      String[] parts = line.split(java.util.regex.Pattern.quote(sep), 3);
      if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) {
        skipped.add(line.trim());
        continue;
      }
      rows.add(new String[] {parts[0].trim(), parts[1].trim(), parts.length > 2 ? parts[2].trim() : null});
    }
    if (rows.isEmpty()) throw ApiException.bad("Không có dòng nào đúng dạng từ" + (sep.equals("\t") ? " [Tab] " : " " + sep + " ") + "nghĩa");
    long deckId = db.sql("insert into review_deck (name, kind) values (:n, 'MANUAL') returning id")
        .param("n", name.trim()).query(Long.class).single();
    for (String[] r : rows) {
      long cardId = db.sql("insert into review_card (deck_id, front, back, example) values (:d, :f, :b, :x) returning id")
          .param("d", deckId).param("f", r[0]).param("b", r[1]).param("x", r[2]).query(Long.class).single();
      db.sql("insert into review_state (card_id) values (:c)").param("c", cardId).update();
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("deckId", deckId);
    out.put("added", rows.size());
    out.put("skipped", skipped);
    return out;
  }

  @Transactional
  public void archiveDeck(long deckId) {
    db.sql("update review_deck set archived = true where id = :d").param("d", deckId).update();
  }
}
