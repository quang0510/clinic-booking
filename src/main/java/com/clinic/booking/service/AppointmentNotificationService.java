package com.clinic.booking.service;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.NotificationEmailStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.User;
import com.clinic.booking.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentNotificationService {

    public static final String TYPE_APPOINTMENT_CREATED = "APPOINTMENT_CREATED";
    public static final String TYPE_APPOINTMENT_CONFIRMED = "APPOINTMENT_CONFIRMED";
    public static final String TYPE_APPOINTMENT_CANCELLED = "APPOINTMENT_CANCELLED";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationRepository notificationRepository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.mail.from:no-reply@clinic.local}")
    private String fromAddress;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    /**
     * Gửi thông báo In-app & Email xác nhận đã tiếp nhận / xác nhận đặt lịch (FR-BOK-01, FR-NOT-01).
     * Khách walk-in chưa có tài khoản (patient.user == null) được bỏ qua an toàn.
     */
    public void notifyAppointmentCreated(Appointment appointment) {
        if (appointment == null || appointment.getPatient() == null) {
            return;
        }
        User patientUser = appointment.getPatient().getUser();
        if (patientUser == null) {
            return;
        }

        TimeSlot slot = appointment.getTimeSlot();
        String slotDate = slot.getSlotDate().format(DATE_FMT);
        String slotTime = slot.getStartTime().format(TIME_FMT) + " - " + slot.getEndTime().format(TIME_FMT);
        String doctorTitle = appointment.getDoctor().getTitle() != null ? appointment.getDoctor().getTitle().trim() : "";
        String doctorFullName = appointment.getDoctor().getUser().getFullName();
        String doctorDisplay = doctorTitle.isEmpty() ? doctorFullName : doctorTitle + " " + doctorFullName;
        String roomInfo = appointment.getDoctor().getRoomNumber() != null && !appointment.getDoctor().getRoomNumber().isBlank()
                ? appointment.getDoctor().getRoomNumber()
                : "Đang cập nhật";

        boolean confirmed = appointment.getStatus() == AppointmentStatus.CONFIRMED;
        String type = confirmed ? TYPE_APPOINTMENT_CONFIRMED : TYPE_APPOINTMENT_CREATED;
        String title = confirmed
                ? "Lịch khám " + appointment.getAppointmentCode() + " đã được xác nhận"
                : "Đã tiếp nhận yêu cầu đặt lịch " + appointment.getAppointmentCode();

        String statusNote = confirmed
                ? "Lịch khám của bạn đã được Lễ tân xác nhận. Vui lòng đến trước giờ khám 15 phút để làm thủ tục check-in."
                : "Yêu cầu đặt lịch của bạn đang ở trạng thái chờ xác nhận (PENDING). Bạn sẽ nhận thông báo khi phòng khám xác nhận.";

        String message = """
                Xin chào %s,

                Thông tin lịch khám của bạn:
                - Mã lịch hẹn: %s
                - Bác sĩ: %s (%s)
                - Phòng khám: %s
                - Thời gian: %s ngày %s

                %s

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(
                appointment.getPatient().getFullName(),
                appointment.getAppointmentCode(),
                doctorDisplay,
                appointment.getDoctor().getSpecialty().getName(),
                roomInfo,
                slotTime,
                slotDate,
                statusNote
        );

        NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
        Notification notification = Notification.builder()
                .user(patientUser)
                .appointment(appointment)
                .type(type)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(emailStatus)
                .build();
        notificationRepository.save(notification);
    }

    /**
     * Gửi thông báo hủy lịch khám (FR-BOK-03, FR-NOT-01):
     * - Gửi In-app & Email cho Bệnh nhân (nếu có tài khoản).
     * - Gửi In-app cho Bác sĩ phụ trách nếu lịch trước đó đã CONFIRMED.
     */
    public void notifyAppointmentCancelled(
            Appointment appointment,
            AppointmentStatus previousStatus,
            Role actorRole
    ) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
            return;
        }

        TimeSlot slot = appointment.getTimeSlot();
        String slotDate = slot.getSlotDate().format(DATE_FMT);
        String slotTime = slot.getStartTime().format(TIME_FMT) + " - " + slot.getEndTime().format(TIME_FMT);
        String doctorTitle = appointment.getDoctor().getTitle() != null ? appointment.getDoctor().getTitle().trim() : "";
        String doctorFullName = appointment.getDoctor().getUser().getFullName();
        String doctorDisplay = doctorTitle.isEmpty() ? doctorFullName : doctorTitle + " " + doctorFullName;
        String cancelledByLabel = actorRole == Role.RECEPTIONIST ? "Lễ tân phòng khám" : "Bệnh nhân";
        String reason = appointment.getCancelReason() != null ? appointment.getCancelReason() : "Không nêu lý do";

        User patientUser = appointment.getPatient().getUser();
        if (patientUser != null) {
            String title = "Lịch khám " + appointment.getAppointmentCode() + " đã bị hủy";
            String message = """
                    Xin chào %s,

                    Lịch khám của bạn đã được hủy:
                    - Mã lịch hẹn: %s
                    - Bác sĩ: %s (%s)
                    - Thời gian: %s ngày %s
                    - Người thực hiện: %s
                    - Lý do hủy: %s

                    Nếu bạn cần đặt lịch khám mới, vui lòng truy cập hệ thống hoặc liên hệ quầy lễ tân.

                    Trân trọng,
                    Phòng khám Đa khoa CABS
                    """.formatted(
                    appointment.getPatient().getFullName(),
                    appointment.getAppointmentCode(),
                    doctorDisplay,
                    appointment.getDoctor().getSpecialty().getName(),
                    slotTime,
                    slotDate,
                    cancelledByLabel,
                    reason
            );

            NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
            notificationRepository.save(Notification.builder()
                    .user(patientUser)
                    .appointment(appointment)
                    .type(TYPE_APPOINTMENT_CANCELLED)
                    .title(title)
                    .message(message)
                    .isRead(false)
                    .emailStatus(emailStatus)
                    .build());
        }

        User doctorUser = appointment.getDoctor().getUser();
        if (previousStatus == AppointmentStatus.CONFIRMED && doctorUser != null) {
            String doctorNoticeTitle = "Bệnh nhân đã hủy lịch khám " + appointment.getAppointmentCode();
            String doctorNoticeMessage = """
                    Lịch khám %s của bệnh nhân %s vào lúc %s ngày %s đã bị hủy bởi %s.
                    Lý do: %s
                    """.formatted(
                    appointment.getAppointmentCode(),
                    appointment.getPatient().getFullName(),
                    slotTime,
                    slotDate,
                    cancelledByLabel,
                    reason
            );
            notificationRepository.save(Notification.builder()
                    .user(doctorUser)
                    .appointment(appointment)
                    .type(TYPE_APPOINTMENT_CANCELLED)
                    .title(doctorNoticeTitle)
                    .message(doctorNoticeMessage)
                    .isRead(false)
                    .emailStatus(NotificationEmailStatus.SKIPPED)
                    .build());
        }
    }

    private NotificationEmailStatus sendEmailSafe(String toEmail, String subject, String text) {
        if (toEmail == null || toEmail.isBlank()) {
            return NotificationEmailStatus.SKIPPED;
        }
        if (!mailEnabled) {
            log.debug("Email sending disabled (app.mail.enabled=false); skipped booking email for {}", toEmail);
            return NotificationEmailStatus.SKIPPED;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("JavaMailSender bean is unavailable; skipped booking email for {}", toEmail);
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
            log.warn("Failed to send appointment notification email to {}: {}", toEmail, ex.getMessage());
            return NotificationEmailStatus.FAILED;
        }
    }
}
