package com.clinic.booking.service;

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

    @Async
    public void sendWelcomeEmail(String toEmail, String fullName, String patientCode) {
        if (!mailEnabled) {
            log.debug("Email sending disabled (app.mail.enabled=false); skipped welcome email for {}", toEmail);
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("JavaMailSender bean is unavailable; skipped welcome email for {}", toEmail);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Chào mừng bạn đến với Hệ thống Đặt lịch Phòng khám (CABS)");
            message.setText("""
                    Xin chào %s,

                    Tài khoản bệnh nhân của bạn trên Hệ thống Đặt lịch Phòng khám (CABS) đã được tạo thành công.
                    Mã hồ sơ bệnh nhân của bạn là: %s

                    Bạn có thể đăng nhập để cập nhật hồ sơ sức khỏe và đặt lịch khám trực tuyến.

                    Trân trọng,
                    Phòng khám Đa khoa CABS
                    """.formatted(fullName, patientCode));
            mailSender.send(message);
        } catch (Exception ex) {
            // FR-AUTH-01 E3: Email failure must never block registration
            log.warn("Failed to send welcome email to {}: {}", toEmail, ex.getMessage());
        }
    }
}
