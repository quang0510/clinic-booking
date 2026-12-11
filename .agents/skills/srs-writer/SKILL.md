---
name: srs-writer
description: "Dùng khi cần viết, rà soát hoặc chỉnh sửa tài liệu SRS (đặc tả yêu cầu phần mềm) theo IEEE 29148 cho đề tài Đặt lịch phòng khám. Không dùng cho viết code."
---

# SRS Writer

## Khi nào dùng
- Viết hoặc cập nhật SRS, user story, use case, business rule, acceptance criteria, ma trận truy vết.

## Hướng dẫn
1. Viết bằng tiếng Việt, giữ thuật ngữ kỹ thuật tiếng Anh.
2. Mỗi yêu cầu có mã duy nhất: FR-<MODULE>-<số>, NFR-xx, BR-xx.
3. Mỗi FR gồm: mô tả, actor, ưu tiên MoSCoW, tiền/hậu điều kiện, main/alternative/exception flow, validation, acceptance criteria dạng Given-When-Then (tối thiểu 2).
4. NFR phải có chỉ số đo được (ms, số user, %), cấm từ mơ hồ như "nhanh", "thân thiện".
5. Ghi mọi giả định vào mục Giả định và phụ thuộc.
6. Cuối cùng tự rà soát: không trùng mã, không mâu thuẫn, ma trận truy vết khớp.

## Không được
- Không để "TBD", "tương tự như trên". Không bịa số liệu hoặc trích dẫn pháp luật.
