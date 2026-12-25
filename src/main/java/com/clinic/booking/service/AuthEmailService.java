package com.clinic.booking.service;

import com.clinic.booking.entity.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthEmailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.mail.from:no-reply@clinic.local}")
    private String fromAddress;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Async
    public void sendWelcomeEmail(String toEmail, String fullName, String patientCode) {
        String subject = "Chào mừng bạn đến với Hệ thống Đặt lịch Phòng khám (CABS)";
        String body = """
                Xin chào %s,

                Tài khoản bệnh nhân của bạn trên Hệ thống Đặt lịch Phòng khám (CABS) đã được tạo thành công.
                Mã hồ sơ bệnh nhân của bạn là: %s

                Bạn có thể đăng nhập để cập nhật hồ sơ sức khỏe và đặt lịch khám trực tuyến.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(fullName, patientCode);
        sendSafe(toEmail, subject, body, "welcome");
    }

    @Async
    public void sendPasswordResetEmail(String toEmail, String fullName, String rawToken) {
        String resetUrl = frontendBaseUrl + "/auth/reset-password?token=" + rawToken;
        String subject = "Yêu cầu đặt lại mật khẩu — Hệ thống Đặt lịch Phòng khám (CABS)";
        String body = """
                Xin chào %s,

                Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản của bạn.
                Vui lòng mở liên kết dưới đây trong vòng 15 phút (chỉ sử dụng 1 lần):
                %s

                Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email này.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(fullName, resetUrl);
        sendSafe(toEmail, subject, body, "password-reset");
    }

    @Async
    public void sendStaffAccountCreatedEmail(String toEmail, String fullName, Role role, String tempPassword) {
        String subject = "Tài khoản nhân sự CABS đã được tạo";
        String passwordSection = (tempPassword != null && !tempPassword.isBlank())
                ? "Mật khẩu tạm thời của bạn: " + tempPassword + "\nVui lòng đổi mật khẩu ngay sau khi đăng nhập lần đầu.\n"
                : "Vui lòng sử dụng mật khẩu đã được Quản trị viên cấp để đăng nhập.\n";
        String body = """
                Xin chào %s,

                Quản trị viên đã tạo tài khoản nhân sự cho bạn trên Hệ thống Đặt lịch Phòng khám (CABS).
                Vai trò: %s
                Email đăng nhập: %s
                %s
                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(fullName, role.name(), toEmail, passwordSection);
        sendSafe(toEmail, subject, body, "staff-created");
    }

    private void sendSafe(String toEmail, String subject, String text, String emailType) {
        if (!mailEnabled) {
            log.debug("Email sending disabled (app.mail.enabled=false); skipped {} email for {}", emailType, toEmail);
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("JavaMailSender bean is unavailable; skipped {} email for {}", emailType, toEmail);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(text);
            mailSender.send(message);
        } catch (Exception ex) {
            // Không chặn nghiệp vụ chính khi SMTP gặp sự cố
            log.warn("Failed to send {} email to {}: {}", emailType, toEmail, ex.getMessage());
        }
    }
}
