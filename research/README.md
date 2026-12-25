# Nhật ký công việc theo ngày (`research/`)

Thư mục này lưu lại nhật ký các công việc (task) mà bạn yêu cầu thực hiện theo từng ngày trong dự án **Hệ thống Đặt lịch phòng khám (CABS)**.

## Quy ước đặt tên file
- Mỗi ngày là một file Markdown theo định dạng: `YYYY-MM-DD.md` (ví dụ: `2026-12-09.md`).
- Trong mỗi file ghi rõ:
  - Danh sách các task/yêu cầu trong ngày.
  - Kết quả thực hiện và các file tạo mới / chỉnh sửa liên quan.
  - Ghi chú hoặc việc cần làm tiếp (nếu có).

## Danh sách các ngày đã ghi nhận
- [2026-12-09.md](./2026-12-09.md) — Đặc tả SRS, bộ Skills, khởi tạo khung Spring Boot, xuất tài liệu kế hoạch & báo cáo.
- [2026-12-10.md](./2026-12-10.md) — Thiết kế đầy đủ schema CSDL (Flyway V3), dữ liệu mẫu (V4) và test migration.
- [2026-12-11.md](./2026-12-11.md) — Kiểm tra nhật ký dự án và thiết lập thư mục `research/` theo dõi công việc hằng ngày.
- [2026-12-14.md](./2026-12-14.md) — Hoàn thành các Task T07, T08 (Backend Auth & RBAC — 40/40 test PASS) và T33, T34, T35, T36, T37 (Frontend Layout/Auth SCR-02, Trang chủ & Chi tiết BS SCR-01/SCR-04, AI Gợi ý chuyên khoa SCR-03, Wizard Đặt lịch 3 bước, Lịch khám của tôi SCR-05, Hồ sơ SK & Chuông thông báo SCR-06, Quầy Lễ tân điều phối & Walk-in SCR-07 — 32/32 test PASS).
- [2026-12-15.md](./2026-12-15.md) — Hoàn thành Task T38 (Màn hình Bác sĩ SCR-08 Lịch khám ngày & Đăng ký lịch nghỉ; SCR-09 Thẻ Tóm tắt bệnh án AI cảnh báo dị ứng, Form EMR, Kê đơn thuốc động, Khóa 24h Addendum & In đơn thuốc — 39/39 test PASS).
- [2026-12-20.md](./2026-12-20.md) — Hoàn thành Task T39, T40, OAuth2 Google/Facebook và các Task Backend T09–T15 (169/169 test PASS).
- [2026-12-21.md](./2026-12-21.md) — Hoàn thành Task T16 (Unit & Integration Test cho PAT, DOC, SCH và bác sĩ nghỉ đột xuất — TC-03..TC-06, 184/184 test PASS) và Task T17 (API Đặt lịch mới với Optimistic Lock `@Version`, `BR-08`..`BR-10`, `TC-07`..`TC-08` — 202/202 test PASS).
- [2026-12-23.md](./2026-12-23.md) — Hoàn thành Task T18 & T19 (API Xem danh sách/chi tiết lịch khám chống IDOR, Hủy lịch chặn < 4h & Đổi lịch nguyên tử — FR-BOK-02..04, BR-11..12, 241/241 test PASS).
- [2026-12-24.md](./2026-12-24.md) — Hoàn thành Task T20–T23 (State Machine `BR-14`, Xác nhận/Từ chối, Check-in cấp STT, Hoàn thành khám, No-show thủ công/tự động, EMR/Đơn thuốc khóa 24h Addendum, Lịch sử bệnh án `BR-18` — 328/328 test PASS) và Rà soát lỗi toàn dự án (`T01`–`T23`, OAuth2 & `T33`–`T40`).
- [2026-12-25.md](./2026-12-25.md) — Khắc phục toàn diện lỗi sau rà soát dự án (Flyway `V9`, Bảo mật/JWT/OAuth2, PG16, Đồng thời, EMR, Frontend `SCR-01`–`SCR-11`) và hoàn thành Task T24 (Bộ test đa luồng double-booking 5 thread/1 slot, test biên & E2E `TC-07`..`TC-14` BOK/APT/EMR — **374/374 Backend test PASS**, **57/57 Frontend test PASS**).
