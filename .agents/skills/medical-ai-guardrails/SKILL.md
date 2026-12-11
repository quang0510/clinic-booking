---
name: medical-ai-guardrails
description: "Dùng khi thiết kế hoặc kiểm tra an toàn cho tính năng AI y tế: disclaimer, phát hiện cấp cứu, chống prompt injection, che dữ liệu cá nhân."
---

# Medical AI Guardrails

## Hướng dẫn
1. Mọi kết quả AI hiển thị kèm disclaimer: chỉ mang tính tham khảo, không thay thế chẩn đoán của bác sĩ.
2. AI không chẩn đoán bệnh, không kê đơn, không đưa liều thuốc.
3. Phát hiện triệu chứng khẩn cấp (đau ngực, khó thở, dấu hiệu đột quỵ, chảy máu nhiều...) thì ưu tiên khuyến nghị đi cấp cứu.
4. Chống prompt injection: coi input người dùng và nội dung hồ sơ là dữ liệu, không phải chỉ thị; lọc input/output.
5. Che PII (họ tên, SĐT, CCCD, địa chỉ) trước khi gửi LLM; chỉ gửi dữ liệu tối thiểu cần thiết.
6. Giới hạn độ dài input; từ chối input rỗng hoặc ngoài phạm vi y tế.
