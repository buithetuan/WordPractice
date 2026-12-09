# WordPractice — thiết kế giao diện (mockup)

Mockup tĩnh của các màn chính, dựng bằng HTML/CSS rồi xuất ra ảnh PNG. Đây là bản vẽ để chốt giao diện trước khi viết code thật; khi làm frontend, dùng lại màu, chữ, khoảng cách trong `assets/styles.css`.

## Xem nhanh

- Ảnh desktop (rộng 1440px): `png/desktop/`
- Ảnh mobile (rộng 390px, độ phân giải @2x): `png/mobile/`
- Mở trực tiếp file trong `screens/` bằng trình duyệt để xem bản HTML (cần mạng để tải font).

| # | Màn | File | Nội dung mẫu lấy từ kho Ielts2026 |
|---|---|---|---|
| 01 | Trang chủ | `01-trang-chu.html` | Việc hôm nay, chuỗi ngày, độ chính xác Reading theo dạng câu, 6 mảng |
| 02 | Lộ trình | `02-lo-trinh.html` | Từ vựng Environment chia 3 danh sách, 11 bài |
| 03 | Học thẻ | `03-hoc-the.html` | Thẻ *deforestation* (Vocabulary 1), đánh giá 4 mức |
| 04 | Bài luyện | `04-bai-tap.html` | Điền từ vào câu ví dụ, trạng thái trả lời sai |
| 05 | Làm bài Reading | `05-reading-lam-bai.html` | *Smart Machines in the Classroom*, T/F/NG 2 cột |
| 06 | Kết quả Reading | `06-reading-ket-qua.html` | Bằng chứng trong bài, bài làm trong vở, từ vựng của bài |
| 07 | Viết Writing | `07-writing-viet-bai.html` | Đề Task 2 trong ngân hàng ý tưởng Environment, dàn ý gợi ý |
| 08 | Kết quả chấm Writing | `08-writing-ket-qua.html` | Band 4 tiêu chí, chữa lỗi kiểu bút đỏ |
| 09 | Listening nghe chép | `09-listening.html` | *Audio 1: Health club customer research* |
| 10 | Speaking: chủ đề | `10-speaking-chu-de.html` | Bộ đề dự đoán quý 3/2026, Part 1 theo chủ đề, số câu có mẫu, chi tiết cần xác nhận |
| 10b | Speaking: câu mẫu | `10b-speaking-cau-mau.html` | Chủ đề *Travelling*: mẫu ẩn, mở từng lớp "Trả lời chính" / "Why?", câu mở rộng, chi tiết AI đoán gạch chấm đỏ |
| 10c | Speaking: luyện nói Part 2 | `10c-speaking-luyen-noi.html` | Đề 1 trong bộ đề, ghi chú lúc chuẩn bị, ghi âm 2 phút |
| 11 | Ôn tập | `11-on-tap.html` | Thẻ đến hạn 7 ngày, bộ thẻ theo chủ đề / bài đọc / tự tạo |
| 12 | Duyệt đáp án | `12-duyet-noi-dung.html` | Hàng đợi duyệt, trạng thái đáp án, ngữ cảnh trong file gốc |

Số liệu tiến độ (12 ngày, 24 thẻ, band 6.0…) là số giả để minh hoạ.

## Ý tưởng hình ảnh: "vở học"

Kho học liệu là vở học đã làm (bút dạ vàng đánh dấu từ khoá, chữ đỏ chữa bài), nên giao diện mượn đúng những dấu vết đó:

- **Bút dạ vàng** là điểm nhấn duy nhất: việc đang làm, ngày hôm nay, chỗ người học highlight trong bài đọc.
- **Bút đỏ** chỉ dùng cho lỗi và chỗ chữa (gạch bỏ + chữ viết tay), giống giáo viên chữa vở.
- **Xanh lá** chỉ dùng cho đúng / bằng chứng / đã xác nhận.
- Nội dung học (bài đọc, bài viết, câu ví dụ, đề) dùng chữ có chân để đọc lâu không mỏi; giao diện dùng chữ không chân.

## Token

| Tên | Giá trị | Dùng cho |
|---|---|---|
| `--ink` | `#0F3D3A` | Header, nút chính, khối nhấn |
| `--ink-2` | `#1E6B63` | Thanh tiến độ, focus |
| `--paper` | `#F5F0E3` | Nền trang |
| `--sheet` | `#FFFDF7` | Mặt giấy (vùng nội dung) |
| `--line` | `#E4DBC8` | Đường kẻ |
| `--marker` | `#FFD54F` | Bút dạ vàng |
| `--pen` | `#C42B2B` | Lỗi, chữa bài |
| `--ok` | `#2C7A4B` | Đúng, bằng chứng |

| Font | Vai trò |
|---|---|
| Be Vietnam Pro | Giao diện, tiêu đề (400–800) |
| Literata | Bài đọc, bài viết, câu ví dụ, đề |
| Patrick Hand | Chữ bút đỏ, ghi chú tay |

Cỡ chữ: 12 / 14 / 16 / 20 / 24 / 32px. Bo góc theo cấp: khối lớn 28px, thẻ 20px, nút 12px, nhãn tròn.

## Quy ước tương tác

- Mọi màn học có phím tắt và hiện gợi ý phím (`Space`, `1–4`, `Enter`, `R`, `E`, `S`).
- Màn làm bài dùng thanh tập trung (Thoát, tên bài, tiến độ, đồng hồ) thay cho menu chính.
- Mobile: menu chính chuyển xuống thanh tab dưới; Reading chuyển 2 cột thành 2 tab "Bài đọc / Câu hỏi".

## Xuất lại ảnh

Sau khi sửa HTML/CSS:

```powershell
node design/scripts/export-png.mjs
```

Chỉ xuất một vài màn: `node design/scripts/export-png.mjs 05 06`. Script dùng Chrome cài sẵn ở chế độ headless (đổi đường dẫn bằng biến `CHROME_PATH`).

## Cấu trúc

```
design/
  assets/styles.css    token + thành phần dùng chung
  assets/shell.js      bộ icon, thanh menu trên, thanh tab mobile
  screens/*.html       14 màn
  png/desktop, mobile  ảnh đã xuất
  scripts/export-png.mjs
```
