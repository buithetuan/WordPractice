# WordPractice — Đặc tả sản phẩm (bản nháp v0.2)

> Ngày: 2026-12-09.
> Tham khảo: `docs/reference/forumflash-analysis.md` (site mẫu), `docs/reference/drive-ielts2026-inventory.md` (phân tích kho học liệu).
> Trạng thái: **nháp, chờ chốt**. Các mục ở §11 "Câu hỏi cần chốt" phải trả lời trước khi viết code.

## 1. Mục tiêu

Web luyện IELTS cá nhân, dựng từ kho học liệu riêng `Ielts2026`, gồm 6 mảng: **Từ vựng · Ngữ pháp · Reading · Writing · Listening · Speaking**. Học theo lộ trình, làm bài có chấm điểm, ôn từ bằng flashcard với lịch ôn lặp lại ngắt quãng, có AI hỗ trợ chấm Writing/Speaking.

Nguyên tắc:
- **Web cá nhân, chỉ một người dùng là chủ dự án.** Không đăng ký công khai, không có học viên khác.
- **Nội dung lấy từ kho `Ielts2026` của chủ dự án** và được dùng nguyên văn (tài liệu thuộc chủ dự án, web không công khai).
- Bố cục và trải nghiệm tham khảo ForumFlash (lộ trình, học thẻ, bài tập có phím tắt, lịch sử); giao diện, tên gọi, minh hoạ là của WordPractice.
- Kho học liệu là **vở học đã làm** (có bài làm của học viên và chữa của giáo viên, ít đáp án chuẩn), nên mọi nội dung nhập vào đều phải qua bước **duyệt** (§4).
- Kho sẽ được **tải lại và ghi đè** khi chủ dự án cập nhật Drive, nên nhập dữ liệu phải chạy lại được mà không tạo trùng và không mất tiến độ.

## 2. Người dùng

Một **tài khoản chủ sở hữu** (tạo bằng seed/biến môi trường), vừa học vừa quản lý nội dung. Không có màn đăng ký, không có chế độ khách. Cần đăng nhập nếu web chạy trên internet (xem §11).

## 3. Bản đồ nội dung (từ kho Ielts2026)

| Mảng | Lộ trình trong app | Nguồn | Khối lượng |
|---|---|---|---|
| **Từ vựng** | Theo chủ đề: Environment · Technology · Urbanisation, Cities & Transport · Education, Learning & School Life (+ từ vựng Task 2 Topic). Thêm "từ vựng theo bài" gắn với từng bài Reading/Listening | `Vocab/`, `Writing/Vocab/`, `Writing/Task 2/Topic/`, bảng từ trong Reading/Listening | ~500 mục theo chủ đề + ~3.000 dòng theo bài |
| **Ngữ pháp** | 12 bài theo thứ tự của chủ dự án: Trật tự từ → MĐQH (2, 2.1–2.3) → MĐ trạng ngữ (3.1–3.3) → Bị động, Điều kiện, Đảo ngữ (4.x) → So sánh (5.2) | `Gramma/` | 12 bài |
| **Reading** | Theo dạng câu hỏi: T/F/NG · Điền từ · MCQ · Nối thông tin (Type 1, Type 2) · Đề tổng hợp (Cam 15 Test 1–4) | `Reading/` | ~95 bài đọc, ~820 câu |
| **Writing** | Nền tảng câu · Task 1 (Change over time 7 bài, No change 2, Process 7) · Task 2 (kỹ năng đoạn 6 bài, dạng đề 2 bài, ngân hàng ý tưởng 3 chủ đề) | `Writing/` | ~35 bài, 177 ảnh biểu đồ |
| **Listening** | Nghe chép (Audio 1–10) · Điền từ Section 1 & 4 (Cam 11, 12, 14) · MCQ Section 2–3 (Cam 10–12) | `Listening/` | 10 transcript + ~12 test-section; **chưa có audio** |
| **Speaking** | Bộ đề dự đoán theo quý (Quý 3/2026): Part 1 theo chủ đề · Part 2 kèm Part 3 theo đề. Chọn chủ đề → câu hỏi + câu trả lời mẫu theo hồ sơ cá nhân. Thêm 3 video chủ đề | `Speaking/` | 2 khung + 44 chủ đề Part 1, 66 đề Part 2–3 (~550 câu); ~80 câu mẫu Part 1 đã có; 3 video |

Không làm lộ trình "Ngữ pháp/Từ vựng theo CEFR A1–C2" như ForumFlash vì kho không có nội dung đó.

## 4. Nhập dữ liệu và duyệt nội dung

### 4.1 Bộ nhập (importer)
- Đọc **trực tiếp .docx** (không qua .txt): đoạn văn, bảng, khối `w:sdt` của Google Docs, highlight, màu chữ, comment, tracked changes, ảnh.
- Mỗi bản ghi lưu `source_ref` = đường dẫn file + vị trí khối, và `source_hash`. Chạy lại importer: bản ghi cùng `source_ref` được **cập nhật**, bản ghi mới được thêm, bản ghi không còn trong nguồn được **đánh dấu ẩn** (không xoá, để giữ lịch sử làm bài).
- Chuẩn hoá: từ loại (`n.`, `noun`, `n. phr.`… → bộ mã thống nhất), tiêu đề bài đọc (gộp bài Cambridge chép lại ở nhiều file), loại bỏ dòng rác (số trang, quảng cáo dính vào).
- Chạy bằng lệnh/nút "Nhập lại kho học liệu" trong trang Quản lý nội dung, có báo cáo: thêm / cập nhật / ẩn / lỗi.

### 4.2 Trạng thái đáp án
Mỗi câu hỏi có `answer_status`:

| Trạng thái | Nguồn |
|---|---|
| `CONFIRMED` | Key riêng; highlight xanh (MCQ Reading); đáp án đã sửa (`X -> Y`, chữ hoa sau sửa); chủ dự án duyệt |
| `STUDENT` | Chỉ có bài làm của học viên, chưa kiểm chứng |
| `DERIVED` | Suy ra từ dữ liệu khác (vd. bài luyện từ vựng sinh từ bảng từ) |
| `AI_SUGGESTED` | AI đề xuất, chờ duyệt |
| `MISSING` | Chưa có đáp án |

- Câu `MISSING`/`AI_SUGGESTED`/`STUDENT` vẫn làm được nhưng hiển thị nhãn "đáp án chưa xác nhận" và không tính vào sao/điểm (hoặc tính tuỳ cài đặt — §11).
- Bài làm cũ trong vở (đáp án học viên, nhận xét giáo viên) được giữ lại thành **"Bài làm trước đây"**, xem được sau khi nộp bài.

### 4.3 Màn Quản lý nội dung
- Danh sách theo mảng / bài, bộ lọc theo `answer_status`.
- **Hàng đợi duyệt:** xem câu hỏi + ngữ cảnh gốc (đoạn trong file) + đáp án đề xuất → Xác nhận / Sửa / Bỏ qua. Phím tắt để duyệt nhanh.
- Sửa tay lý thuyết (markdown), bài đọc, câu hỏi, bảng từ; gắn mã sách/test cho bài Cambridge; tải lên audio Listening, ảnh đề Task 1.
- Sửa tay được đánh dấu `edited_by_owner` để lần nhập lại **không ghi đè** chỗ đã sửa (chỉ báo xung đột).

## 5. Phân kỳ đề xuất

| Giai đoạn | Phạm vi | Lý do thứ tự |
|---|---|---|
| **M1 — Nền tảng + Từ vựng** | Khung trang, đăng nhập, importer bảng từ, lộ trình từ vựng theo chủ đề, học thẻ, bài luyện từ vựng (sinh từ bảng từ), chuỗi ngày học | Bảng từ nhập tự động ~95%, ra sản phẩm dùng được nhanh nhất |
| **M2 — Ôn tập** | Bộ thẻ ôn, "+ Ôn tập" từ mọi nơi, lịch ôn SRS, phiên ôn | Dùng ngay dữ liệu M1 |
| **M3 — Reading** | Importer Reading, màn làm bài 2 cột, chấm tự động, từ vựng theo bài, hàng đợi duyệt đáp án | Nội dung lớn nhất, tách tự động ~85–90% |
| **M4 — Ngữ pháp** | Importer lý thuyết (bán tự động), trang lý thuyết, bài tập, duyệt đáp án | Cần duyệt tay nhiều |
| **M5 — Writing** | Lộ trình Writing, bài tập tự chấm, viết câu/đoạn/bài có AI chấm, ngân hàng ý tưởng Task 2 | Cần AI + ảnh biểu đồ |
| **M6 — Listening** | Tải audio, nghe chép, điền từ, MCQ, transcript | Phụ thuộc audio chủ dự án cung cấp |
| **M7 — Speaking** | Nhập bộ đề + câu mẫu đã có, hồ sơ cá nhân, AI viết câu mẫu còn thiếu, trang chủ đề có câu mẫu, luyện trả lời + chấm AI, video chủ đề | Bộ đề nhập tự động; câu mẫu còn thiếu cần AI viết và duyệt |
| **M8 — Hoàn thiện** | Lịch sử chi tiết, sao lưu, Sáng/Tối, cỡ chữ, tra cứu từ AI | |

## 6. Màn hình và hành vi

### 6.1 Khung chung
- Header: Logo · Trang chủ · Lộ trình · Ôn tập · Lịch sử · Quản lý nội dung · nút tài khoản.
- Dropdown tài khoản: cỡ chữ (3 mức), giao diện (Sáng/Tối/Theo máy), Đăng xuất.
- Mọi màn gọi API có 3 trạng thái: đang tải, lỗi (có nút thử lại), rỗng.
- Phím tắt trong mọi màn học/làm bài; giao diện đọc được bằng trình đọc màn hình.

### 6.2 Trang chủ
1. Hôm nay: thẻ đến hạn ôn, bài đang học dở ("Học tiếp"), gợi ý bài kế tiếp mỗi mảng.
2. Chuỗi ngày học: số ngày liên tiếp + dải tuần T2–CN.
3. 6 thẻ mảng (Từ vựng, Ngữ pháp, Reading, Writing, Listening, Speaking) kèm % tiến độ.
4. Thống kê nhanh: số từ đã học, độ chính xác Reading theo dạng câu, band Writing gần nhất.

### 6.3 Lộ trình (khung chung)
- Tab 6 mảng. Cột trái: nhóm (chủ đề / dạng câu / nhánh Task) với "x/y bài · %". Cột phải: danh sách bài theo thứ tự, trạng thái, sao/điểm tốt nhất.
- Khoá bài theo thứ tự là **tuỳ chọn** (mặc định tắt vì chỉ một người dùng; có công tắc trong cài đặt).

### 6.4 Từ vựng
- Mỗi chủ đề chia bài ~10–12 mục theo nhóm con trong tài liệu (PART, danh sách 1/2/3, Collocations).
- Bài: **Học thẻ → Bài luyện**. "Toàn bộ thẻ" để duyệt cả chủ đề.
- **Màn học thẻ:** mặt từ (từ/cụm, IPA, từ loại); mặt nghĩa (nghĩa tiếng Việt, câu ví dụ che từ `•••`, ghi chú như `= contaminant`, collocation). Nút Nghe, + Ôn tập, Phóng to; chọn mặt trước Anh/Việt; phím Space lật, A phát âm, số để đánh giá, ← →.
- **Bài luyện từ vựng** (sinh tự động từ bảng từ, đáp án `DERIVED`): nối từ–nghĩa, chọn nghĩa đúng, chọn từ theo nghĩa, chọn collocation, điền từ vào câu ví dụ (che từ), chọn 1 trong 2. Kèm các bài luyện gốc trong `VOCABULARY 3/4 PRACTICE` (đáp án duyệt).

### 6.5 Ngữ pháp
- Trang lý thuyết: render markdown từ tài liệu (mục, công thức, bảng, ví dụ, "Lỗi thường gặp" có đánh dấu ✗/✓ rõ ràng, bài mẫu).
- Bài tập theo dạng trong tài liệu: chia động từ, điền từ trong hộp, nối câu bằng từ nối, viết lại câu, gắn nhãn, trắc nghiệm, chọn 1 trong 2, sửa lỗi, sắp xếp từ, dịch Việt → Anh, viết đoạn.
- Câu có đáp án đóng (chọn, điền, gắn nhãn) chấm tự động; câu mở (viết lại, dịch, viết đoạn) chấm bằng AI hoặc tự so với đáp án tham khảo.

### 6.6 Reading
- Danh sách bài theo dạng câu hỏi, mỗi dạng có **bài phương pháp** (các bước B1/B2/B3 trích từ tài liệu).
- **Màn làm bài:** 2 cột (bài đọc trái, câu hỏi phải; mobile chuyển tab), đồng hồ (mặc định 20 phút/bài, tắt được), highlight trong bài, ghi chú, chuyển câu nhanh, nộp bài.
- Dạng câu hỗ trợ: TRUE/FALSE/NOT GIVEN, YES/NO/NOT GIVEN, điền từ (câu/summary/notes/bảng/sơ đồ, có giới hạn số từ), summary chọn từ A–L, MCQ một/nhiều đáp án, nối với người/công ty, nối thông tin với đoạn.
- **Sau khi nộp:** điểm, đáp án đúng, vị trí bằng chứng trong bài (từ highlight vàng nếu có; nếu không thì để trống hoặc AI gợi ý, đánh dấu chưa xác nhận), bài làm trước đây, từ vựng của bài (+ Ôn tập). Ước lượng band khi làm đủ 40 câu.
- Thống kê độ chính xác theo dạng câu hỏi.

### 6.7 Writing
- **Nền tảng câu:** bài lý thuyết + bài tập (chọn câu đúng logic, viết lại câu, hoàn thành câu, dịch Việt → Anh, phân tích 5 bước, nối câu, thêm MĐQH). Câu dịch có bản tham khảo đã chữa trong tài liệu.
- **Task 1:** theo nhánh Change over time / No change / Process. Mỗi bài: lý thuyết + công thức → bài mẫu → luyện theo từng phần (paraphrase đề, intro, overview, body, dàn ý) trên **ảnh biểu đồ** của đề → viết cả bài.
- **Task 2:** bài kỹ năng (main idea, explanation, example, real-world example, cấu trúc đoạn, kết luận) với bài tập sắp xếp chuỗi ý, chọn câu nối, viết câu; bài dạng đề với dàn ý mẫu 100% / 50%.
- **Ngân hàng ý tưởng Task 2:** duyệt theo Topic → nhánh (Causes/Effects/Solutions, Pros/Cons) → đối tượng; mỗi ý có chuỗi lập luận, ví dụ thực tế, đoạn mẫu; đề gợi ý kèm dàn ý; từ vựng chủ đề.
- **Chấm AI** (câu, đoạn, bài): dựa trên `ielts-writing-band-descriptors.pdf`; trả về band ước lượng theo 4 tiêu chí, lỗi theo câu (vị trí + sửa), từ vựng nâng cấp, bản viết lại. Lưu mọi bản nộp để so sánh.

### 6.8 Listening
- **Nghe chép (Audio 1–10):** phát audio, transcript có chỗ trống (có gợi ý từ loại), gõ đáp án, chấm, nghe lại từng đoạn, xem transcript đầy đủ sau khi làm. Từ vựng của bài (+ Ôn tập).
- **Đề Cambridge (điền từ Section 1/4, MCQ Section 2/3):** phát audio theo test-section, làm bài, chấm (đáp án cần duyệt).
- Audio do chủ dự án tải lên (mp3) cho từng bài, có mốc bắt đầu/kết thúc nếu một file chứa nhiều section. Bài chưa có audio vẫn hiển thị, đánh dấu "chưa có audio".

### 6.9 Speaking

**Bộ đề theo quý.** Mỗi file đề dự đoán là một bộ đề (hiện có "Quý 3/2026 — tháng 9 đến 12"). Bộ đề quý sau được thêm thành bộ mới; bộ cũ cùng câu mẫu và lịch sử luyện vẫn giữ, có thể ẩn khỏi danh sách.

**Màn danh sách chủ đề** (`design/screens/10-speaking-chu-de.html`)
- Chọn bộ đề; 3 nhóm: Khung bắt buộc Part 1 · Chủ đề Part 1 · Đề Part 2–3.
- Mỗi chủ đề/đề hiện: số câu, số câu đã có mẫu, số câu mẫu còn chi tiết chưa xác nhận, lần luyện gần nhất.
- Lọc: chưa có mẫu · có chi tiết cần xác nhận · chưa luyện. Tìm theo tên chủ đề.

**Màn chủ đề** (`design/screens/10b-speaking-cau-mau.html`)
- Danh sách câu hỏi của chủ đề theo thứ tự trong đề, kèm câu "mở rộng" (follow-up không có trong đề) xếp ngay sau câu gốc, có nhãn riêng.
- Part 2: thẻ đề (Describe … + You should say), đồng hồ 1 phút chuẩn bị / 2 phút nói, bài mẫu ~250–300 từ; bên dưới là các câu Part 3 của đề.
- **Câu mẫu ẩn sẵn.** Mỗi câu có 2 lớp mở riêng: *Trả lời chính* và *Why?* (phần để dành khi giám khảo hỏi tiếp). Có nút "Hiện tất cả mẫu" khi chỉ muốn đọc.
- Trong câu mẫu: cụm từ hay tô vàng (bấm để xem nghĩa, "+ Ôn tập"); chi tiết cá nhân chưa xác nhận gạch chân chấm đỏ, bấm để xác nhận hoặc sửa ngay.
- Câu chưa có mẫu: nút "Viết mẫu bằng AI" (từng câu hoặc cả chủ đề).
- Sửa tay câu mẫu được; bản đã sửa không bị ghi đè khi nhập lại hay sinh lại.

**Luyện trả lời**
- Chế độ hỏi đáp: hiện từng câu, bạn nói (ghi âm) hoặc gõ, sau đó mới mở mẫu để so. Part 2 dùng màn luyện nói có đồng hồ chuẩn bị và ghi âm (`design/screens/10c-speaking-luyen-noi.html`).
- Chấm AI theo 4 tiêu chí (Fluency and Coherence, Lexical Resource, Grammar, Pronunciation — phát âm chỉ ước lượng): nhận xét ngắn, câu của bạn đã sửa lỗi, đối chiếu với độ dài và nguyên tắc trả lời.
- Ghi âm chuyển thành chữ trước khi chấm. Giai đoạn đầu có thể chỉ gõ chữ (§11).

**Hồ sơ cá nhân và nguyên tắc trả lời** (trong Cài đặt → Speaking)
- Hồ sơ là danh sách dữ kiện ngắn (nơi ở, nhà, gia đình, công việc, học vấn, thói quen, sở thích…), mỗi dữ kiện có trạng thái *Đã xác nhận* / *AI đoán*. Khởi tạo từ biên bản luyện 8–9/12: Hà Nội, sống cùng gia đình trong nhà riêng, developer, đã tốt nghiệp ngành AI ở FPT University (Study dùng thì quá khứ).
- Câu mẫu ghi lại những dữ kiện nó dùng. Khi bạn xác nhận hoặc sửa một dữ kiện, mọi câu mẫu dùng dữ kiện đó được đánh dấu để xem lại.
- Nguyên tắc Part 1 (mặc định, sửa được):
  1. Mỗi câu trả lời 2–3 câu, khoảng 20–30 từ.
  2. Trả lời chính ngắn; lý do để dành cho "Why?".
  3. Lý do dựa trên dữ kiện (thói quen, giờ giấc, chi phí, ví dụ cụ thể), tránh cảm nhận cá nhân.
  4. Câu Yes/No hoặc "Do you know…?": 1–2 câu.
- Nguyên tắc Part 2 và Part 3 chưa chốt (§11); đề xuất: Part 2 khoảng 250–300 từ theo đủ các ý "You should say", Part 3 4–6 câu, có ví dụ hoặc so sánh.

**Nguồn câu mẫu**
- ~80 câu mẫu Part 1 đã có trong biên bản luyện 8–9/12 được nhập trực tiếp, ghép với câu hỏi trong bộ đề theo nội dung câu hỏi.
- Câu còn thiếu (chủ đề 10, 11, từ 19 trở đi, toàn bộ Part 2–3) do AI viết theo hồ sơ + nguyên tắc, mang trạng thái *AI đề xuất* đến khi bạn duyệt.

**Video chủ đề:** 3 video trên Drive (Relationships/Psychology), xem kèm ghi chú và từ vựng; dùng làm nguồn ý tưởng cho Part 2–3.

### 6.10 Ôn tập
- Bộ thẻ: tự động theo chủ đề/bài + bộ tự tạo (nhập tay, dán danh sách, nhập CSV/XLSX).
- "+ Ôn tập" có ở thẻ từ, bảng từ của bài đọc/bài nghe, câu ví dụ ngữ pháp.
- "Ôn ngay" lấy thẻ đến hạn theo lịch ôn.

### 6.11 Lịch sử, Sao lưu
- Lịch sử mọi lượt làm bài (mảng, bài, điểm, thời gian, từng câu đúng/sai), lọc và tìm kiếm.
- Xuất toàn bộ dữ liệu (nội dung + tiến độ) ra file; đổi mật khẩu.

## 7. Quy tắc nghiệp vụ

| Quy tắc | Đề xuất |
|---|---|
| Chấm điểm | Chỉ câu `CONFIRMED`/`DERIVED` tính điểm; câu khác hiển thị kết quả "tham khảo" |
| So khớp đáp án điền từ | Không phân biệt hoa/thường, bỏ khoảng trắng thừa, chấp nhận các phương án thay thế đã khai báo, kiểm tra giới hạn số từ |
| Sao bài | Theo % đúng: ≥ 60% 1★, ≥ 80% 2★, 100% 3★ (áp dụng chung mọi mảng có chấm tự động) |
| Chuỗi ngày học | Ngày có ≥ 1 lượt hoàn thành bài hoặc 1 phiên ôn; múi giờ Asia/Ho_Chi_Minh |
| Lịch ôn | Thuật toán lặp lại ngắt quãng ở backend (SM-2 hoặc FSRS), không dùng AI |
| Khoá bài | Tuỳ chọn, mặc định tắt |
| Nhập lại kho | Cập nhật theo `source_ref`; không ghi đè chỗ chủ dự án đã sửa tay; không xoá bản ghi có lịch sử làm bài |

## 8. Mô hình dữ liệu (phác thảo)

> Bản chi tiết (bảng, cột, ràng buộc, quy tắc nhập lại) đã chuyển sang `docs/DATABASE.md`. Phác thảo dưới đây chỉ giữ để tham khảo; nếu khác nhau thì theo `DATABASE.md`.

```
users(id, email, password_hash, display_name, created_at)            -- 1 bản ghi
user_settings(user_id, font_size, theme, lock_lessons, count_unconfirmed)

-- Nguồn và nhập liệu
source_files(id, path, hash, imported_at)
import_runs(id, started_at, finished_at, added, updated, hidden, errors_json)
-- mọi bảng nội dung dưới đây có thêm: source_ref, source_hash, edited_by_owner, hidden

-- Từ vựng
vocab_topics(id, slug, title, order)
vocab_lessons(id, topic_id NULL, owner_type NULL, owner_id NULL, title, order)   -- owner: bài đọc/bài nghe
vocab_entries(id, headword, pos, ipa, meaning_vi, example_en, note, collocations_json, audio_url)
vocab_lesson_entries(lesson_id, entry_id, order)

-- Bài học & câu hỏi dùng chung
lessons(id, skill[GRAMMAR|READING|WRITING|LISTENING|SPEAKING], track, slug, title, order, theory_md)
question_groups(id, lesson_id, passage_id NULL, audio_id NULL, chart_id NULL, instruction, type, order)
questions(id, group_id, number, prompt, options_json, answer_json, alternatives_json,
          answer_status, explanation, evidence_span, past_answer, past_feedback, order)

-- Reading
reading_passages(id, title, body_md, source_book, source_test, source_passage)

-- Writing
charts(id, image_url, prompt, chart_type[CHANGE|NO_CHANGE|PROCESS|NATURAL|HOW_IT_WORKS])
writing_prompts(id, task[SENTENCE|PARAGRAPH|T1|T2], prompt, chart_id NULL, lesson_id, sample_md)
writing_submissions(id, prompt_id, text, word_count, ai_result_json, band_overall, created_at)
idea_topics(id, title) ; ideas(id, topic_id, parent_id, label, chain_md, example_md, sample_paragraph_md)

-- Listening
audio_tracks(id, title, file_url, start_sec, end_sec, transcript_md)

-- Speaking
videos(id, title, file_url, duration_sec, notes_md)
speaking_sets(id, title, period_from, period_to)            -- bộ đề theo quý
speaking_topics(id, set_id, kind[P1_FRAME|P1_TOPIC|P2], no, title, cue_card_json)
speaking_questions(id, topic_id, part[P1|P2|P3], prompt, origin[SOURCE|EXTRA], parent_id NULL)
speaking_samples(id, question_id, main_md, why_md, phrases_json, facts_used, status)
profile_facts(id, key, value, status[CONFIRMED|AI_GUESS])
speaking_submissions(id, question_id, audio_url, transcript, ai_result_json, created_at)

-- Tiến độ & ôn tập
attempts(id, lesson_id, started_at, finished_at, score, stars, status)
attempt_answers(attempt_id, question_id, given_answer, is_correct, counted, time_ms)
study_days(date)
review_decks(id, name, source) ; review_cards(id, deck_id, entry_id NULL, front, back)
review_schedule(card_id, due_at, interval_days, ease, reps, lapses)

-- AI
ai_results(id, tool, input_json, output_json, model, created_at)
```

## 9. Yêu cầu phi chức năng

- Responsive; dùng bàn phím được toàn bộ màn học; nhãn cho trình đọc màn hình.
- Bí mật (DB, API key AI) chỉ trong biến môi trường; frontend không gọi trực tiếp nhà cung cấp AI.
- Mật khẩu băm; mọi API trừ đăng nhập đều cần xác thực.
- File lớn (video 47–93 MB, audio, 177 ảnh biểu đồ) lưu trên đĩa/thư mục tĩnh, DB chỉ lưu đường dẫn.
- Kết quả AI có cấu trúc cố định (JSON), kiểm tra trước khi hiển thị; có trần số lượt AI/ngày cấu hình qua biến môi trường.
- Thư mục `materials/` không commit.

## 10. Ngoài phạm vi

Nhiều người dùng / đăng ký công khai, thanh toán, ứng dụng di động, cộng đồng/bình luận, lộ trình CEFR A1–C2.

## 11. Câu hỏi cần chốt

1. **Công nghệ:** dùng lại hướng cũ (Next.js + Spring Boot + PostgreSQL + AI service Python/Gemini) hay chọn khác? `.env` hiện có PostgreSQL, cổng backend 8081, Gemini.
2. **Chạy ở đâu:** chỉ trên máy cá nhân (localhost, có thể bỏ đăng nhập) hay đưa lên server/internet (bắt buộc đăng nhập)?
3. **Thứ tự phân kỳ** ở §5 (Từ vựng → Ôn tập → Reading → Ngữ pháp → Writing → Listening → Speaking) có đúng ưu tiên không?
4. **Đáp án thiếu:** cho AI đề xuất đáp án cho câu `MISSING`/`STUDENT` rồi duyệt, hay tự duyệt tay hoàn toàn? Câu chưa xác nhận có tính điểm không?
5. **Bài làm cũ trong vở:** giữ hiển thị "Bài làm trước đây" + nhận xét giáo viên, hay bỏ hẳn cho sạch?
6. **Audio Listening:** bạn có file mp3 Cambridge 10–14 và Audio 1–10 không? Nếu có, để ở đâu?
7. **Speaking:** giai đoạn đầu có cần ghi âm + chấm giọng nói, hay chỉ trả lời bằng chữ? (Câu hỏi đã có: bộ đề Ngọc Bách quý 3/2026.)
12. **Câu mẫu Speaking:** nguyên tắc Part 2 và Part 3 (độ dài, cấu trúc) theo đề xuất ở §6.9 hay bạn muốn khác? Các chi tiết Claude tự thêm trong biên bản 8–9/12 (nhà 3 tầng, em trai, giày Nike…) bạn xác nhận dần trên web hay sửa một lần trước khi nhập?
8. **Mức đánh giá thẻ:** 2 mức (Cần ôn / Đã nhớ) hay 4 mức (Lại / Khó / Tốt / Dễ)?
9. **Phát âm thẻ từ:** giọng đọc trình duyệt (miễn phí, có ngay) hay file audio?
10. **Gamification:** chỉ chuỗi ngày + sao, hay thêm XP/cấp độ?
11. **Nhận diện:** giữ tông xanh đậm + kem như site mẫu hay chọn bảng màu khác?
