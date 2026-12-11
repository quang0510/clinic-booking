---
name: frontend-testing-qa
description: "Dùng khi viết và chạy kiểm thử Frontend (Vitest, React Testing Library, E2E): test form validation, phân quyền route theo 4 vai trò, luồng đặt lịch, xử lý lỗi 409 và ràng buộc an toàn UI AI."
---

# Frontend Testing & QA

## Hướng dẫn
1. Dùng **Vitest + React Testing Library** cho unit/component test; mock API bằng MSW hoặc mock module `src/api/` để test chạy nhanh, không phụ thuộc server thật.
2. Kiểm thử đầy đủ các luồng cốt lõi:
   - Đăng nhập/Đăng ký (`SCR-02`): validation inline, hiển thị lỗi sai mật khẩu, lưu/xóa phiên khi logout.
   - Phân quyền `ProtectedRoute`: đảm bảo `PATIENT` không vào được màn hình `DOCTOR`/`RECEPTIONIST`/`ADMIN` và chuyển hướng đúng.
   - Đặt lịch (`SCR-04`): không chọn được slot `FULL`/`BLOCKED`, khóa nút khi đang submit, xử lý khi API trả `409 Conflict`.
3. Kiểm thử bắt buộc cho an toàn AI trên UI:
   - `SCR-03` luôn render **disclaimer tham khảo** và hiển thị **banner đỏ khẩn cấp** khi `isEmergency = true`.
   - `SCR-03` và `SCR-09` hiển thị fallback thân thiện khi AI timeout/lỗi (không crash trắng trang).
4. Kiểm tra build TypeScript (`tsc --noEmit`) và build production (`npm run build`) không còn lỗi trước khi hoàn thành task.
5. Kiểm tra trực quan trên 2 kích thước màn hình tối thiểu: `1280×720` (desktop) và `375×667` (mobile), đảm bảo không vỡ layout hay tràn ngang.
