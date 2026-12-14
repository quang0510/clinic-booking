# AGENTS.md — Hướng dẫn & Quy tắc dự án Hệ thống Đặt lịch phòng khám (CABS)

Tài liệu này cung cấp ngữ cảnh, quy chuẩn kỹ thuật và quy trình làm việc bắt buộc cho AI khi tham gia phát triển dự án **Hệ thống Đặt lịch phòng khám (Clinic Appointment Booking System - CABS)**.

---

## 1. Tổng quan dự án

- **Tên dự án:** Hệ thống Đặt lịch phòng khám (CABS) — Đồ án học tập, mô hình phòng khám đa khoa 1 cơ sở (5–30 bác sĩ, tối đa ~500 lượt khám/ngày).
- **Tài liệu đặc tả nguồn (Single Source of Truth):** `SRS_He_thong_Dat_lich_phong_kham.md` (chuẩn ISO/IEC/IEEE 29148:2018).
- **4 vai trò người dùng (RBAC):** `PATIENT` (Bệnh nhân), `DOCTOR` (Bác sĩ), `RECEPTIONIST` (Lễ tân), `ADMIN` (Quản trị viên).
- **Phạm vi chính (In-Scope):**
  1. Tài khoản, xác thực JWT (Access/Refresh) và phân quyền RBAC.
  2. Quản lý chuyên khoa, hồ sơ bệnh nhân (có hỗ trợ khách walk-in), hồ sơ bác sĩ, ca làm việc (`doctor_schedules`), khung giờ khám (`time_slots`) và lịch nghỉ.
  3. Đặt lịch, hủy lịch, đổi lịch, xác nhận/từ chối, check-in, hoàn thành khám, đánh dấu no-show — có cơ chế chống trùng lịch (double-booking).
  4. Hồ sơ bệnh án điện tử cơ bản (EMR): chẩn đoán, đơn thuốc, chỉ định/kết quả cận lâm sàng dạng văn bản, ghi chú, hẹn tái khám.
  5. Thông báo Email & In-app, nhắc lịch tự động bằng Scheduler.
  6. Dashboard báo cáo thống kê cơ bản và xuất CSV.
  7. **AI 1 — Gợi ý chuyên khoa từ triệu chứng:** Dùng Spring AI trả về JSON có cấu trúc, kèm cảnh báo tham khảo bắt buộc và phát hiện dấu hiệu cấp cứu.
  8. **AI 2 — Tóm tắt hồ sơ bệnh án cho bác sĩ:** Dùng Spring AI tổng hợp tiền sử, dị ứng, thuốc đang dùng dạng JSON có cấu trúc trước buổi khám.
- **Ngoài phạm vi (Out-of-Scope — không cài đặt):** Thanh toán trực tuyến/hóa đơn điện tử, Telemedicine/video call, quản lý kho thuốc/BHYT, PACS/DICOM/HL7, app mobile native, SMS/Zalo ZNS, đa chi nhánh (multi-tenant), **AI chẩn đoán bệnh hoặc kê đơn thuốc tự động (tuyệt đối cấm)**.

---

## 2. Công nghệ & Kiến trúc (Tech Stack)

| Thành phần | Công nghệ / Phiên bản |
| :--- | :--- |
| Ngôn ngữ & Framework | Java 17, Spring Boot `3.4.5` |
| Web & API Docs | Spring Web MVC, Springdoc OpenAPI (`2.8.6`) -> `/swagger-ui.html` |
| Dữ liệu & Migration | Spring Data JPA (`ddl-auto: validate`, `open-in-view: false`), Flyway |
| Cơ sở dữ liệu | PostgreSQL 16 (chính, qua Docker Compose) & H2 `MODE=PostgreSQL` (local/test) |
| Bảo mật | Spring Security, JJWT `0.12.6` (stateless JWT) |
| Tích hợp AI | Spring AI `1.0.0` (`spring-ai-starter-model-openai`, `ChatClient`, Structured Output) |
| Tiện ích & Kiểm thử | Lombok, Bean Validation, Spring Mail, JUnit 5, Spring Boot Test, Spring Security Test |
| Frontend (dự kiến) | React 18+ (Vite + TypeScript), Responsive Web Design, gọi REST API (`frontend/`) |
| Múi giờ chuẩn | `Asia/Ho_Chi_Minh` (DB, JPA, Jackson, Scheduler) |

---

## 3. Cấu trúc thư mục dự án

```text
├── .agents/skills/                     # 11 skills chuyên biệt cho dự án (7 Backend/chung + 4 Frontend)
├── frontend/                           # Mã nguồn Frontend (React 18+ / Vite / TypeScript)
│   ├── public/
│   └── src/                            # api, components, context, hooks, pages (SCR-01..SCR-11), routes, types, utils
├── research/                           # Nhật ký công việc AI theo từng ngày (YYYY-MM-DD.md)
├── src/                                # Mã nguồn Backend (Spring Boot)
│   ├── main/
│   │   ├── java/com/clinic/booking/
│   │   │   ├── config/                 # SecurityConfig, OpenApiConfig, AI/Async/Scheduler config
│   │   │   ├── controller/             # REST Controllers (chỉ nhận/trả DTO)
│   │   │   ├── dto/                    # Request/Response DTOs
│   │   │   ├── entity/                 # JPA Entities
│   │   │   ├── exception/              # BusinessException, ResourceNotFoundException, GlobalExceptionHandler
│   │   │   ├── repository/             # Spring Data JPA Repositories
│   │   │   └── service/                # Business Logic & Transaction boundaries
│   │   └── resources/
│   │       ├── application.yml         # Cấu hình chính (PostgreSQL)
│   │       ├── application-h2.yml      # Profile H2 chạy nhanh khi chưa bật Docker
│   │       └── db/migration/           # Flyway SQL migrations (V1..VN)
│   └── test/java/com/clinic/booking/   # Unit, Integration & Migration tests
├── docker-compose.yml                  # PostgreSQL 16 service
├── pom.xml                             # Maven dependencies & build config
├── SRS_He_thong_Dat_lich_phong_kham.md # Đặc tả yêu cầu đầy đủ
└── AGENTS.md                           # File quy tắc này
```

---

## 4. Lệnh build, chạy và kiểm thử (Windows PowerShell)

> Lưu ý môi trường: Windows PowerShell 5.1 (dùng `;` thay cho `&&` khi nối lệnh).

- **Chạy toàn bộ test:**
  ```powershell
  .\mvnw.cmd test
  ```
- **Chạy ứng dụng cục bộ không cần Docker (dùng H2):**
  ```powershell
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"
  ```
- **Khởi động PostgreSQL bằng Docker Compose và chạy ứng dụng:**
  ```powershell
  docker compose up -d
  .\mvnw.cmd spring-boot:run
  ```
- **Truy cập nhanh khi server đang chạy (`http://localhost:8080`):**
  - Swagger UI: `/swagger-ui.html`
  - OpenAPI JSON: `/v3/api-docs`
  - H2 Console (khi chạy profile `h2`): `/h2-console`

---

## 5. Quy chuẩn lập trình & An toàn bắt buộc

1. **Cơ sở dữ liệu & Flyway:**
   - Luôn tuân thủ `ddl-auto: validate` — mọi thay đổi schema phải đi qua Flyway migration mới (`V{N}__mo_ta.sql`).
   - **Không chỉnh sửa** các file migration cũ đã được áp dụng (`V1`–`V4`...).
   - Script SQL phải tương thích cả **PostgreSQL 16** và **H2 (`MODE=PostgreSQL`)** để test tự động luôn chạy xanh.
2. **Kiến trúc Backend & REST API:**
   - Phân tầng rõ: `Controller` -> `Service` -> `Repository`.
   - Không trả trực tiếp JPA Entity ra API; luôn dùng DTO và kiểm tra đầu vào bằng `@Valid`.
   - Ném ngoại lệ nghiệp vụ qua `BusinessException` / `ResourceNotFoundException` để `GlobalExceptionHandler` trả `ApiErrorResponse` thống nhất.
   - Luôn kiểm tra phân quyền RBAC đúng 4 vai trò và quyền sở hữu dữ liệu (bệnh nhân chỉ xem lịch/hồ sơ của chính mình).
3. **Đặt lịch & Xử lý đồng thời (Concurrency):**
   - Bảo vệ chống double-booking ở cả tầng ứng dụng (`@Transactional`, optimistic locking `@Version` trên `time_slots` hoặc pessimistic lock khi cần) và ràng buộc `UNIQUE` / `CHECK` trong DB.
4. **An toàn tính năng AI y tế (Medical AI Guardrails):**
   - **Cấm tuyệt đối** AI đưa ra chẩn đoán xác định hoặc kê đơn thuốc.
   - Mọi phản hồi gợi ý triệu chứng phải có **disclaimer tham khảo bắt buộc** và **phát hiện dấu hiệu cấp cứu** (red flags -> khuyên gọi cấp cứu / đến viện ngay).
   - Che/loại bỏ dữ liệu định danh cá nhân (PII/PHI) trước khi gửi tới LLM; có lớp chống prompt injection.
   - Dùng `ChatClient` + Structured Output (`BeanOutputConverter` / JSON Schema), validate đầu ra, có timeout, retry hợp lý, fallback an toàn và lưu audit log.
5. **Bảo mật & Bí mật cấu hình:**
   - Không hardcode hay commit API key, JWT secret production, mật khẩu SMTP thật; dùng biến môi trường theo `.env.example`.

---

## 6. Bộ Skills chuyên biệt trong dự án (`.agents/skills/`)

Trước khi làm các hạng mục tương ứng, AI cần đọc và tuân thủ skill liên quan:

| Skill | Khi nào sử dụng |
| :--- | :--- |
| `spring-boot-clinic-backend` | Viết/sửa controller, service, repository, entity, DTO, security, scheduler, email |
| `appointment-concurrency` | Cài đặt hoặc kiểm thử đặt/hủy/đổi lịch, chống double-booking và xử lý đồng thời |
| `spring-ai-structured-output` | Tích hợp Spring AI (`ChatClient`, Structured Output, validate, retry, fallback, audit log) |
| `medical-ai-guardrails` | Thiết kế/kiểm tra an toàn AI y tế (disclaimer, cấp cứu, chống prompt injection, che PII) |
| `test-designer` | Thiết kế test case và viết test JUnit 5, Mockito, Spring Boot Test, test AI |
| `srs-writer` | Viết, rà soát hoặc chỉnh sửa tài liệu SRS theo IEEE 29148 |
| `uml-mermaid-modeler` | Vẽ sơ đồ Use Case, Activity, Sequence, State, Class, ERD bằng Mermaid |
| `react-clinic-frontend` | Viết/sửa Frontend React 18+ (Vite + TypeScript): routing, JWT auth, RBAC, REST API, xử lý lỗi |
| `clinic-ui-ux-design` | Thiết kế UI/UX 11 màn hình `SCR-01`–`SCR-11`, responsive, màu trạng thái, in đơn thuốc |
| `booking-ai-ui-flows` | Cài đặt Wizard đặt lịch 3 bước, xử lý 409 double-booking, UI AI gợi ý (`SCR-03`) & tóm tắt (`SCR-09`) |
| `frontend-testing-qa` | Kiểm thử Frontend (Vitest, React Testing Library), test phân quyền, lỗi 409 và an toàn UI AI |

---

## 7. Quy tắc bắt buộc — Nhật ký công việc hằng ngày (`research/`)

Sau khi hoàn thành **mỗi task / yêu cầu của người dùng** trong dự án này (tạo/sửa code, tài liệu, cấu hình, kiểm thử, thiết kế, nghiên cứu,...), AI **bắt buộc** ghi nhận lại công việc đã làm vào thư mục `research/`:

1. **File theo ngày:** `research/YYYY-MM-DD.md` (theo ngày hiện tại).
   - Nếu file ngày hôm đó chưa tồn tại, tạo mới theo cấu trúc chuẩn (`Tổng quan`, `Các task đã thực hiện`).
   - Nếu đã tồn tại, bổ sung thêm mục `### Task N: ...` nối tiếp vào cuối file, **không xóa** các task trước đó trong ngày.
2. **Nội dung mỗi task cần ghi đủ:**
   - Yêu cầu / mục tiêu của task.
   - Chi tiết công việc AI đã thực hiện.
   - Danh sách file tạo mới, chỉnh sửa hoặc kết quả kiểm chứng (nếu có).
3. **Cập nhật mục lục:** Nếu tạo file ngày mới, cập nhật thêm dòng tương ứng trong `research/README.md`.

---

## 8. Quy tắc bắt buộc — Commit & Push Git sau mỗi task

Sau khi hoàn thành **mỗi task** (đã chạy kiểm thử xanh và đã cập nhật nhật ký `research/YYYY-MM-DD.md`), AI **bắt buộc** thực hiện commit và đẩy mã nguồn lên remote GitHub (`origin main`):

1. Kiểm tra `git status` để chắc chắn không commit nhầm bí mật cấu hình (`.env`, API key thật) hay file tạm Office (`~$*`).
2. Tạo commit với thông điệp rõ ràng theo Conventional Commits có gắn mã task (ví dụ: `feat(auth): implement patient registration, login lockout and logout (T07)`).
3. Chạy `git push origin main` và báo lại mã commit cho người dùng.
