# WordPractice

Vở học IELTS cá nhân: lộ trình từ vựng theo chủ đề, học thẻ, bài luyện và ôn tập theo lịch FSRS; luyện Speaking theo bộ đề dự đoán với câu mẫu của bạn; viết bài Writing và nhờ AI (Gemini) chấm theo band descriptors. Nội dung đọc từ kho học liệu Ielts2026 trên máy.

- `backend/`: Spring Boot 3.5, Java 21, Flyway, PostgreSQL. Cổng 8081.
- `frontend/`: Next.js 16, React 19. Cổng 3000, chuyển `/api/*` sang backend.
- `docs/`: đặc tả sản phẩm (`PRODUCT_SPEC.md`) và thiết kế CSDL (`DATABASE.md`).
- `design/`: mockup giao diện.
- `materials/Ielts2026/`: học liệu, không commit.

## Chuẩn bị

1. PostgreSQL 17 với DB `vocab_learning`.
2. Chép `.env.example` thành `.env` ở thư mục gốc rồi điền:
   - `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`
   - `OWNER_EMAIL`, `OWNER_PASSWORD`, `OWNER_NAME`: tài khoản đăng nhập duy nhất. Backend tạo hoặc cập nhật tài khoản này mỗi lần khởi động.
   - `MATERIALS_ROOT` nếu học liệu không nằm ở `materials/Ielts2026`.
   - `GEMINI_API_KEY`, `GEMINI_MODEL`: khoá và model Gemini để chấm Writing, Speaking và viết câu mẫu. Thiếu khoá thì bài vẫn được lưu, chỉ chưa chấm.
   - `DATA_DIR` nếu muốn để ghi âm và ảnh đề ngoài thư mục `data/` (mặc định `../data` tính từ `backend/`).
3. Java 21, Maven, Node 22 trở lên.

`.env` chứa mật khẩu và khoá API nên đã nằm trong `.gitignore`. Không commit file này. Thư mục `data/` (ghi âm, ảnh đề Task 1) cũng không commit.

## Chạy

Backend (lần đầu Flyway tự dựng schema):

```powershell
cd backend; mvn spring-boot:run
```

Frontend:

```powershell
cd frontend; npm install; npm run dev
```

Mở http://localhost:3000 và đăng nhập bằng `OWNER_EMAIL` / `OWNER_PASSWORD`.

## Lần đầu dùng

1. Vào **Nội dung**, bấm **Nhập lại kho học liệu**. Importer đọc:
   - bộ **Của tôi**: các file `VOCABULARY*.docx` trong `Vocab/` và `Writing/Vocab/` (cả thư mục con);
   - **Bộ Forum**: các file CSV ForumFlash trong `Vocab/Forum/`, mỗi file một chủ đề, chia bài 20 từ.
   - **Speaking**: file bộ đề dự đoán (PDF có `SPEAKING` và `QUÝ` trong tên) và file biên bản luyện (`Tổng hợp luyện…pdf`) trong `Speaking/`. Câu trả lời trong biên bản thành câu mẫu, ghép vào câu hỏi của bộ đề.
   - **Writing**: đề Task 2 gợi ý (kèm dàn ý nếu có) trong `Writing/Task 2/Topic/*.docx`.
   File chuyển sang thư mục khác mà nội dung không đổi vẫn giữ nguyên tiến độ và thẻ ôn.
2. Vào **Lộ trình**, chọn bộ (Của tôi / Bộ Forum) và chủ đề, học thẻ rồi làm bài luyện.
3. Thẻ đã đánh giá hoặc bấm **+ Ôn tập** sẽ vào **Ôn tập**, lịch ôn tính theo FSRS.
4. **Speaking** (tab trong Lộ trình): mở chủ đề, tự trả lời trước rồi mới mở câu mẫu. Câu chưa có mẫu thì bấm **Viết mẫu bằng AI**; AI chỉ viết theo **Hồ sơ trả lời**, chi tiết nó tự thêm nằm ở mục cần xác nhận. **Luyện hỏi đáp** ghi âm, Chrome chuyển giọng nói thành chữ (sửa lại được), AI chấm Fluency, Lexical, Grammar; phát âm không chấm.
5. **Writing**: chọn đề Task 2 hoặc bấm **Thêm đề** (Task 1 kèm ảnh biểu đồ). Bài tự lưu nháp; **Nộp và chấm** cho điểm 4 tiêu chí, gạch lỗi trong bài, gợi ý từ vựng và bản viết lại band 8. Mọi bài nộp đều được giữ.

Mỗi lần gọi Gemini được ghi vào bảng `ai_call` (không lưu khoá, không lưu ảnh). Điểm AI chỉ là ước lượng.

Nhập lại nhiều lần vẫn an toàn: mục không đổi giữ nguyên, mục đã sửa tay trong **Nội dung** không bị ghi đè (báo xung đột), mục không còn trong file thì bị ẩn chứ không xoá.

## Kiểm tra

```powershell
cd frontend; npm run typecheck
```

## Chưa làm

Reading, Listening, Ngữ pháp; bài lý thuyết Writing (các file phương pháp trong `Writing/Task 1`, `Writing/Task 2`); đọc theo video Speaking; bài nối từ với nghĩa; bài PRACTICE gốc trong học liệu; nhập CSV/XLSX.
