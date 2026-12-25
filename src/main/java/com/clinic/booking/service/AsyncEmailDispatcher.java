package com.clinic.booking.service;

import com.clinic.booking.entity.NotificationEmailStatus;
import com.clinic.booking.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gửi email thông báo bất đồng bộ (@Async) sau khi giao dịch CSDL đã commit,
 * tránh giữ kết nối HikariCP / khóa hàng DB và tránh gửi email giả khi rollback (FR-NOT-01, NFR-01, NFR-09).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AsyncEmailDispatcher {

    private final NotificationRepository notificationRepository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.mail.from:no-reply@clinic.local}")
    private String fromAddress;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sendAndUpdateNotificationStatus(Long notificationId, String toEmail, String subject, String text) {
        NotificationEmailStatus status = sendEmailNow(toEmail, subject, text);
        if (notificationId != null) {
            notificationRepository.findById(notificationId).ifPresent(notification -> {
                notification.setEmailStatus(status);
                notificationRepository.save(notification);
            });
        }
    }

    public NotificationEmailStatus sendEmailNow(String toEmail, String subject, String text) {
        if (toEmail == null || toEmail.isBlank()) {
            return NotificationEmailStatus.SKIPPED;
        }
        if (!mailEnabled) {
            log.debug("Email sending disabled (app.mail.enabled=false); skipped email for {}", toEmail);
            return NotificationEmailStatus.SKIPPED;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("JavaMailSender bean is unavailable; skipped email for {}", toEmail);
            return NotificationEmailStatus.SKIPPED;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(text);
            mailSender.send(message);
            return NotificationEmailStatus.SENT;
        } catch (Exception ex) {
            log.warn("Failed to send notification email to {}: {}", toEmail, ex.getMessage());
            return NotificationEmailStatus.FAILED;
        }
    }
}
