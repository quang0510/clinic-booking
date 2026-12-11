---
name: react-clinic-frontend
description: "Dùng khi viết hoặc sửa mã nguồn Frontend React 18+ (Vite + TypeScript) trong thư mục frontend/: cấu trúc module, routing, JWT auth, RBAC 4 vai trò, gọi REST API và xử lý lỗi."
---

# React Clinic Frontend

## Hướng dẫn
1. Tổ chức mã nguồn trong `frontend/src/` theo đúng cấu trúc: `api/`, `components/`, `context/`, `hooks/`, `pages/{public,patient,receptionist,doctor,admin,common}/`, `routes/`, `types/`, `utils/`.
2. Dùng TypeScript chặt chẽ (`strict`), định nghĩa interface/type trong `src/types/` khớp chính xác với DTO của Backend (`ISO-8601` kèm múi giờ `+07:00`).
3. Tập trung gọi API trong `src/api/` qua 1 HTTP client dùng chung (base URL lấy từ `import.meta.env.VITE_API_BASE_URL`, không hardcode domain).
4. Gắn `Authorization: Bearer <accessToken>` qua interceptor; xử lý tự động làm mới token khi hết hạn (`401`) và điều hướng về `SCR-02` khi phiên hết hiệu lực.
5. Áp dụng `ProtectedRoute` kiểm tra đúng 4 vai trò `PATIENT`, `DOCTOR`, `RECEPTIONIST`, `ADMIN` (chỉ ẩn/chặn trên UI kết hợp phân quyền thật ở Backend).
6. Chuẩn hóa hiển thị lỗi từ `ApiErrorResponse` của Backend (field validation errors hiển thị inline dưới từng ô nhập; lỗi nghiệp vụ hiển thị toast/alert rõ ràng).
7. Luôn xử lý đủ 4 trạng thái giao diện cho mọi màn hình gọi API: `loading`, `success`, `empty`, `error`.
8. Hiển thị ngày giờ thống nhất theo múi giờ `Asia/Ho_Chi_Minh` (`dd/MM/yyyy`, `HH:mm`).
