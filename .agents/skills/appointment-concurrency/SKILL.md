---
name: appointment-concurrency
description: "Dùng khi cài đặt hoặc kiểm thử logic đặt, hủy, đổi lịch khám, chống trùng lịch (double-booking) và xử lý đồng thời."
---

# Appointment Concurrency

## Hướng dẫn
1. Ràng buộc unique composite ở DB (doctor_id, date, start_time) làm lớp bảo vệ cuối cùng.
2. Dùng optimistic locking (@Version) hoặc pessimistic lock khi giữ khung giờ; trả HTTP 409 khi trùng.
3. Business rule: không đặt lịch quá khứ; hủy/đổi chỉ trước giờ khám tối thiểu X giờ; một bệnh nhân không đặt hai lịch trùng giờ; không đặt vào ngày bác sĩ nghỉ.
4. Mọi thay đổi trạng thái đi qua một state machine, chặn chuyển trạng thái không hợp lệ.
5. Viết test đa luồng: nhiều request cùng một khung giờ, chỉ một thành công.
