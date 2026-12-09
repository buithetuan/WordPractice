-- WordPractice: toàn bộ lược đồ theo docs/DATABASE.md (40 bảng + flyway_schema_history = 41).
-- Một người dùng: bảng tiến độ không có user_id. Giá trị liệt kê dùng text + CHECK.

-- ============ 4.2 Nguồn, nhập liệu, file ============
create table source_file (
  id            bigint generated always as identity primary key,
  path          text not null unique,
  sha256        text not null,
  size_bytes    bigint not null,
  status        text not null default 'ACTIVE' check (status in ('ACTIVE','MISSING')),
  last_run_id   bigint,
  updated_at    timestamptz not null default now()
);

create table import_run (
  id            bigint generated always as identity primary key,
  started_at    timestamptz not null default now(),
  finished_at   timestamptz,
  status        text not null check (status in ('RUNNING','DONE','FAILED')),
  files_scanned int not null default 0,
  added         int not null default 0,
  updated       int not null default 0,
  hidden        int not null default 0,
  conflicts     int not null default 0,
  errors        int not null default 0
);

create table import_issue (
  id             bigint generated always as identity primary key,
  run_id         bigint not null references import_run(id) on delete cascade,
  source_file_id bigint references source_file(id),
  source_ref     text,
  severity       text not null check (severity in ('ERROR','WARNING','CONFLICT')),
  entity         text,
  entity_id      bigint,
  message        text not null,
  resolved_at    timestamptz
);
create index on import_issue (run_id);

create table media_file (
  id             bigint generated always as identity primary key,
  kind           text not null check (kind in ('IMAGE','AUDIO','VIDEO','RECORDING')),
  path           text not null unique,
  mime           text not null,
  size_bytes     bigint not null,
  sha256         text not null,
  width          int,
  height         int,
  duration_sec   numeric(8,2),
  source_file_id bigint references source_file(id),
  created_at     timestamptz not null default now()
);

-- ============ 4.11 AI ============
create table ai_call (
  id            bigint generated always as identity primary key,
  tool          text not null check (tool in ('WRITING_GRADE','SPEAKING_GRADE','FREE_ANSWER_GRADE',
                                              'ANSWER_SUGGEST','EXPLAIN','WORD_LOOKUP','TRANSCRIBE','QUESTION_GENERATE')),
  model         text not null,
  request       jsonb not null,
  response      jsonb,
  status        text not null check (status in ('OK','INVALID_OUTPUT','ERROR')),
  error         text,
  input_tokens  int,
  output_tokens int,
  latency_ms    int,
  created_at    timestamptz not null default now()
);
create index on ai_call (created_at);

-- ============ 4.1 Tài khoản và cài đặt ============
create table app_user (
  id            bigint generated always as identity primary key,
  email         text not null unique,
  password_hash text not null,
  display_name  text not null,
  created_at    timestamptz not null default now()
);

create table app_settings (
  id                 smallint primary key default 1 check (id = 1),
  font_size          text not null default 'MD'     check (font_size in ('SM','MD','LG')),
  theme              text not null default 'SYSTEM' check (theme in ('LIGHT','DARK','SYSTEM')),
  lock_lessons       boolean not null default false,
  count_unconfirmed  boolean not null default false,
  card_rating_levels smallint not null default 4 check (card_rating_levels in (2,4)),
  new_cards_per_day  int not null default 20,
  ai_daily_limit     int,
  speaking_rules     jsonb not null default '{}',
  updated_at         timestamptz not null default now()
);

insert into app_settings (id, speaking_rules) values (1, '{
  "P1": {
    "sentences": [2, 3], "words": [20, 30],
    "split_why": true,
    "reason_style": "facts: habits, times, costs, concrete examples; avoid personal feelings",
    "yes_no_sentences": [1, 2]
  },
  "P2": { "words": [250, 300], "cover_all_cue_points": true },
  "P3": { "sentences": [4, 6], "include_example_or_comparison": true }
}');

-- ============ 4.3 Lộ trình và bài học ============
create table track (
  id              bigint generated always as identity primary key,
  skill           text not null check (skill in ('VOCAB','GRAMMAR','READING','WRITING','LISTENING','SPEAKING')),
  parent_id       bigint references track(id),
  slug            text not null,
  title           text not null,
  description     text,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref),
  unique (skill, slug)
);

create table lesson_group (
  id       bigint generated always as identity primary key,
  track_id bigint not null references track(id),
  title    text not null,
  ord      int not null default 0
);

create table lesson (
  id              bigint generated always as identity primary key,
  track_id        bigint not null references track(id),
  group_id        bigint references lesson_group(id),
  slug            text not null,
  title           text not null,
  kind            text not null check (kind in ('VOCAB','GRAMMAR','READING','WRITING_SKILL','WRITING_TASK','LISTENING','SPEAKING')),
  theory_md       text,
  est_minutes     int,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref),
  unique (track_id, slug)
);

-- ============ 4.4 Từ vựng ============
create table vocab_entry (
  id              bigint generated always as identity primary key,
  headword        text not null,
  headword_norm   text not null,
  entry_type      text not null default 'WORD' check (entry_type in ('WORD','PHRASE','COLLOCATION','PHRASAL_VERB')),
  pos             text,
  pos_raw         text,
  ipa             text,
  meaning_vi      text not null,
  example_en      text,
  glosses         jsonb not null default '[]',
  note            text,
  audio_path      text,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);
create index on vocab_entry (headword_norm);

create table lesson_vocab (
  lesson_id bigint not null references lesson(id),
  entry_id  bigint not null references vocab_entry(id),
  ord       int not null default 0,
  primary key (lesson_id, entry_id)
);

-- ============ 4.5 Reading, Listening, ảnh đề ============
create table passage (
  id              bigint generated always as identity primary key,
  title           text not null,
  title_norm      text not null,
  subtitle        text,
  paragraphs      jsonb not null,
  footnotes_md    text,
  word_count      int not null,
  content_hash    text not null unique,
  origin          text not null check (origin in ('CAMBRIDGE','OLD_TEST','SELF_WRITTEN')),
  source_book     smallint,
  source_test     smallint,
  source_passage  smallint,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);
create index on passage (title_norm);

create table passage_vocab (
  passage_id bigint not null references passage(id),
  entry_id   bigint not null references vocab_entry(id),
  ord        int not null default 0,
  primary key (passage_id, entry_id)
);

create table passage_highlight (
  id              bigint generated always as identity primary key,
  passage_id      bigint not null references passage(id),
  paragraph_index int not null,
  start_offset    int not null,
  end_offset      int not null,
  note            text,
  created_at      timestamptz not null default now()
);

create table audio_track (
  id            bigint generated always as identity primary key,
  title         text not null,
  media_id      bigint references media_file(id),
  transcript_md text
);

create table chart (
  id              bigint generated always as identity primary key,
  media_id        bigint not null references media_file(id),
  chart_type      text check (chart_type in ('LINE','BAR','PIE','TABLE','MIXED','MAP','PROCESS','NATURAL_PROCESS','DIAGRAM')),
  alt_text        text,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

-- ============ 4.6 Câu hỏi ============
create table question_group (
  id              bigint generated always as identity primary key,
  lesson_id       bigint not null references lesson(id),
  passage_id      bigint references passage(id),
  audio_track_id  bigint references audio_track(id),
  audio_start_sec numeric(8,2),
  audio_end_sec   numeric(8,2),
  chart_id        bigint references chart(id),
  qtype           text not null,
  number_from     int,
  number_to       int,
  instruction_md  text,
  body_md         text,
  shared_options  jsonb,
  word_limit      int,
  method_md       text,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

create table question (
  id                 bigint generated always as identity primary key,
  group_id           bigint not null references question_group(id),
  number             int,
  prompt_md          text,
  options            jsonb,
  answer_kind        text not null check (answer_kind in ('CHOICE','MULTI_CHOICE','TEXT','ORDER','FREE')),
  answer             jsonb,
  answer_status      text not null default 'MISSING'
                     check (answer_status in ('CONFIRMED','STUDENT','DERIVED','AI_SUGGESTED','MISSING')),
  answer_reviewed_at timestamptz,
  explanation_md     text,
  explanation_status text not null default 'NONE' check (explanation_status in ('NONE','AI_SUGGESTED','CONFIRMED')),
  evidence           jsonb,
  pos_hint           text,
  vocab_entry_id     bigint references vocab_entry(id),
  past_answer        text,
  past_correction    text,
  past_feedback_md   text,
  ai_call_id         bigint references ai_call(id),
  ord                int not null default 0,
  source_file_id     bigint references source_file(id),
  source_ref         text,
  source_hash        text,
  edited_by_owner    boolean not null default false,
  hidden             boolean not null default false,
  unique (source_file_id, source_ref)
);
create index on question (group_id, ord);
create index on question (answer_status) where answer_status <> 'CONFIRMED';

-- ============ 4.7 Writing ============
create table idea_topic (
  id              bigint generated always as identity primary key,
  slug            text not null unique,
  title           text not null,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

create table idea_node (
  id               bigint generated always as identity primary key,
  topic_id         bigint not null references idea_topic(id),
  parent_id        bigint references idea_node(id),
  kind             text not null check (kind in ('BRANCH','ACTOR','IDEA')),
  label            text not null,
  chain_md         text,
  example_md       text,
  sample_paragraph text,
  ord              int not null default 0,
  source_file_id   bigint references source_file(id),
  source_ref       text,
  source_hash      text,
  edited_by_owner  boolean not null default false,
  hidden           boolean not null default false,
  unique (source_file_id, source_ref)
);

create table writing_prompt (
  id              bigint generated always as identity primary key,
  lesson_id       bigint references lesson(id),
  idea_topic_id   bigint references idea_topic(id),
  task            text not null check (task in ('T1','T2','PARAGRAPH')),
  question_type   text,
  prompt_md       text not null,
  chart_id        bigint references chart(id),
  min_words       int,
  time_minutes    int,
  outline_md      text,
  sample_md       text,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

create table writing_submission (
  id             bigint generated always as identity primary key,
  prompt_id      bigint not null references writing_prompt(id),
  revision_of_id bigint references writing_submission(id),
  body           text not null,
  word_count     int not null,
  time_spent_sec int,
  status         text not null default 'DRAFT' check (status in ('DRAFT','SUBMITTED','GRADED','GRADE_FAILED')),
  ai_call_id     bigint references ai_call(id),
  band_overall   numeric(2,1),
  band_ta        numeric(2,1),
  band_cc        numeric(2,1),
  band_lr        numeric(2,1),
  band_gra       numeric(2,1),
  feedback       jsonb,
  created_at     timestamptz not null default now(),
  submitted_at   timestamptz
);
create index on writing_submission (prompt_id, created_at desc);

-- ============ 4.8 Speaking ============
create table video (
  id              bigint generated always as identity primary key,
  title           text not null,
  media_id        bigint not null references media_file(id),
  duration_sec    int not null,
  topic           text,
  notes_md        text,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

create table speaking_set (
  id              bigint generated always as identity primary key,
  title           text not null,
  period_from     date,
  period_to       date,
  archived        boolean not null default false,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);

create table speaking_topic (
  id              bigint generated always as identity primary key,
  set_id          bigint not null references speaking_set(id) on delete restrict,
  kind            text not null check (kind in ('P1_FRAME','P1_TOPIC','P2')),
  no              int not null,
  title           text not null,
  intro           text,
  cue_points      jsonb,
  video_id        bigint references video(id),
  source_note     text,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref),
  unique (set_id, kind, no)
);

create table speaking_question (
  id              bigint generated always as identity primary key,
  topic_id        bigint not null references speaking_topic(id) on delete restrict,
  part            text not null check (part in ('P1','P2','P3')),
  branch          text check (branch in ('WORK','STUDY')),
  prompt          text not null,
  prompt_norm     text not null,
  origin          text not null default 'SOURCE' check (origin in ('SOURCE','EXTRA')),
  parent_id       bigint references speaking_question(id),
  prep_sec        int not null default 0,
  speak_sec       int not null,
  ord             int not null default 0,
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  unique (source_file_id, source_ref)
);
create index on speaking_question (topic_id, ord);
create index on speaking_question (prompt_norm);

create table profile_fact (
  id         bigint generated always as identity primary key,
  key        text not null unique,
  category   text not null check (category in
             ('PLACE','HOME','FAMILY','WORK','STUDY','ROUTINE','HOBBY','EXPERIENCE','PREFERENCE','OTHER')),
  label      text not null,
  value      text not null,
  status     text not null default 'AI_GUESS' check (status in ('CONFIRMED','AI_GUESS')),
  ord        int not null default 0,
  updated_at timestamptz not null default now()
);

create table speaking_sample (
  id              bigint generated always as identity primary key,
  question_id     bigint not null references speaking_question(id) on delete restrict,
  main_md         text not null,
  why_md          text,
  word_count      int not null,
  phrases         jsonb not null default '[]',
  origin          text not null check (origin in ('IMPORTED','AI','OWNER')),
  status          text not null default 'AI_SUGGESTED'
                  check (status in ('CONFIRMED','AI_SUGGESTED','NEEDS_REVIEW')),
  is_current      boolean not null default true,
  ai_call_id      bigint references ai_call(id),
  source_file_id  bigint references source_file(id),
  source_ref      text,
  source_hash     text,
  edited_by_owner boolean not null default false,
  hidden          boolean not null default false,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  unique (source_file_id, source_ref)
);
create unique index on speaking_sample (question_id) where is_current;

create table speaking_sample_fact (
  sample_id bigint not null references speaking_sample(id) on delete cascade,
  fact_id   bigint not null references profile_fact(id) on delete restrict,
  quote     text not null,
  primary key (sample_id, fact_id, quote)
);

create table speaking_practice (
  id          bigint generated always as identity primary key,
  topic_id    bigint not null references speaking_topic(id) on delete restrict,
  mode        text not null check (mode in ('QA','READ')),
  started_at  timestamptz not null default now(),
  finished_at timestamptz
);
create index on speaking_practice (topic_id, started_at desc);

create table speaking_submission (
  id           bigint generated always as identity primary key,
  question_id  bigint not null references speaking_question(id) on delete restrict,
  practice_id  bigint references speaking_practice(id),
  recording_id bigint references media_file(id),
  notes        text,
  text_answer  text,
  transcript   text,
  duration_sec int,
  sample_seen  boolean not null default false,
  ai_call_id   bigint references ai_call(id),
  band_overall numeric(2,1),
  band_fc      numeric(2,1),
  band_lr      numeric(2,1),
  band_gra     numeric(2,1),
  band_p       numeric(2,1),
  feedback     jsonb,
  created_at   timestamptz not null default now()
);

-- ============ 4.9 Tiến độ học ============
create table attempt (
  id             bigint generated always as identity primary key,
  lesson_id      bigint not null references lesson(id) on delete restrict,
  kind           text not null check (kind in ('LEARN_CARDS','PRACTICE','TEST')),
  status         text not null default 'IN_PROGRESS' check (status in ('IN_PROGRESS','SUBMITTED','ABANDONED')),
  started_at     timestamptz not null default now(),
  finished_at    timestamptz,
  time_spent_sec int not null default 0,
  correct        int,
  counted_total  int,
  total          int,
  score_pct      numeric(5,2),
  stars          smallint check (stars between 0 and 3),
  resume_state   jsonb
);
create index on attempt (lesson_id, started_at desc);
create index on attempt (started_at desc);

create table attempt_answer (
  attempt_id  bigint not null references attempt(id) on delete cascade,
  question_id bigint not null references question(id) on delete restrict,
  given       jsonb,
  is_correct  boolean,
  counted     boolean not null,
  flagged     boolean not null default false,
  time_ms     int,
  ai_call_id  bigint references ai_call(id),
  feedback    jsonb,
  answered_at timestamptz not null default now(),
  primary key (attempt_id, question_id)
);

create table lesson_progress (
  lesson_id          bigint primary key references lesson(id) on delete restrict,
  status             text not null default 'NOT_STARTED' check (status in ('NOT_STARTED','IN_PROGRESS','DONE')),
  cards_seen         int not null default 0,
  best_stars         smallint not null default 0,
  best_score_pct     numeric(5,2),
  last_score_pct     numeric(5,2),
  attempts_count     int not null default 0,
  last_attempt_id    bigint references attempt(id),
  first_completed_at timestamptz,
  updated_at         timestamptz not null default now()
);

create table study_day (
  day            date primary key,
  active_seconds int not null default 0,
  lessons_done   int not null default 0,
  cards_reviewed int not null default 0
);

-- ============ 4.10 Ôn tập ============
create table review_deck (
  id         bigint generated always as identity primary key,
  name       text not null,
  kind       text not null check (kind in ('TRACK','LESSON','PASSAGE','MANUAL','IMPORT')),
  track_id   bigint references track(id),
  lesson_id  bigint references lesson(id),
  passage_id bigint references passage(id),
  archived   boolean not null default false,
  created_at timestamptz not null default now()
);
create unique index on review_deck (track_id) where kind = 'TRACK';

create table review_card (
  id         bigint generated always as identity primary key,
  deck_id    bigint not null references review_deck(id) on delete cascade,
  entry_id   bigint references vocab_entry(id),
  front      text,
  back       text,
  example    text,
  created_at timestamptz not null default now(),
  check (entry_id is not null or (front is not null and back is not null)),
  unique (deck_id, entry_id)
);

create table review_state (
  card_id          bigint primary key references review_card(id) on delete cascade,
  state            text not null default 'NEW' check (state in ('NEW','LEARNING','REVIEW','RELEARNING')),
  due_at           timestamptz not null default now(),
  stability        real,
  difficulty       real,
  reps             int not null default 0,
  lapses           int not null default 0,
  last_reviewed_at timestamptz
);
create index on review_state (due_at) where state <> 'NEW';

create table review_log (
  id            bigint generated always as identity primary key,
  card_id       bigint not null references review_card(id) on delete cascade,
  rating        smallint not null check (rating between 1 and 4),
  state_before  text not null,
  interval_days real,
  duration_ms   int,
  reviewed_at   timestamptz not null default now()
);
create index on review_log (reviewed_at);
