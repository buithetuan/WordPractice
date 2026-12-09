-- Hồ sơ cá nhân dùng để viết câu mẫu Speaking (biên bản luyện 8–9/12/2026).
-- CONFIRMED: bạn đã nói trong buổi luyện. AI_GUESS: Claude tự thêm vào câu mẫu, chờ bạn xác nhận trên web.
insert into profile_fact (key, category, label, value, status, ord) values
  ('hometown',           'PLACE',      'Nơi ở',                         'Sinh ra, lớn lên và hiện sống ở Hà Nội', 'CONFIRMED', 1),
  ('home',               'HOME',       'Nhà ở',                         'Sống cùng gia đình trong nhà riêng', 'CONFIRMED', 2),
  ('job',                'WORK',       'Công việc',                     'Developer, xây dựng và bảo trì ứng dụng cho khách hàng, có dự án dùng AI', 'CONFIRMED', 3),
  ('education',          'STUDY',      'Học vấn',                       'Đã tốt nghiệp ngành Trí tuệ nhân tạo (AI) tại FPT University; nói về việc học dùng thì quá khứ', 'CONFIRMED', 4),
  ('home_floors',        'HOME',       'Nhà mấy tầng',                  'Nhà 3 tầng', 'AI_GUESS', 10),
  ('sibling',            'FAMILY',     'Anh chị em',                    'Có một em trai', 'AI_GUESS', 11),
  ('study_hours',        'STUDY',      'Giờ học mỗi tuần (thời sinh viên)', 'Khoảng 30 giờ mỗi tuần', 'AI_GUESS', 12),
  ('transport',          'ROUTINE',    'Phương tiện đi lại',            'Đi xe máy', 'AI_GUESS', 13),
  ('sleep',              'ROUTINE',    'Giấc ngủ',                      'Ngày thường ngủ khoảng 6–7 tiếng', 'AI_GUESS', 14),
  ('dinner_time',        'ROUTINE',    'Giờ ăn tối',                    'Khoảng 7 giờ tối, thường ăn cùng gia đình', 'AI_GUESS', 15),
  ('food_dislike',       'PREFERENCE', 'Món không thích',               'Mướp đắng', 'AI_GUESS', 16),
  ('collection',         'HOBBY',      'Đồ sưu tầm',                    'Hồi nhỏ sưu tầm xe đồ chơi, vẫn giữ vài chiếc', 'AI_GUESS', 17),
  ('first_computer',     'EXPERIENCE', 'Lần đầu dùng máy tính',         'Khoảng 10 tuổi', 'AI_GUESS', 18),
  ('lost_keys',          'EXPERIENCE', 'Lần làm mất chìa khoá',         'Để quên chìa khoá ở quán cà phê sau khi gặp bạn', 'AI_GUESS', 19),
  ('shoe_brand',         'PREFERENCE', 'Hãng giày',                     'Nike, chủ yếu giày sneaker', 'AI_GUESS', 20),
  ('car_brand',          'PREFERENCE', 'Hãng xe thích',                 'Toyota, thích dòng SUV cỡ nhỏ', 'AI_GUESS', 21),
  ('travel_frequency',   'HOBBY',      'Đi du lịch',                    'Vài lần mỗi năm, chủ yếu trong nước', 'AI_GUESS', 22),
  ('longest_trip',       'EXPERIENCE', 'Chuyến đi dài nhất',            'Khoảng một tuần ở miền Trung, cùng gia đình', 'AI_GUESS', 23),
  ('dream_destinations', 'PREFERENCE', 'Nơi muốn đến',                  'Nhật Bản (Tokyo, Kyoto) và Hà Giang', 'AI_GUESS', 24)
on conflict (key) do nothing;

-- Nguyên tắc Part 1 hiện ở màn Hồ sơ dưới dạng chữ để sửa được; bản JSON cũ vẫn giữ.
update app_settings set speaking_rules = speaking_rules || '{
  "text": {
    "P1": "1. Mỗi câu trả lời 2–3 câu, khoảng 20–30 từ.\n2. Trả lời chính ngắn; lý do để dành cho \"Why?\".\n3. Lý do dựa trên dữ kiện (thói quen, giờ giấc, chi phí, ví dụ cụ thể), tránh cảm nhận cá nhân.\n4. Câu Yes/No hoặc \"Do you know…?\": 1–2 câu.",
    "P2": "Khoảng 250–300 từ, nói đủ các ý trong \"You should say\", kể theo trình tự, có chi tiết cụ thể.",
    "P3": "4–6 câu: nêu quan điểm, giải thích, có ví dụ hoặc so sánh."
  }
}'::jsonb where id = 1;

-- Bài nộp Speaking: điểm do AI ước lượng có thể trống khi chưa chấm hoặc chấm lỗi.
alter table speaking_submission add column status text not null default 'GRADED'
  check (status in ('SAVED','GRADED','GRADE_FAILED'));
