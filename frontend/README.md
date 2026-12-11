# Frontend — Hệ thống Đặt lịch phòng khám (CABS)

Thư mục mã nguồn giao diện người dùng (Frontend) cho **Hệ thống Đặt lịch phòng khám (CABS)**, định hướng triển khai bằng **React 18+ (Vite + TypeScript)** gọi REST API từ Backend Spring Boot (`http://localhost:8080`, đã cấu hình sẵn CORS cho `http://localhost:5173` và `http://localhost:3000`).

## Cấu trúc thư mục

```text
frontend/
├── public/                 # Tài nguyên tĩnh công khai (favicon, logo...)
├── src/
│   ├── api/                # HTTP client (Axios/Fetch), JWT interceptors & các hàm gọi REST API
│   ├── assets/             # Hình ảnh, biểu tượng, CSS toàn cục
│   ├── components/         # Component dùng chung (Navbar, Sidebar, Modal, AI Disclaimer Banner...)
│   ├── context/            # State toàn cục (AuthContext, NotificationContext...)
│   ├── hooks/              # Custom React hooks
│   ├── pages/
│   │   ├── public/         # SCR-01 Trang chủ & tìm bác sĩ, SCR-02 Đăng nhập / Đăng ký / Quên MK
│   │   ├── patient/        # SCR-03 AI Gợi ý chuyên khoa, SCR-04 Đặt lịch 3 bước, SCR-05 Lịch & Hồ sơ SK
│   │   ├── receptionist/   # SCR-07 Quầy Lễ tân điều phối lịch khám & đặt lịch Walk-in
│   │   ├── doctor/         # SCR-08 Lịch khám của Bác sĩ, SCR-09 Bệnh án & Tóm tắt AI
│   │   ├── admin/          # SCR-10 Quản trị danh mục & ca làm việc, SCR-11 Dashboard & Audit AI
│   │   └── common/         # SCR-06 Hồ sơ cá nhân & Trung tâm thông báo
│   ├── routes/             # Cấu hình router & ProtectedRoute theo 4 vai trò RBAC
│   ├── types/              # TypeScript types/interfaces khớp DTO từ Backend
│   └── utils/              # Định dạng ngày giờ (+07:00), validation, tiện ích chung
├── .env.example            # Mẫu biến môi trường (URL API backend)
└── README.md               # Tài liệu này
```

## Ghi chú triển khai
- Ngôn ngữ giao diện chính: **Tiếng Việt** (theo SRS `A-08`).
- Thiết kế đáp ứng (Responsive): tối thiểu `1280×720` (desktop) và `375×667` (mobile).
- Mọi màn hình AI (`SCR-03`, `SCR-09`) phải hiển thị rõ cảnh báo tham khảo bắt buộc từ Backend (không cho phép ẩn) và làm nổi bật cảnh báo khẩn cấp / dị ứng.
