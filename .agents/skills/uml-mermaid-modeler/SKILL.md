---
name: uml-mermaid-modeler
description: "Dùng khi cần vẽ Use Case, Activity, Sequence, State, Class hoặc ERD bằng Mermaid cho hệ thống đặt lịch phòng khám."
---

# UML Mermaid Modeler

## Hướng dẫn
1. Xuất sơ đồ trong khối ` ```mermaid `, cú pháp phải hợp lệ.
2. State diagram vòng đời lịch khám: Chờ xác nhận -> Đã xác nhận -> Đã check-in -> Hoàn thành; nhánh Hủy và No-show.
3. Sequence diagram bắt buộc cho: đặt lịch, gợi ý chuyên khoa AI, tóm tắt hồ sơ AI.
4. ERD gồm: User, Patient, Doctor, Specialty, DoctorSchedule, TimeSlot, Appointment, MedicalRecord, Prescription, Notification, AiAuditLog.
5. Tên thực thể và trường phải khớp với SRS.
