---
name: booking-ai-ui-flows
description: "Dùng khi cài đặt các luồng UI đặc thù của phòng khám: Wizard đặt lịch 3 bước, chọn khung giờ chống double-booking, AI gợi ý chuyên khoa (SCR-03) và AI tóm tắt bệnh án (SCR-09)."
---

# Booking & Medical AI UI Flows

## Hướng dẫn
1. **Wizard đặt lịch 3 bước (`SCR-04`):**
   - Bước 1: Chọn ngày trong 30 ngày tới và chọn khung giờ (`AVAILABLE` mới cho chọn; `FULL`/`BLOCKED` bị khóa).
   - Bước 2: Nhập triệu chứng, lý do khám.
   - Bước 3: Xem tóm tắt bác sĩ, chuyên khoa, khung giờ, phí khám và xác nhận.
2. **Xử lý chống trùng lịch trên UI:**
   - Khóa nút "Xác nhận đặt lịch" ngay khi đang gửi request để tránh double-submit.
   - Nếu Backend trả `409 Conflict` (slot vừa hết chỗ), hiển thị thông báo rõ ràng và tự động tải lại danh sách slot mới nhất để bệnh nhân chọn giờ khác.
   - Ẩn/vô hiệu hóa nút Hủy/Đổi lịch trên `SCR-05` kèm lý do nếu vi phạm quy tắc thời gian (`BR-11`/`BR-12`).
3. **Giao diện AI 1 — Gợi ý chuyên khoa (`SCR-03`):**
   - Ô nhập triệu chứng có bộ đếm ký tự `0/1000`, chọn thời gian khởi phát và mức độ.
   - Nếu `isEmergency = true`: hiển thị **banner đỏ khẩn cấp** ở trên cùng khuyên gọi cấp cứu / đến cơ sở y tế gần nhất ngay lập tức.
   - Luôn hiển thị **khung cảnh báo tham khảo (disclaimer)** từ Backend ở vị trí nổi bật, **không cho phép đóng/ẩn**.
   - Hiển thị 1–3 chuyên khoa gợi ý kèm thanh độ tin cậy (%) và nút "Đặt lịch chuyên khoa này" chuyển thẳng sang `SCR-04` đã lọc sẵn chuyên khoa.
4. **Giao diện AI 2 — Tóm tắt bệnh án (`SCR-09`):**
   - Đặt ở cột trái song song với form khám bệnh; làm nổi bật **cảnh báo dị ứng** (màu đỏ), thuốc đang dùng và tiền sử bệnh nền.
   - Có nút "Tạo lại tóm tắt" (kèm trạng thái loading/fallback khi AI chậm hoặc lỗi) và tab xem đối chiếu bệnh án gốc.
