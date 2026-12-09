# WordPractice — Thiết kế cơ sở dữ liệu (v0.3)

> Ngày: 2026-12-09. Dựa trên `docs/PRODUCT_SPEC.md` v0.2, `docs/reference/drive-ielts2026-inventory.md` và mockup trong `design/`.
> CSDL: **PostgreSQL** (theo cấu hình `.env`, DB `vocab_learning`). Migration bằng **Flyway** trong backend Spring Boot: `V1__schema.sql` dựng toàn bộ 40 bảng (cộng `flyway_schema_history`); `V2__collections.sql` thêm `track.collection` (bộ Của tôi / Bộ Forum, ràng buộc trùng tên thành `unique (skill, collection, slug)`) và `vocab_entry.usage_note`; `V3__speaking_profile.sql` nạp sẵn 19 `profile_fact` (4 đã xác nhận, 15 AI đoán từ biên bản luyện), thêm nguyên tắc trả lời từng Part vào `app_settings.speaking_rules.text` và cột `speaking_submission.status` (`SAVED`, `GRADED`, `GRADE_FAILED`: câu trả lời luôn được lưu trước, chấm hỏng thì chấm lại sau).

## 1. Nguyên tắc

1. **Một người dùng.** Bảng tiến độ, ôn tập, bài nộp **không có cột `user_id`**. Bảng `app_user` chỉ để đăng nhập. Nếu sau này cần nhiều người dùng thì thêm `user_id` vào nhóm bảng ở §6 và §7.
2. **Nội dung tách khỏi tiến độ.** Nội dung (bài, câu hỏi, từ) có thể được nhập lại từ Drive bất cứ lúc nào. Tiến độ (lượt làm, thẻ ôn) không bao giờ bị nhập lại ghi đè.
3. **Mọi nội dung nhập từ kho đều biết nguồn gốc** (xem cột nguồn ở §2), để nhập lại thì cập nhật đúng dòng cũ, không tạo trùng.
4. **Không xoá cứng nội dung đã có người làm.** Khoá ngoại từ bảng tiến độ dùng `ON DELETE RESTRICT`. Nội dung không còn trong nguồn thì chuyển sang `hidden = true`.
5. **Đáp án có trạng thái** (`answer_status`): chỉ câu đã xác nhận mới tính điểm (§3).
6. Giá trị liệt kê dùng `text` + `CHECK` thay cho kiểu `enum` của PostgreSQL, để thêm giá trị mới không phải viết migration phức tạp.
7. Cấu trúc linh hoạt (phương án, đáp án chấp nhận, kết quả AI) dùng `jsonb`. Dữ liệu cần lọc, sắp xếp hoặc thống kê thì dùng cột thường.
8. File lớn (ảnh biểu đồ, audio, video, ghi âm) nằm trên đĩa. DB chỉ lưu đường dẫn trong `media_file`.

## 2. Quy ước chung

- Khoá chính: `id bigint generated always as identity`, trừ khi ghi khác.
- Thời gian: `timestamptz`, mặc định `now()`. Ngày học tính theo múi giờ `Asia/Ho_Chi_Minh`.
- Thứ tự hiển thị: cột `ord int`.
- Chuỗi chuẩn hoá để tìm và gộp trùng (`*_norm`): chữ thường, bỏ dấu câu và khoảng trắng thừa.
- **Cột nguồn** gắn trên mọi bảng nội dung, ký hiệu `[NGUỒN]` trong các khối SQL bên dưới:

```sql
source_file_id  bigint references source_file(id),   -- null = chủ dự án tự tạo
source_ref      text,          -- vị trí trong file, vd 'body/tbl[2]/tr[14]', 'passage:smart-machines/q:4'
source_hash     text,          -- băm nội dung lúc nhập; khác hash = nguồn đã thay đổi
edited_by_owner boolean not null default false,  -- đã sửa tay; nhập lại không ghi đè
hidden          boolean not null default false,  -- nguồn không còn khối này
unique (source_file_id, source_ref)
```

Các khối SQL trong §4 được sắp theo mảng để dễ đọc, không theo thứ tự chạy. Khi viết migration, tạo theo thứ tự: `source_file`, `import_run`, `media_file`, `ai_call`, `track`, `lesson_group`, `lesson`, `vocab_entry`, `passage`, `audio_track`, `chart`, rồi đến các bảng còn lại.

## 3. Sơ đồ quan hệ

### 3.1 Lộ trình, bài học, câu hỏi

```mermaid
erDiagram
    track ||--o{ track : "nhánh con"
    track ||--o{ lesson_group : ""
    track ||--o{ lesson : ""
    lesson_group ||--o{ lesson : ""
    lesson ||--o{ question_group : ""
    passage ||--o{ question_group : "bài đọc"
    audio_track ||--o{ question_group : "đoạn audio"
    chart ||--o{ question_group : "ảnh đề"
    question_group ||--o{ question : ""
    lesson ||--o{ lesson_vocab : ""
    passage ||--o{ passage_vocab : ""
    vocab_entry ||--o{ lesson_vocab : ""
    vocab_entry ||--o{ passage_vocab : ""
    media_file ||--o| chart : ""
    media_file ||--o| audio_track : ""
    media_file ||--o| video : ""
```

### 3.2 Writing và Speaking

```mermaid
erDiagram
    lesson ||--o{ writing_prompt : ""
    chart ||--o{ writing_prompt : ""
    idea_topic ||--o{ idea_node : ""
    idea_node ||--o{ idea_node : "nhánh con"
    idea_topic ||--o{ writing_prompt : "đề gợi ý"
    writing_prompt ||--o{ writing_submission : ""
    writing_submission ||--o{ writing_submission : "bản sửa"
    speaking_set ||--o{ speaking_topic : ""
    video ||--o{ speaking_topic : ""
    speaking_topic ||--o{ speaking_question : ""
    speaking_question ||--o{ speaking_question : "câu mở rộng"
    speaking_question ||--o{ speaking_sample : ""
    speaking_sample ||--o{ speaking_sample_fact : ""
    profile_fact ||--o{ speaking_sample_fact : ""
    speaking_topic ||--o{ speaking_practice : ""
    speaking_practice ||--o{ speaking_submission : ""
    speaking_question ||--o{ speaking_submission : ""
    ai_call ||--o| writing_submission : ""
    ai_call ||--o| speaking_submission : ""
```

### 3.3 Tiến độ, ôn tập, nhập liệu

```mermaid
erDiagram
    lesson ||--o{ attempt : ""
    attempt ||--o{ attempt_answer : ""
    question ||--o{ attempt_answer : ""
    lesson ||--|| lesson_progress : ""
    review_deck ||--o{ review_card : ""
    vocab_entry ||--o{ review_card : ""
    review_card ||--|| review_state : ""
    review_card ||--o{ review_log : ""
    import_run ||--o{ import_issue : ""
    source_file ||--o{ import_issue : ""
```

## 4. Bảng

### 4.1 Tài khoản và cài đặt

```sql
create table app_user (
  id            bigint generated always as identity primary key,
  email         text not null unique,
  password_hash text not null,                 -- bcrypt/argon2
  display_name  text not null,
  created_at    timestamptz not null default now()
);

create table app_settings (                    -- luôn đúng 1 dòng
  id                 smallint primary key default 1 check (id = 1),
  font_size          text not null default 'MD'     check (font_size in ('SM','MD','LG')),
  theme              text not null default 'SYSTEM' check (theme in ('LIGHT','DARK','SYSTEM')),
  lock_lessons       boolean not null default false, -- khoá bài theo thứ tự
  count_unconfirmed  boolean not null default false, -- tính điểm cả câu chưa xác nhận
  card_rating_levels smallint not null default 4 check (card_rating_levels in (2,4)),
  new_cards_per_day  int not null default 20,
  ai_daily_limit     int,                            -- null = không giới hạn
  speaking_rules     jsonb not null default '{}',    -- nguyên tắc viết câu mẫu theo Part (§4.8)
  updated_at         timestamptz not null default now()
);
```

### 4.2 Nguồn, nhập liệu, file

```sql
create table source_file (
  id            bigint generated always as identity primary key,
  path          text not null unique,     -- tương đối với materials/Ielts2026, vd 'Reading/READING - T_F_NG (1).docx'
  sha256        text not null,
  size_bytes    bigint not null,
  status        text not null default 'ACTIVE' check (status in ('ACTIVE','MISSING')),
  last_run_id   bigint,                   -- lần nhập gần nhất thấy file này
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
  conflicts     int not null default 0,   -- nguồn đổi nhưng dòng đã sửa tay
  errors        int not null default 0
);

create table import_issue (
  id             bigint generated always as identity primary key,
  run_id         bigint not null references import_run(id) on delete cascade,
  source_file_id bigint references source_file(id),
  source_ref     text,
  severity       text not null check (severity in ('ERROR','WARNING','CONFLICT')),
  entity         text,                     -- tên bảng bị ảnh hưởng
  entity_id      bigint,
  message        text not null,
  resolved_at    timestamptz
);
create index on import_issue (run_id);

create table media_file (
  id             bigint generated always as identity primary key,
  kind           text not null check (kind in ('IMAGE','AUDIO','VIDEO','RECORDING')),
  path           text not null unique,     -- tương đối với DATA_DIR (mặc định data/, không commit): 'recordings/2026/12/<uuid>.webm', 'writing/<uuid>.png'
  mime           text not null,
  size_bytes     bigint not null,
  sha256         text not null,
  width          int, height int,          -- ảnh
  duration_sec   numeric(8,2),             -- audio/video
  source_file_id bigint references source_file(id),  -- ảnh tách ra từ .docx
  created_at     timestamptz not null default now()
);
```

### 4.3 Lộ trình và bài học (dùng chung cho 6 mảng)

```sql
create table track (                        -- vd: Environment · T/F/NG · Task 1 → Change over time
  id          bigint generated always as identity primary key,
  skill       text not null check (skill in ('VOCAB','GRAMMAR','READING','WRITING','LISTENING','SPEAKING')),
  collection  text not null default 'MINE' check (collection in ('MINE','FORUM')),  -- V2: bộ nội dung
  parent_id   bigint references track(id),
  slug        text not null,
  title       text not null,
  description text,
  ord         int not null default 0,
  [NGUỒN],
  unique (skill, slug)
);

create table lesson_group (                 -- vd: "Danh sách 2", "PART 3: Teaching methods"
  id       bigint generated always as identity primary key,
  track_id bigint not null references track(id),
  title    text not null,
  ord      int not null default 0
);

create table lesson (
  id          bigint generated always as identity primary key,
  track_id    bigint not null references track(id),
  group_id    bigint references lesson_group(id),
  slug        text not null,
  title       text not null,
  kind        text not null check (kind in (
                'VOCAB',            -- học thẻ + bài luyện
                'GRAMMAR',          -- lý thuyết + bài tập
                'READING',          -- bài đọc + nhóm câu hỏi
                'WRITING_SKILL',    -- lý thuyết + bài luyện câu/đoạn
                'WRITING_TASK',     -- viết bài Task 1/Task 2
                'LISTENING',        -- nghe chép hoặc đề Cambridge
                'SPEAKING')),       -- video chủ đề hoặc bộ câu hỏi Part 1/2/3
  theory_md   text,                 -- lý thuyết / phương pháp (markdown)
  est_minutes int,
  ord         int not null default 0,
  [NGUỒN],
  unique (track_id, slug)
);
```

### 4.4 Từ vựng

```sql
create table vocab_entry (
  id            bigint generated always as identity primary key,
  headword      text not null,              -- 'acid rain'
  headword_norm text not null,
  entry_type    text not null default 'WORD' check (entry_type in ('WORD','PHRASE','COLLOCATION','PHRASAL_VERB')),
  pos           text,                       -- mã chuẩn: n, v, adj, adv, prep, phr…
  pos_raw       text,                       -- nguyên văn trong tài liệu: 'n. phr.'
  ipa           text,
  meaning_vi    text not null,
  example_en    text,
  glosses       jsonb not null default '[]',  -- [{"term":"corrode","meaning":"xói mòn"}] tách từ ngoặc trong câu ví dụ
  note          text,                       -- vd '= contaminant'
  usage_note    text,                       -- V2: gợi ý cách dùng (cột Pattern của bộ Forum)
  audio_path    text,                       -- null = dùng giọng đọc trình duyệt
  [NGUỒN]
);
create index on vocab_entry (headword_norm);

create table lesson_vocab (                 -- từ của bài từ vựng / bài nghe / chủ đề Writing
  lesson_id bigint not null references lesson(id),
  entry_id  bigint not null references vocab_entry(id),
  ord       int not null default 0,
  primary key (lesson_id, entry_id)
);

create table passage_vocab (                -- từ của một bài đọc (dùng lại cho mọi bài học chứa bài đọc đó)
  passage_id bigint not null references passage(id),
  entry_id   bigint not null references vocab_entry(id),
  ord        int not null default 0,
  primary key (passage_id, entry_id)
);
```

Một từ có thể xuất hiện ở nhiều bộ với nghĩa hoặc ví dụ khác nhau, nên `vocab_entry` **không** đặt ràng buộc unique theo từ. Importer chỉ gộp khi trùng cả `headword_norm`, `pos` và `meaning_vi`.

### 4.5 Reading, Listening, ảnh đề

```sql
create table passage (
  id             bigint generated always as identity primary key,
  title          text not null,
  title_norm     text not null,
  subtitle       text,
  paragraphs     jsonb not null,   -- [{"label":"A","text":"…"}]; label null nếu đoạn không đánh chữ
  footnotes_md   text,
  word_count     int not null,
  content_hash   text not null unique,   -- gộp các bản chép lại cùng một bài
  origin         text not null check (origin in ('CAMBRIDGE','OLD_TEST','SELF_WRITTEN')),
  source_book    smallint,         -- 10 = Cambridge 10; chủ dự án gắn tay
  source_test    smallint,
  source_passage smallint,
  [NGUỒN]
);
create index on passage (title_norm);

create table passage_highlight (              -- highlight / ghi chú của người học, giữ qua các lượt làm
  id              bigint generated always as identity primary key,
  passage_id      bigint not null references passage(id),
  paragraph_index int not null,
  start_offset    int not null,
  end_offset      int not null,
  note            text,
  created_at      timestamptz not null default now()
);

create table audio_track (
  id           bigint generated always as identity primary key,
  title        text not null,              -- 'Cambridge 11 Test 2 Section 1', 'Audio 3'
  media_id     bigint references media_file(id),   -- null = chưa có audio
  transcript_md text
);

create table chart (                         -- ảnh đề Writing Task 1, sơ đồ Reading
  id         bigint generated always as identity primary key,
  media_id   bigint not null references media_file(id),
  chart_type text check (chart_type in ('LINE','BAR','PIE','TABLE','MIXED','MAP','PROCESS','NATURAL_PROCESS','DIAGRAM')),
  alt_text   text,                           -- mô tả để đọc màn hình và gửi kèm AI
  [NGUỒN]
);
```

### 4.6 Câu hỏi (mọi mảng có chấm điểm)

Một **nhóm câu** tương ứng một khối "Questions X–Y" (Reading), một đoạn transcript đục lỗ (Listening) hoặc một bài tập (Grammar, Writing, Vocab).

```sql
create table question_group (
  id               bigint generated always as identity primary key,
  lesson_id        bigint not null references lesson(id),
  passage_id       bigint references passage(id),
  audio_track_id   bigint references audio_track(id),
  audio_start_sec  numeric(8,2),
  audio_end_sec    numeric(8,2),
  chart_id         bigint references chart(id),
  qtype            text not null,        -- danh sách ở bảng dưới
  number_from      int,                  -- giữ số câu gốc (27–31)
  number_to        int,
  instruction_md   text,                 -- 'Do the following statements agree…'
  body_md          text,                 -- đoạn có chỗ trống {{27}}…{{31}}: summary, notes, transcript nghe chép
  shared_options   jsonb,                -- danh sách A–L dùng chung: [{"key":"A","text":"institution"}]
  word_limit       int,                  -- 'NO MORE THAN TWO WORDS'
  method_md        text,                 -- phương pháp B1/B2/B3 kèm trong tài liệu
  ord              int not null default 0,
  [NGUỒN]
);

create table question (
  id                 bigint generated always as identity primary key,
  group_id           bigint not null references question_group(id),
  number             int,                       -- số câu hiển thị
  prompt_md          text,                      -- null nếu câu chỉ là chỗ trống trong body_md
  options            jsonb,                     -- phương án riêng của câu: [{"key":"A","text":"…"}]
  answer_kind        text not null check (answer_kind in ('CHOICE','MULTI_CHOICE','TEXT','ORDER','FREE')),
  answer             jsonb,                     -- {"choice":"B"} · {"accept":["do for a living"]} · {"order":[3,1,2]} · {"reference":"…"}
  answer_status      text not null default 'MISSING'
                     check (answer_status in ('CONFIRMED','STUDENT','DERIVED','AI_SUGGESTED','MISSING')),
  answer_reviewed_at timestamptz,
  explanation_md     text,
  explanation_status text not null default 'NONE' check (explanation_status in ('NONE','AI_SUGGESTED','CONFIRMED')),
  evidence           jsonb,                     -- {"paragraph":2,"start":118,"end":176}
  pos_hint           text,                      -- 'N', 'V3', 'N/adj' (gợi ý từ loại trong vở)
  vocab_entry_id     bigint references vocab_entry(id),   -- câu sinh từ bảng từ
  past_answer        text,                      -- bài làm trong vở
  past_correction    text,                      -- phần sau '->' hoặc chữ đỏ giáo viên
  past_feedback_md   text,                      -- comment giáo viên
  ai_call_id         bigint references ai_call(id),       -- lần AI đề xuất đáp án/giải thích
  ord                int not null default 0,
  [NGUỒN]
);
create index on question (group_id, ord);
create index on question (answer_status) where answer_status <> 'CONFIRMED';
```

| `qtype` | Mảng | `answer_kind` |
|---|---|---|
| `TFNG`, `YNNG` | Reading | CHOICE |
| `MCQ`, `MCQ_MULTI` | Reading, Listening, Grammar, Vocab | CHOICE / MULTI_CHOICE |
| `GAP_FILL` (câu, summary, notes, bảng, sơ đồ, form) | Reading, Listening | TEXT |
| `SUMMARY_FROM_LIST` | Reading | CHOICE (dùng `shared_options`) |
| `MATCH_PARAGRAPH`, `MATCH_FEATURE`, `MATCH_HEADING` | Reading | CHOICE |
| `DICTATION` | Listening nghe chép | TEXT |
| `VERB_FORM`, `WORD_BOX`, `CHOOSE_ONE_OF_TWO`, `LABEL` | Grammar | TEXT / CHOICE |
| `REWRITE`, `COMBINE`, `TRANSLATE_VI_EN`, `ERROR_CORRECTION` | Grammar, Writing | FREE (AI hoặc tự so đáp án tham khảo) |
| `REORDER` | Grammar, Writing | ORDER |
| `WRITE_SENTENCE`, `WRITE_PARAGRAPH` | Writing | FREE |
| `VOCAB_MEANING`, `VOCAB_WORD`, `VOCAB_GAP`, `VOCAB_COLLOCATION` | Từ vựng (sinh tự động, `DERIVED`) | CHOICE |
| `VOCAB_SPELL` | Từ vựng (sinh tự động, `DERIVED`): đọc nghĩa, gõ từ | TEXT |

**Chấm câu `TEXT`:** so sau khi chuẩn hoá (chữ thường, bỏ khoảng trắng thừa), chấp nhận mọi giá trị trong `answer.accept`, rồi kiểm tra `word_limit`.

### 4.7 Writing

```sql
create table idea_topic (                    -- ngân hàng ý tưởng: Environment, Technology, Industry
  id    bigint generated always as identity primary key,
  slug  text not null unique,
  title text not null,
  [NGUỒN]
);

create table idea_node (                     -- cây: nhánh (Causes) → đối tượng (Individuals) → ý
  id                bigint generated always as identity primary key,
  topic_id          bigint not null references idea_topic(id),
  parent_id         bigint references idea_node(id),
  kind              text not null check (kind in ('BRANCH','ACTOR','IDEA')),
  label             text not null,
  chain_md          text,                    -- chuỗi lập luận dạng →
  example_md        text,                    -- ví dụ thực tế
  sample_paragraph  text,
  ord               int not null default 0,
  [NGUỒN]
);

create table writing_prompt (
  id            bigint generated always as identity primary key,
  lesson_id     bigint references lesson(id),
  idea_topic_id bigint references idea_topic(id),
  task          text not null check (task in ('T1','T2','PARAGRAPH')),
  question_type text,                        -- 'AGREE_DISAGREE','DISCUSS_BOTH','PROCESS','CHANGE_OVER_TIME'…
  prompt_md     text not null,
  chart_id      bigint references chart(id),
  min_words     int,                         -- 150 / 250
  time_minutes  int,                         -- 20 / 40
  outline_md    text,                        -- dàn ý gợi ý
  sample_md     text,                        -- bài mẫu
  [NGUỒN]
);

create table writing_submission (
  id             bigint generated always as identity primary key,
  prompt_id      bigint not null references writing_prompt(id),
  revision_of_id bigint references writing_submission(id),   -- "Sửa và nộp lại"
  body           text not null,
  word_count     int not null,
  time_spent_sec int,
  status         text not null default 'DRAFT' check (status in ('DRAFT','SUBMITTED','GRADED','GRADE_FAILED')),
  ai_call_id     bigint references ai_call(id),
  band_overall   numeric(2,1),
  band_ta        numeric(2,1),               -- Task Achievement / Task Response
  band_cc        numeric(2,1),
  band_lr        numeric(2,1),
  band_gra       numeric(2,1),
  feedback       jsonb,   -- {"errors":[{"start":..,"end":..,"fix":"are","kind":"GRAMMAR","note":"…"}],"upgrades":[…],"rewrite":"…"}
  created_at     timestamptz not null default now(),
  submitted_at   timestamptz
);
create index on writing_submission (prompt_id, created_at desc);
```

Bài luyện câu/đoạn ngắn của Writing (dịch, viết câu giải thích…) là `question` loại `FREE`. Kết quả nằm trong `attempt_answer`, không cần `writing_submission`.

### 4.8 Speaking

Luồng chính: chọn **bộ đề** (theo quý) → chọn **chủ đề** (Part 1) hoặc **đề** (Part 2 kèm Part 3) → xem câu hỏi, mở **câu mẫu** từng phần → luyện trả lời, AI chấm. Câu mẫu viết theo **hồ sơ cá nhân** (danh sách dữ kiện) và **nguyên tắc trả lời**.

```sql
create table video (
  id           bigint generated always as identity primary key,
  title        text not null,
  media_id     bigint not null references media_file(id),
  duration_sec int not null,
  topic        text,
  notes_md     text,                         -- ý chính, từ vựng chủ dự án ghi lại
  [NGUỒN]
);

create table speaking_set (                  -- một file đề dự đoán = một bộ đề
  id           bigint generated always as identity primary key,
  title        text not null,                -- 'Dự đoán quý 3/2026 (Ngọc Bách)'
  period_from  date,                         -- 2026-09-01
  period_to    date,                         -- 2026-12-31
  archived     boolean not null default false, -- bộ đề cũ: ẩn khỏi danh sách, vẫn giữ lịch sử
  ord          int not null default 0,
  [NGUỒN]
);

create table speaking_topic (                -- chủ đề Part 1 hoặc đề Part 2
  id           bigint generated always as identity primary key,
  set_id       bigint not null references speaking_set(id) on delete restrict,
  kind         text not null check (kind in ('P1_FRAME','P1_TOPIC','P2')),
  no           int not null,                 -- số thứ tự trong file đề
  title        text not null,                -- 'Computers / Tablets' | 'Describe a person you only met once …'
  intro        text,                         -- P1_FRAME: 'Let''s talk about where you live now'
  cue_points   jsonb,                        -- P2: ["Who he/she is", "When you met him/her", …]
  video_id     bigint references video(id),  -- video liên quan, nếu có
  source_note  text,                         -- lỗi trong file đề: 'thiếu Part 3', 'Part 3 trùng đề 38'
  ord          int not null default 0,
  [NGUỒN],
  unique (set_id, kind, no)
);

create table speaking_question (
  id           bigint generated always as identity primary key,
  topic_id     bigint not null references speaking_topic(id) on delete restrict,
  part         text not null check (part in ('P1','P2','P3')),
  branch       text check (branch in ('WORK','STUDY')),  -- chỉ khung Work / Study
  prompt       text not null,                -- P2: chính câu 'Describe …'
  prompt_norm  text not null,                -- để ghép câu mẫu nhập từ biên bản
  origin       text not null default 'SOURCE' check (origin in ('SOURCE','EXTRA')),
  parent_id    bigint references speaking_question(id), -- EXTRA: follow-up của câu gốc nào (null = của cả chủ đề)
  prep_sec     int not null default 0,       -- P2: 60
  speak_sec    int not null,                 -- P1: 30, P2: 120, P3: 60
  ord          int not null default 0,       -- câu EXTRA xếp ngay sau câu gốc
  [NGUỒN]
);
create index on speaking_question (topic_id, ord);
create index on speaking_question (prompt_norm);

create table profile_fact (                  -- hồ sơ cá nhân để viết câu mẫu
  id          bigint generated always as identity primary key,
  key         text not null unique,          -- 'home.type', 'home.floors', 'family.siblings', 'work.job'
  category    text not null check (category in
              ('PLACE','HOME','FAMILY','WORK','STUDY','ROUTINE','HOBBY','EXPERIENCE','PREFERENCE','OTHER')),
  label       text not null,                 -- 'Nhà mấy tầng'
  value       text not null,                 -- 'Nhà riêng 3 tầng'
  status      text not null default 'AI_GUESS' check (status in ('CONFIRMED','AI_GUESS')),
  ord         int not null default 0,
  updated_at  timestamptz not null default now()
);

create table speaking_sample (               -- câu trả lời mẫu
  id           bigint generated always as identity primary key,
  question_id  bigint not null references speaking_question(id) on delete restrict,
  main_md      text not null,                -- trả lời chính
  why_md       text,                         -- phần dành cho 'Why?'; null với câu Yes/No ngắn
  word_count   int not null,
  phrases      jsonb not null default '[]',  -- [{"text":"rush hour","meaning_vi":"giờ cao điểm","entry_id":null}]
  origin       text not null check (origin in ('IMPORTED','AI','OWNER')),
  status       text not null default 'AI_SUGGESTED'
               check (status in ('CONFIRMED','AI_SUGGESTED','NEEDS_REVIEW')),
  is_current   boolean not null default true, -- bản cũ giữ lại khi sửa hoặc sinh lại
  ai_call_id   bigint references ai_call(id),
  [NGUỒN],
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);
create unique index on speaking_sample (question_id) where is_current;

create table speaking_sample_fact (          -- câu mẫu dùng dữ kiện nào, ở đoạn chữ nào
  sample_id   bigint not null references speaking_sample(id) on delete cascade,
  fact_id     bigint not null references profile_fact(id) on delete restrict,
  quote       text not null,                 -- 'It has three floors': để gạch chân trên màn
  primary key (sample_id, fact_id, quote)
);

create table speaking_practice (             -- một lượt luyện một chủ đề
  id           bigint generated always as identity primary key,
  topic_id     bigint not null references speaking_topic(id) on delete restrict,
  mode         text not null check (mode in ('QA','READ')), -- hỏi đáp / chỉ đọc mẫu
  started_at   timestamptz not null default now(),
  finished_at  timestamptz
);
create index on speaking_practice (topic_id, started_at desc);

create table speaking_submission (
  id           bigint generated always as identity primary key,
  question_id  bigint not null references speaking_question(id) on delete restrict,
  practice_id  bigint references speaking_practice(id),
  recording_id bigint references media_file(id),   -- null nếu trả lời bằng chữ
  notes        text,                         -- ghi chú lúc chuẩn bị (Part 2)
  text_answer  text,
  transcript   text,
  duration_sec int,
  sample_seen  boolean not null default false, -- đã mở câu mẫu trước khi trả lời
  ai_call_id   bigint references ai_call(id),
  band_overall numeric(2,1),
  band_fc      numeric(2,1),
  band_lr      numeric(2,1),
  band_gra     numeric(2,1),
  band_p       numeric(2,1),                 -- phát âm: chỉ ước lượng
  feedback     jsonb,                        -- nhận xét, câu đã sửa, so với nguyên tắc trả lời
  created_at   timestamptz not null default now()
);
```

**Quy tắc**

- Câu mẫu dùng dữ kiện `AI_GUESS` hiển thị đoạn `quote` với gạch chân chấm đỏ. Khi một `profile_fact` đổi `value`, mọi câu mẫu hiện hành dùng dữ kiện đó chuyển sang `NEEDS_REVIEW`.
- AI viết câu mẫu mới: gửi các dữ kiện liên quan trong hồ sơ, `app_settings.speaking_rules` và câu hỏi. Chi tiết mới AI tự nghĩ ra được thêm vào `profile_fact` với `AI_GUESS` và gắn qua `speaking_sample_fact`.
- Sửa tay câu mẫu: dòng cũ `is_current = false`, thêm dòng mới `origin = 'OWNER'`, `status = 'CONFIRMED'`. Sinh lại bằng AI cũng tạo dòng mới và không bao giờ thay bản `OWNER` hiện hành nếu chủ dự án không chọn.
- Số "đã có mẫu" của chủ đề = số `speaking_question` có `speaking_sample` hiện hành.

`app_settings.speaking_rules` mặc định (nguyên tắc chủ dự án chọn trong buổi luyện 8–9/12 cho Part 1; Part 2 và 3 là đề xuất):

```json
{
  "P1": {
    "sentences": [2, 3], "words": [20, 30],
    "split_why": true,
    "reason_style": "facts: habits, times, costs, concrete examples; avoid personal feelings",
    "yes_no_sentences": [1, 2]
  },
  "P2": { "words": [250, 300], "cover_all_cue_points": true },
  "P3": { "sentences": [4, 6], "include_example_or_comparison": true }
}
```

### 4.9 Tiến độ học

```sql
create table attempt (                       -- một lượt học thẻ / làm bài / làm đề
  id              bigint generated always as identity primary key,
  lesson_id       bigint not null references lesson(id) on delete restrict,
  kind            text not null check (kind in ('LEARN_CARDS','PRACTICE','TEST')),
  status          text not null default 'IN_PROGRESS' check (status in ('IN_PROGRESS','SUBMITTED','ABANDONED')),
  started_at      timestamptz not null default now(),
  finished_at     timestamptz,
  time_spent_sec  int not null default 0,
  correct         int,
  counted_total   int,                       -- số câu được tính điểm (đáp án đã xác nhận)
  total           int,
  score_pct       numeric(5,2),
  stars           smallint check (stars between 0 and 3),
  resume_state    jsonb                      -- vị trí đang làm, thời gian còn lại, câu đánh dấu
);
create index on attempt (lesson_id, started_at desc);
create index on attempt (started_at desc);

create table attempt_answer (
  attempt_id  bigint not null references attempt(id) on delete cascade,
  question_id bigint not null references question(id) on delete restrict,
  given       jsonb,                         -- {"choice":"B"} · {"text":"do for living"}
  is_correct  boolean,                       -- null = chưa chấm (FREE chờ AI) hoặc chưa có đáp án
  counted     boolean not null,              -- câu có được tính vào điểm không
  flagged     boolean not null default false,
  time_ms     int,
  ai_call_id  bigint references ai_call(id), -- chấm câu FREE
  feedback    jsonb,
  answered_at timestamptz not null default now(),
  primary key (attempt_id, question_id)
);

create table lesson_progress (               -- bản tổng hợp để vẽ lộ trình nhanh
  lesson_id          bigint primary key references lesson(id) on delete restrict,
  status             text not null default 'NOT_STARTED' check (status in ('NOT_STARTED','IN_PROGRESS','DONE')),
  cards_seen         int not null default 0,  -- bài từ vựng: số thẻ đã học
  best_stars         smallint not null default 0,
  best_score_pct     numeric(5,2),
  last_score_pct     numeric(5,2),
  attempts_count     int not null default 0,
  last_attempt_id    bigint references attempt(id),
  first_completed_at timestamptz,
  updated_at         timestamptz not null default now()
);

create table study_day (                     -- chuỗi ngày học
  day             date primary key,           -- theo giờ Việt Nam
  active_seconds  int not null default 0,
  lessons_done    int not null default 0,
  cards_reviewed  int not null default 0
);
```

### 4.10 Ôn tập (flashcard + lịch ôn)

```sql
create table review_deck (
  id         bigint generated always as identity primary key,
  name       text not null,
  kind       text not null check (kind in ('TRACK','LESSON','PASSAGE','MANUAL','IMPORT')),
  track_id   bigint references track(id),     -- bộ tự động theo chủ đề
  lesson_id  bigint references lesson(id),    -- bộ của bài nghe
  passage_id bigint references passage(id),   -- bộ của bài đọc
  archived   boolean not null default false,
  created_at timestamptz not null default now()
);

create table review_card (
  id         bigint generated always as identity primary key,
  deck_id    bigint not null references review_deck(id) on delete cascade,
  entry_id   bigint references vocab_entry(id),  -- có entry: hiển thị theo vocab_entry, luôn mới nhất
  front      text,                               -- thẻ tự tạo / nhập file
  back       text,
  example    text,
  created_at timestamptz not null default now(),
  check (entry_id is not null or (front is not null and back is not null)),
  unique (deck_id, entry_id)
);

create unique index on review_deck (track_id) where kind = 'TRACK';  -- mỗi chủ đề một bộ tự động

create table review_state (                    -- trạng thái lịch ôn hiện tại (FSRS)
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

create table review_log (                      -- mỗi lần bấm Chưa nhớ / Khó / Nhớ / Dễ
  id             bigint generated always as identity primary key,
  card_id        bigint not null references review_card(id) on delete cascade,
  rating         smallint not null check (rating between 1 and 4),  -- chế độ 2 mức chỉ dùng 1 và 3
  state_before   text not null,
  interval_days  real,
  duration_ms    int,
  reviewed_at    timestamptz not null default now()
);
create index on review_log (reviewed_at);
```

Một từ có thể nằm trong nhiều bộ (bộ chủ đề và bộ tự tạo). Mỗi thẻ có lịch ôn riêng. Bộ tự động (`TRACK`, `PASSAGE`, `LESSON`) được tạo khi người học bấm "+ Ôn tập" lần đầu, không tạo trước.

### 4.11 AI

```sql
create table ai_call (
  id            bigint generated always as identity primary key,
  tool          text not null check (tool in ('WRITING_GRADE','SPEAKING_GRADE','FREE_ANSWER_GRADE',
                                              'ANSWER_SUGGEST','EXPLAIN','WORD_LOOKUP','TRANSCRIBE','QUESTION_GENERATE')),
  model         text not null,
  request       jsonb not null,
  response      jsonb,                        -- JSON đã kiểm tra theo schema của từng tool
  status        text not null check (status in ('OK','INVALID_OUTPUT','ERROR')),
  error         text,
  input_tokens  int,
  output_tokens int,
  latency_ms    int,
  created_at    timestamptz not null default now()
);
create index on ai_call (created_at);
```

Trần lượt AI/ngày: đếm `ai_call` trong ngày (giờ Việt Nam) so với `app_settings.ai_daily_limit`.

## 5. Nhập lại kho học liệu

1. Quét `materials/Ielts2026`. File có `sha256` không đổi thì bỏ qua.
2. Với mỗi khối nội dung, tìm dòng theo `(source_file_id, source_ref)`:
   - **Không có** → thêm mới.
   - **Có, `source_hash` giống** → giữ nguyên.
   - **Có, hash khác, `edited_by_owner = false`** → cập nhật.
   - **Có, hash khác, `edited_by_owner = true`** → giữ bản đã sửa tay, ghi `import_issue` loại `CONFLICT`.
3. Dòng thuộc file đã quét mà không còn khối tương ứng → `hidden = true`. File biến mất → `source_file.status = 'MISSING'` và ẩn toàn bộ dòng của file.
4. Câu đã có `answer_status = 'CONFIRMED'` thì không bị hạ trạng thái khi nhập lại. Nếu nguồn đổi đáp án thì ghi `CONFLICT`.
5. Mọi bước chạy trong một transaction cho mỗi file. Kết quả ghi vào `import_run` (màn "Lần nhập gần nhất").

**Speaking** có hai nguồn:

- File đề (PDF): lọc 3 dòng quảng cáo đầu trang; tách khối theo `I. COMPULSORY FRAMES`, `II. SPECIFIC TOPICS`, `PART 2 & PART 3`, dòng `N. …` và dòng `Part 3`. Câu Part 3 có đánh số (`1. Which vehicles …`) không được tách thành đề mới. Lỗi của đề ghi vào `speaking_topic.source_note` và `import_issue`. Ví dụ `source_ref`: `p1-topic:computers-tablets/q:in-what-conditions-would-you-use-a-computer`.
- Biên bản luyện (PDF): đọc bảng Câu hỏi | Câu trả lời theo toạ độ chữ (cột trả lời lấy theo vị trí tiêu đề "Câu trả lời" của từng bảng), ghép với câu `SOURCE` của bộ đề mới nhất theo `prompt_norm` (khớp nguyên văn, không thì trùng ≥ 80% từ). Tách phần từ `Why…?` vào `why_md`. Câu có `(mở rộng)` hoặc không ghép được → `speaking_question` với `origin = 'EXTRA'`, `parent_id` là câu gốc liền trước; câu dưới tiêu đề "Câu mở rộng của chủ đề X" gắn thẳng vào chủ đề. Câu mẫu nhập vào có `origin = 'IMPORTED'`, `status = 'CONFIRMED'` (đây là câu bạn đã nói), và được nối với `profile_fact` qua `speaking_sample_fact` khi chứa cụm từ tương ứng. Câu mẫu do AI viết hoặc bạn đã sửa thì nhập lại không ghi đè. File biên bản được đọc lại mỗi khi file bộ đề đổi.

**Writing**: `Writing/Task 2/Topic/*.docx` (ngân hàng ý tưởng). Mỗi file là một `idea_topic`; mỗi đề trong mục "Đề bài gợi ý / tham khảo" thành `writing_prompt` (`task = 'T2'`, `question_type` đoán từ câu hỏi, các dòng dàn ý và bài chữa ngay sau đề vào `outline_md`), `source_ref = 'prompt:<slug đề>'`. Đề Task 1 và đề Task 2 bạn tự thêm có `source_file_id = null`; ảnh đề Task 1 lưu vào `DATA_DIR/writing/` và nối qua `chart`. File phương pháp (không có mục đề) chỉ được ghi nhận trong `source_file`.

**AI**: chấm Writing (`WRITING_GRADE`, gửi kèm ảnh biểu đồ và chữ của `Writing/ielts-writing-band-descriptors.pdf`), chấm Speaking (`SPEAKING_GRADE`) và viết câu mẫu (`ANSWER_SUGGEST`) đều gọi Gemini với `responseSchema`; mỗi lần gọi ghi một dòng `ai_call` (không lưu khoá API, không lưu dữ liệu ảnh). Band tổng Writing làm tròn theo IELTS (trung bình 4 tiêu chí, .25 lên .5, .75 lên số nguyên); band Speaking là trung bình FC, LR, GRA làm tròn đến 0,5.

`source_ref` phải ổn định khi chủ dự án chỉ sửa chữ trong file. Vì vậy ưu tiên khoá theo nội dung (tiêu đề bài, số câu gốc, từ vựng) hơn là theo số thứ tự khối. Ví dụ: `passage:smart-machines-in-the-classroom/q:4`, `vocab:environment/acid-rain`.

## 6. Màn hình → bảng

| Màn (design/) | Đọc | Ghi |
|---|---|---|
| 01 Trang chủ | `review_state` (đến hạn), `attempt` (đang dở), `study_day`, `attempt_answer`+`question_group` (độ chính xác theo dạng), `lesson_progress` | — |
| 02 Lộ trình | `track`, `lesson_group`, `lesson`, `lesson_progress`, `lesson_vocab` | — |
| 03 Học thẻ | `lesson_vocab`, `vocab_entry` | `attempt` (LEARN_CARDS), `lesson_progress.cards_seen`, `review_card` |
| 04 Bài luyện | `question` (DERIVED) | `attempt`, `attempt_answer`, `lesson_progress`, `study_day` |
| 05 Làm bài Reading | `passage`, `question_group`, `question`, `passage_highlight` | `attempt.resume_state`, `attempt_answer`, `passage_highlight` |
| 06 Kết quả Reading | `question` (answer, evidence, past_*), `passage_vocab` | `review_card` |
| 07 Viết Writing | `writing_prompt`, `chart`, `idea_node` | `writing_submission` (DRAFT, lưu tự động) |
| 08 Kết quả Writing | `writing_submission`, `ai_call` | `writing_submission` (bản sửa) |
| 09 Listening | `audio_track`, `question_group.body_md`, `question`, `lesson_vocab` | `attempt`, `attempt_answer` |
| 10 Speaking — chủ đề | `speaking_set`, `speaking_topic`, đếm `speaking_question` / `speaking_sample` / `speaking_sample_fact`, `speaking_practice` mới nhất | `speaking_set.archived` |
| 10b Speaking — câu mẫu | `speaking_topic`, `speaking_question`, `speaking_sample` (hiện hành), `speaking_sample_fact`, `profile_fact`, `video` | `speaking_practice`, `speaking_submission`, `media_file` (ghi âm), `speaking_sample` (sửa / sinh lại), `profile_fact` (xác nhận), `review_card` |
| 11 Ôn tập | `review_deck`, `review_card`, `review_state` | `review_state`, `review_log`, `review_deck` |
| 12 Duyệt đáp án | `question` lọc theo `answer_status`, `source_file`, `import_run`, `import_issue` | `question.answer`, `answer_status`, `edited_by_owner` |

## 7. Dung lượng ước tính

| Bảng | Số dòng ban đầu |
|---|---|
| `vocab_entry` | ~3.500 |
| `passage` | ~95 |
| `question_group` / `question` | ~400 / ~2.500 (Reading ~820, Listening ~300, Grammar/Writing ~600, từ vựng sinh tự động ~800) |
| `speaking_topic` / `speaking_question` | 112 / ~550 mỗi bộ đề (+ câu mở rộng) |
| `speaking_sample` | ~80 nhập từ biên bản, còn lại AI viết dần (~550 mỗi bộ đề) |
| `profile_fact` | ~30–50 |
| `media_file` | ~180 ảnh + 3 video + audio tải lên sau |

Dữ liệu rất nhỏ, nên không cần phân vùng hay cache. Chỉ cần các chỉ mục đã ghi ở trên.

## 8. Còn để mở

1. **Mức đánh giá thẻ:** schema hỗ trợ cả 2 và 4 mức (`app_settings.card_rating_levels`). Thuật toán mặc định là FSRS.
2. ~~Công cụ migration~~: đã chốt Flyway (V1). Thay đổi schema sau này thêm file `V2__…sql`, không sửa V1.
3. **Nơi lưu file:** thư mục cục bộ (vd `storage/`, không commit) hay dịch vụ lưu trữ nếu đưa lên server.
4. **Thời hạn giữ ghi âm Speaking:** giữ mãi hay tự xoá sau N ngày (thêm cột `delete_after` nếu cần).
5. **Nguyên tắc câu mẫu Part 2 và Part 3** trong `app_settings.speaking_rules` mới là đề xuất, cần chốt.
