---
name: test-designer
description: "Dùng khi thiết kế test case và viết test (JUnit 5, Mockito, Spring Boot Test, REST Assured) cho hệ thống đặt lịch phòng khám, gồm test AI."
---

# Test Designer

## Hướng dẫn
1. Thiết kế test case bằng phân vùng tương đương, giá trị biên, bảng quyết định; đánh mã TC-xx và truy về mã FR.
2. Unit test service bằng JUnit 5 + Mockito; integration test bằng Spring Boot Test (+ Testcontainers nếu có).
3. Test biên bắt buộc: trùng lịch, hủy sát giờ, bác sĩ nghỉ đột xuất, đặt lịch quá khứ, đặt đồng thời cùng khung giờ.
4. Test AI: mock LLM, kiểm tra JSON đúng schema, JSON sai thì retry/fallback, triệu chứng khẩn cấp, prompt injection, input rỗng/quá dài.
5. Test phân quyền: bệnh nhân A không xem được hồ sơ bệnh nhân B.
