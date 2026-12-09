# Khảo sát site tham khảo: forumflashstudy.com

- Ngày khảo sát: 2026-12-09, có xem cả lúc chưa đăng nhập và đã đăng nhập.
- Phạm vi: route, bố cục, luồng tính năng, quy tắc tiến độ và phong cách giao diện.
- **Không** sao chép nội dung bài học, câu hỏi, hình minh hoạ, logo hay thương hiệu. WordPractice phải có nội dung và nhận diện riêng; tài liệu này chỉ để tham khảo cách tổ chức sản phẩm.
- Chưa quan sát được (vì cần làm bài trên tài khoản thật): màn kết quả sau bài tập, bài tập từ vựng, Nghe viết, Phát âm, thi vượt cấp, kết quả chấm Writing, kết quả tra từ.

## 1. Tổng quan sản phẩm

Web học tiếng Anh tiếng Việt cho người học IELTS, gồm 3 lộ trình học có khoá theo tiến độ, flashcard, bộ thẻ ôn cá nhân, thư viện học liệu và 3 công cụ AI (chấm Writing Task 1/2, tra cứu từ).

Kỹ thuật quan sát được: Next.js (App Router), Tailwind CSS v4 + daisyUI. Tiêu đề dùng font display đậm tracking âm, thân dùng font sans tròn.

## 2. Khung trang chung

- **Header cố định:** logo · Trang chủ · Lộ trình · Ôn tập · Học liệu · Công cụ · (đã đăng nhập: Lịch sử) · nút tài khoản.
- **Dropdown tài khoản:**
  - Khách: thông báo "Tiến độ chưa được lưu" + nút Đăng nhập / Đăng ký.
  - Đã đăng nhập: Trang cá nhân, Đăng xuất.
  - Luôn có phần Hiển thị: cỡ chữ (Nhỏ/Vừa/Lớn), giao diện (Sáng/Tối/Theo máy), ngôn ngữ (Tiếng Việt/English).
- **Nút nổi góc phải dưới:** "Sản phẩm" (panel giới thiệu sách, link sàn TMĐT) và "Hỗ trợ" (Góp ý/Báo lỗi qua email, Tư vấn qua Zalo).
- **Nút nổi góc trái dưới (trong màn học):** "Zen" (chế độ tập trung), "Sổ tay".
- **Footer:** banner kêu gọi "Bắt đầu hành trình", mạng xã hội, Điều khoản sử dụng (`/dieu-khoan`), Chính sách bảo vệ dữ liệu (`/chinh-sach-bao-mat`).
- **Onboarding:** hầu hết các trang có nút "Hướng dẫn" mở tour từng bước (Bước 1/N, Bỏ qua, Tiếp) chỉ vào từng vùng giao diện.
- Có màn loading toàn trang (logo + thanh tiến độ) khi chuyển route.

## 3. Sơ đồ route

| Route | Màn hình |
|---|---|
| `/` | Trang chủ |
| `/roadmap/ngu-phap/{level}` | Lộ trình ngữ pháp theo bậc (a1…c2) |
| `/roadmap/ngu-phap/{level}/{lessonSlug}` | Popup thông tin bài → Lý thuyết / Bài tập |
| `/roadmap/tu-vung/{topicSlug}` | Lộ trình từ vựng theo chủ đề (vd. `education`) |
| `/roadmap/tu-vung/oxford-{level}` | Lộ trình từ vựng theo CEFR (vd. `oxford-a1`) |
| `/roadmap/tu-vung/{topic}/{n}-hoc` | Học thẻ của bài n |
| `/review` | Bộ thẻ ôn tập cá nhân |
| `/hoc-lieu` | Thư viện học liệu |
| `/cong-cu` | Danh sách công cụ |
| `/cong-cu/cham-writing-task-2` | Chấm Writing Task 2 |
| `/cong-cu/cham-writing-task-1` | Chấm Writing Task 1 |
| `/cong-cu/tra-cuu-tu-vung` | Tra cứu từ vựng |
| `/history` | Lịch sử làm bài (cần đăng nhập) |
| `/profile` | Trang cá nhân (cần đăng nhập) |

## 4. Trang chủ `/`

1. **Hero:** slogan 2 dòng, 3 số liệu (số bài ngữ pháp, số bài từ vựng, phạm vi CEFR A1–C2), minh hoạ bên phải.
2. **Gamification "cây":** mỗi bài hoàn thành cộng XP; thanh tiến tới mốc kế tiếp ("Còn X XP để đạt …"), 6 mốc: Hạt giống → Nảy mầm → Phát triển thân → Phân cành → Ra lá → Kết trái; minh hoạ cây thay đổi theo mốc.
3. **Chuỗi ngày học:** số ngày liên tiếp + dải tuần T2…CN, hôm nay được đánh dấu. Học 1 bài hoặc ôn thẻ là tính 1 ngày.
4. **Chọn nội dung học:** 3 thẻ lớn có minh hoạ: Ngữ pháp theo bậc CEFR · Từ vựng theo chủ đề · Từ vựng theo bậc CEFR.
5. **Công cụ:** 3 thẻ: Chấm Writing Task 2 · Chấm Writing Task 1 · Tra cứu từ vựng.
6. Footer.

## 5. Lộ trình (khung chung cho cả 3 loại)

- Tiêu đề trang theo mục đang chọn + mô tả ngắn; tab chuyển **Ngữ pháp / Từ vựng chủ đề / Từ vựng CEFR**; nút Hướng dẫn.
- **Cột trái:** danh sách chặng/chủ đề/phần, mỗi mục có số thứ tự, tên, "x/y bài đã hoàn thành · %", trạng thái mở hoặc KHOÁ.
- **Cột phải:** tổng tiến độ của mục đang chọn, khối "thi vượt cấp", rồi danh sách bài.

### 5.1 Ngữ pháp

- 6 chặng A1→C2 (số bài mỗi chặng khác nhau, tổng 101 bài). Chặng sau khoá đến khi xong chặng trước.
- Mỗi chặng có "Kiểm tra kiến thức {level}" → "Làm bài vượt cấp" (làm đạt thì mở khoá, bỏ qua chặng).
- Bài xếp thành đường đi zig-zag có nối nét đứt: số thứ tự, nhãn nhóm chủ điểm (Từ loại, Mạo từ, Lượng từ, Giới từ, Thì, Dạng thức động từ, Cấu trúc câu, Động từ khuyết thiếu…), tên bài, 3 sao. Bài sau khoá: "Hoàn thành chặng trước để mở".
- **Popup thông tin bài:** trạng thái ("Chưa làm bài"), chọn mức độ, mô tả mức, 2 nút **Lý thuyết** và **Bài tập (N câu)**.
  - Dễ (★): bộ câu cơ bản, giữ gợi ý. 20 câu.
  - Vừa (★★): bộ câu riêng, nhiều câu điền từ hơn.
  - Khó (★★★): bộ câu riêng, từ vựng học thuật, ít gợi ý, phải đúng 100%; sai 1 câu quay về lý thuyết. 30 câu.
- **Trang lý thuyết** (bố cục các khối, theo thứ tự):
  1. Trọng tâm (đoạn giải thích) + thẻ "Cấu trúc chính" (công thức).
  2. Ví dụ mở đầu (câu nổi bật) + tab các chức năng.
  3. Chức năng và ví dụ: lưới thẻ, mỗi thẻ = chức năng + giải thích + câu mẫu; dải "Ghi nhớ".
  4. Cấu trúc câu: công thức chính; các dạng (khẳng định / phủ định / nghi vấn / rút gọn) mỗi dạng 1 câu mẫu; "Cách phân tích" dạng các bước đánh số.
  5. Ví dụ và giảng giải: từng câu ví dụ có phân tích.
  6. Đối chiếu và tự sửa: bảng đối chiếu + "Lỗi thường gặp".
  7. Nút "Tiếp tục →" sang bài tập.
- **Màn bài tập:** nút Thoát, "Câu i/N", đồng hồ đếm ngược mỗi câu (~45 giây) có thanh tiến độ, đề bài, 4 phương án A–D dạng lưới 2×2. Phím tắt 1–4 hoặc A–D. Dạng câu thấy được: chọn bản dịch đúng nhất, chọn phương án đúng, điền từ thích hợp.

### 5.2 Từ vựng theo chủ đề

- 25 chủ đề IELTS, mỗi chủ đề 10 bài (~200 thẻ). Ví dụ chủ đề: Education & Learning, Environment & Climate, Technology & Digital Life, Health & Well-being, Work & Employment…
- Tổng tiến độ chủ đề: "x/10 bài học", "x/100 ★" (mỗi bài tối đa 10★).
- "Toàn bộ thẻ": duyệt mọi thẻ của chủ đề (không ảnh hưởng tiến độ, nhớ vị trí đang xem, nhảy tới thẻ số n, tải bộ thẻ).
- "Thi vượt cấp chủ đề": 30 câu mức khó (25 câu bài tập + 5 câu nghe viết); đúng ≥ 25 thì mở khoá mọi bài, mọi mức của chủ đề.
- **Mỗi bài** (10–12 mục từ): trạng thái (Đang học / Chưa mở), sao x/10.
  - Để qua bài: **1. Học thẻ → 2. Bài tập** (bước 2 khoá tới khi xong bước 1).
  - Luyện thêm tuỳ chọn: **Nghe viết**, **Phát âm** (khoá tới khi qua bài).
  - Bài sau mở khi qua bài trước. Khách chỉ học được bài đầu.

### 5.3 Từ vựng theo CEFR

Cùng khung với 5.2, chia 6 phần A1→C2 (45/40/34/27/65/36 bài, ~12 mục từ mỗi bài), sắp theo thứ tự chữ cái.

## 6. Màn học thẻ (flashcard)

- **Thanh trên:** Thoát · tên chủ đề · chọn "Mặt trước: Anh / Việt".
- **Mặt từ:** nhãn loại mục (vd. Collocation · IELTS), từ/cụm từ cỡ lớn, IPA, nhãn từ loại, gợi ý "Lật thẻ".
- **Mặt nghĩa:** nghĩa tiếng Việt; "Gợi ý" cách dùng (vd. loại danh từ, cụm động từ đi kèm, từ bị che bằng `•••`); 2 câu ví dụ có từ bị che `•••` kèm bản dịch; nút "Xem đáp án"; "Xem lại mục từ".
- **Hàng nút:** Nghe (phát âm), + Ôn tập (đưa vào bộ ôn), Video (mở YouGlish để nghe người bản xứ), Phóng to.
- **Học trong bài:** nút **Cần ôn** / **Đã nhớ**; phải lật thẻ trước mới chấm được.
- **Duyệt "Toàn bộ thẻ":** Thẻ trước / Thẻ tiếp theo, ô nhập số thẻ để nhảy.
- **Phím tắt:** Space lật thẻ · A (hoặc Alt+A) phát âm · Enter kiểm tra rồi sang thẻ · 1 Cần ôn · 2 Đã nhớ · ← → chuyển thẻ.
- Màn hình đọc được cho trình đọc màn hình (có mô tả mặt đang hiển thị).

## 7. Ôn tập `/review`

- Danh sách bộ thẻ ôn; nút Ôn ngay, + Tạo bộ thẻ, Về lộ trình, Hướng dẫn. Trạng thái rỗng giải thích cách thêm thẻ.
- Thẻ vào bộ ôn bằng nút "+ Ôn tập" trên thẻ từ vựng hoặc trên câu ví dụ trong phần lý thuyết.
- **Popup "Tạo bộ thẻ của bạn":** tên bộ thẻ + 3 cách nhập:
  - Nhập tay: bảng 2 cột Từ / Nghĩa, thêm/xoá dòng.
  - Dán danh sách: chọn ký tự ngăn giữa từ và nghĩa (Tab / Dấu phẩy) và giữa các thẻ (Xuống dòng / Chấm phẩy), xem trước số thẻ.
  - Nhập từ file: tải file mẫu (CSV / TSV / XLSX; cột A từ tiếng Anh, cột B nghĩa tiếng Việt), kéo thả file ≤ 5 MB, xem trước.
  - Giới hạn 5.000 thẻ tự tạo mỗi tài khoản.

## 8. Học liệu `/hoc-lieu`

Tài liệu (PDF, Word, slide, Google Docs) kèm video, xếp theo nhóm và trình độ; ô tìm kiếm; lọc Nhóm / Trình độ / Định dạng; thẻ tài liệu có ảnh bìa, nhãn trình độ, nhóm, tiêu đề, mô tả, nhãn định dạng; mở xem ngay trên trang.

## 9. Công cụ AI `/cong-cu`

Danh sách 3 công cụ kèm hạn mức; mỗi công cụ có tour hướng dẫn, cần đăng nhập để dùng.

| Công cụ | Đầu vào | Đầu ra (theo mô tả) | Hạn mức |
|---|---|---|---|
| Chấm Writing Task 2 | Đề bài, bài viết (đếm từ, tối thiểu 250) | Band theo 4 tiêu chí TR / CC / LR / GRA (mỗi tiêu chí 25%), chỗ cần sửa, bảng từ vựng gợi ý, bài viết lại; có Lịch sử chấm | 15 bài/tháng |
| Chấm Writing Task 1 | Đề bài, ảnh biểu đồ (chọn/kéo thả/dán Ctrl+V, không lưu ảnh), bài viết (tối thiểu 150) | Band theo TA / CC / LR / GRA, đối chiếu số liệu với biểu đồ | 15 bài/tháng |
| Tra cứu từ vựng | 1 từ/cụm tối đa 4 chữ, gợi ý khi gõ sai chính tả | Nghĩa, cách dùng trong Writing Task 1/2 và Speaking, lỗi hay gặp, câu mẫu band cao, phát âm | 20 từ/ngày |

Mọi kết quả ghi chú rõ "Điểm do AI ước lượng, chỉ để tự luyện".

## 10. Lịch sử `/history` và hồ sơ `/profile`

- **Lịch sử:** thống kê (lượt đã làm, lượt đạt, điểm trung bình), tìm theo tên bài/mức độ, nút Xoá lịch sử. Mỗi lượt có điểm %, tên bài, thời gian, "x/N câu", trạng thái (vd. bị ngắt giữa chừng), mức độ, sao; mở ra xem từng câu: Đúng/Sai, dạng câu, đề, câu trả lời của người học.
- **Hồ sơ:** Cập nhật hồ sơ; Hành trình của bạn (kết quả trên toàn lộ trình); Dữ liệu của bạn (tải toàn bộ dữ liệu, gửi yêu cầu xoá); Xoá tài khoản (cảnh báo xoá vĩnh viễn hồ sơ, tiến độ, bộ thẻ, lịch sử).

## 11. Phong cách giao diện (chỉ để định hướng)

| Token | Giá trị quan sát |
|---|---|
| Nền trang | kem `#f7f4ed` / `#f7f5ef` |
| Màu tiêu đề / khối nhấn | xanh rêu đậm `#004646`, focus `#0a7d74` |
| Nhấn phụ | vàng `#ffcf55`, san hô nhạt `#ffebeb` |
| Chữ thân / phụ | `#0f172a` / `#667279`, viền `#d9e3e4` |
| Cỡ chữ thân | `clamp(14px, .9vw, 15px)`; nhãn 12–13px |
| Chiều cao control | 48px |
| Tiêu đề | ~44px, font display đậm, tracking âm |

Đặc điểm: thẻ bo góc lớn, nhiều khoảng trắng, khối nhấn nền xanh đậm chữ trắng, câu ví dụ trên nền vàng nhạt có vạch trái, minh hoạ phẳng nhiều màu.
