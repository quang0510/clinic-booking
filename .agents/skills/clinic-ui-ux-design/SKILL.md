---
name: clinic-ui-ux-design
description: "Dùng khi thiết kế và xây dựng giao diện cho 11 màn hình SCR-01 đến SCR-11: bố cục y tế, responsive desktop/mobile, màu trạng thái lịch hẹn, biểu mẫu và in đơn thuốc/phiếu hẹn."
---

# Clinic UI/UX Design

## Hướng dẫn
1. Giao diện sử dụng **tiếng Việt** làm ngôn ngữ chính, thuật ngữ y tế dễ hiểu, nhất quán theo SRS Mục 5.1 (`SCR-01`–`SCR-11`).
2. Phong cách y tế sạch sẽ, tin cậy, độ tương phản cao; hạn chế chữ nhỏ khó đọc và tránh hiệu ứng gây rối mắt.
3. Responsive Web Design bắt buộc tương thích tốt trên desktop (`>= 1280×720`) và mobile (`>= 375×667`); bảng dữ liệu dài có cuộn ngang hoặc chuyển dạng thẻ trên mobile.
4. Quy ước màu sắc trạng thái nhất quán toàn hệ thống:
   - Slot khám: `AVAILABLE` (xanh lá), `FULL` (xám), `BLOCKED` (đỏ nhạt/khóa).
   - Lịch hẹn: `PENDING` (vàng/cam), `CONFIRMED` (xanh dương), `CHECKED_IN` (tím/xanh ngọc nổi bật), `COMPLETED` (xanh lá), `CANCELLED` / `NO_SHOW` (đỏ/xám).
5. Màn hình lễ tân (`SCR-07`) và bác sĩ (`SCR-08`, `SCR-09`) tối ưu thao tác nhanh (lọc theo ngày/trạng thái/SĐT, nút hành động 1-click kèm hộp thoại xác nhận cho thao tác hủy/từ chối/no-show).
6. Hỗ trợ in phiếu hẹn, hồ sơ bệnh án và đơn thuốc (`SCR-05`, `SCR-09`) bằng CSS `@media print` (ẩn sidebar/navbar, trình bày gọn khổ A4/A5).
7. Đảm bảo accessibility cơ bản: có `<label>` cho mọi input, thông báo lỗi rõ ràng, nút có trạng thái `disabled` khi đang submit để tránh bấm đúp.
