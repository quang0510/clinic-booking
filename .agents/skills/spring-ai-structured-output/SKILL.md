---
name: spring-ai-structured-output
description: "Dùng khi tích hợp LLM bằng Spring AI để trả JSON theo schema: ChatClient, BeanOutputConverter, validate, retry, fallback, timeout, audit log."
---

# Spring AI Structured Output

## Hướng dẫn
1. Dùng ChatClient; định nghĩa record cho output và dùng BeanOutputConverter / .entity(...) để ép JSON.
2. Tách system prompt và user prompt template, đặt trong file resource riêng, có biến đầu vào rõ ràng.
3. Sau khi nhận kết quả: validate schema và các trường bắt buộc; sai định dạng thì retry tối đa 2 lần, rồi fallback bằng thông báo thân thiện.
4. Cấu hình timeout, xử lý rate limit và lỗi API; không để lỗi AI làm sập luồng đặt lịch.
5. Ghi AiAuditLog mỗi lần gọi: input đã che PII, output, latency, token, trạng thái.
6. Tính năng 1 trả: danh sách chuyên khoa (tên, độ tin cậy, lý do), cờ khẩn cấp, disclaimer.
7. Tính năng 2 trả: tiền sử, dị ứng, thuốc đang dùng, chẩn đoán gần nhất, lưu ý cho bác sĩ.
8. Cho phép mock ChatClient trong test.
