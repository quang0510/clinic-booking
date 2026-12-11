---
name: spring-boot-clinic-backend
description: "Dùng khi viết hoặc sửa backend Java 17 Spring Boot cho hệ thống phòng khám: controller, service, repository, entity, DTO, security, scheduler, email."
---

# Spring Boot Clinic Backend

## Hướng dẫn
1. Kiến trúc phân lớp: Controller -> Service -> Repository; dùng DTO (record), không trả Entity ra ngoài.
2. Validation bằng Jakarta Validation; lỗi xử lý tập trung trong @ControllerAdvice với format lỗi thống nhất.
3. Spring Security + JWT, RBAC 4 vai trò: PATIENT, DOCTOR, RECEPTIONIST, ADMIN. Mật khẩu dùng BCrypt.
4. Bệnh nhân chỉ xem được hồ sơ của chính mình; bác sĩ chỉ xem hồ sơ bệnh nhân đã/đang được khám.
5. @Scheduled cho nhắc lịch và tự chuyển No-show; JavaMailSender cho email.
6. Secret và API key lấy từ biến môi trường, không hard-code.
7. Dùng LocalDate/LocalTime, thống nhất múi giờ Asia/Ho_Chi_Minh.
8. Migration bằng Flyway, kèm seed data mẫu. Có OpenAPI/Swagger.
