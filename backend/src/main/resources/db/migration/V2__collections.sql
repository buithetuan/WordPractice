-- Bộ nội dung: MINE = học liệu Ielts2026 của chủ dự án, FORUM = bộ thẻ ForumFlash tải về.
alter table track add column collection text not null default 'MINE'
  check (collection in ('MINE','FORUM'));

alter table track drop constraint track_skill_slug_key;
alter table track add constraint track_skill_collection_slug_key unique (skill, collection, slug);

-- Gợi ý cách dùng của mục từ (cột Pattern của bộ Forum).
alter table vocab_entry add column usage_note text;
