package com.clinic.booking.service;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.Doctor;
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
    public static final String TYPE_APPOINTMENT_REJECTED = "APPOINTMENT_REJECTED";
    public static final String TYPE_APPOINTMENT_CANCELLED = "APPOINTMENT_CANCELLED";
    public static final String TYPE_APPOINTMENT_RESCHEDULED = "APPOINTMENT_RESCHEDULED";
    public static final String TYPE_APPOINTMENT_CHECKED_IN = "APPOINTMENT_CHECKED_IN";
    public static final String TYPE_APPOINTMENT_COMPLETED = "APPOINTMENT_COMPLETED";
    public static final String TYPE_APPOINTMENT_NO_SHOW = "APPOINTMENT_NO_SHOW";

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

    /**
     * Gửi thông báo đổi lịch khám (FR-BOK-04, FR-NOT-01):
     * - Gửi In-app & Email cho Bệnh nhân (nếu có tài khoản).
     * - Gửi In-app cho Bác sĩ cũ (nếu lịch trước đó đã CONFIRMED).
     */
    public void notifyAppointmentRescheduled(
            Appointment appointment,
            TimeSlot oldSlot,
            Doctor oldDoctor,
            AppointmentStatus previousStatus,
            Role actorRole,
            String reason
    ) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null || oldSlot == null) {
            return;
        }

        TimeSlot newSlot = appointment.getTimeSlot();
        String oldDate = oldSlot.getSlotDate().format(DATE_FMT);
        String oldTime = oldSlot.getStartTime().format(TIME_FMT) + " - " + oldSlot.getEndTime().format(TIME_FMT);
        String newDate = newSlot.getSlotDate().format(DATE_FMT);
        String newTime = newSlot.getStartTime().format(TIME_FMT) + " - " + newSlot.getEndTime().format(TIME_FMT);

        String newDoctorTitle = appointment.getDoctor().getTitle() != null ? appointment.getDoctor().getTitle().trim() : "";
        String newDoctorFullName = appointment.getDoctor().getUser().getFullName();
        String newDoctorDisplay = newDoctorTitle.isEmpty() ? newDoctorFullName : newDoctorTitle + " " + newDoctorFullName;
        String roomInfo = appointment.getDoctor().getRoomNumber() != null && !appointment.getDoctor().getRoomNumber().isBlank()
                ? appointment.getDoctor().getRoomNumber()
                : "Đang cập nhật";
        String rescheduledByLabel = actorRole == Role.RECEPTIONIST ? "Lễ tân phòng khám" : "Bệnh nhân";
        String reasonLine = (reason != null && !reason.isBlank()) ? reason.trim() : "Không nêu lý do";
        String statusNote = appointment.getStatus() == AppointmentStatus.CONFIRMED
                ? "Lịch khám của bạn vẫn giữ trạng thái ĐÃ XÁC NHẬN (CONFIRMED). Vui lòng đến trước giờ khám 15 phút."
                : "Lịch khám đã chuyển sang trạng thái CHỜ XÁC NHẬN (PENDING) do thay đổi bác sĩ hoặc đang chờ phòng khám xác nhận.";

        User patientUser = appointment.getPatient().getUser();
        if (patientUser != null) {
            String title = "Lịch khám " + appointment.getAppointmentCode() + " đã được đổi sang khung giờ mới";
            String message = """
                    Xin chào %s,

                    Lịch khám của bạn đã được thay đổi thành công:
                    - Mã lịch hẹn: %s
                    - Thời gian cũ: %s ngày %s
                    - Thời gian mới: %s ngày %s
                    - Bác sĩ mới: %s (%s)
                    - Phòng khám: %s
                    - Người thực hiện: %s
                    - Lý do đổi lịch: %s

                    %s

                    Trân trọng,
                    Phòng khám Đa khoa CABS
                    """.formatted(
                    appointment.getPatient().getFullName(),
                    appointment.getAppointmentCode(),
                    oldTime,
                    oldDate,
                    newTime,
                    newDate,
                    newDoctorDisplay,
                    appointment.getDoctor().getSpecialty().getName(),
                    roomInfo,
                    rescheduledByLabel,
                    reasonLine,
                    statusNote
            );

            NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
            notificationRepository.save(Notification.builder()
                    .user(patientUser)
                    .appointment(appointment)
                    .type(TYPE_APPOINTMENT_RESCHEDULED)
                    .title(title)
                    .message(message)
                    .isRead(false)
                    .emailStatus(emailStatus)
                    .build());
        }

        User oldDoctorUser = oldDoctor != null ? oldDoctor.getUser() : null;
        if (previousStatus == AppointmentStatus.CONFIRMED && oldDoctorUser != null) {
            String doctorNoticeTitle = "Lịch khám " + appointment.getAppointmentCode() + " đã được đổi lịch";
            String doctorNoticeMessage = """
                    Lịch khám %s của bệnh nhân %s từ %s ngày %s đã được %s đổi sang %s ngày %s (Bác sĩ: %s).
                    Lý do: %s
                    """.formatted(
                    appointment.getAppointmentCode(),
                    appointment.getPatient().getFullName(),
                    oldTime,
                    oldDate,
                    rescheduledByLabel,
                    newTime,
                    newDate,
                    newDoctorDisplay,
                    reasonLine
            );
            notificationRepository.save(Notification.builder()
                    .user(oldDoctorUser)
                    .appointment(appointment)
                    .type(TYPE_APPOINTMENT_RESCHEDULED)
                    .title(doctorNoticeTitle)
                    .message(doctorNoticeMessage)
                    .isRead(false)
                    .emailStatus(NotificationEmailStatus.SKIPPED)
                    .build());
        }
    }

    /**
     * Gửi thông báo xác nhận lịch khám (FR-APT-01, FR-NOT-01):
     * Gửi In-app & Email xác nhận cho Bệnh nhân (bỏ qua an toàn nếu khách walk-in chưa có tài khoản).
     */
    public void notifyAppointmentConfirmed(Appointment appointment) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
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

        String title = "Lịch khám " + appointment.getAppointmentCode() + " đã được xác nhận";
        String message = """
                Xin chào %s,

                Lịch khám của bạn đã được phòng khám xác nhận:
                - Mã lịch hẹn: %s
                - Bác sĩ: %s (%s)
                - Phòng khám: %s
                - Thời gian: %s ngày %s

                Vui lòng đến phòng khám trước giờ hẹn 15 phút và xuất trình mã lịch hẹn tại quầy lễ tân để làm thủ tục check-in.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(
                appointment.getPatient().getFullName(),
                appointment.getAppointmentCode(),
                doctorDisplay,
                appointment.getDoctor().getSpecialty().getName(),
                roomInfo,
                slotTime,
                slotDate
        );

        NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
        notificationRepository.save(Notification.builder()
                .user(patientUser)
                .appointment(appointment)
                .type(TYPE_APPOINTMENT_CONFIRMED)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(emailStatus)
                .build());
    }

    /**
     * Gửi thông báo từ chối lịch khám kèm lý do (FR-APT-01 A1, FR-NOT-01):
     * Gửi In-app & Email cho Bệnh nhân (bỏ qua an toàn nếu khách walk-in chưa có tài khoản).
     */
    public void notifyAppointmentRejected(Appointment appointment) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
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
        String reason = appointment.getRejectReason() != null ? appointment.getRejectReason() : "Không nêu lý do";

        String title = "Lịch khám " + appointment.getAppointmentCode() + " không được xác nhận";
        String message = """
                Xin chào %s,

                Rất tiếc, yêu cầu đặt lịch khám của bạn đã bị từ chối:
                - Mã lịch hẹn: %s
                - Bác sĩ: %s (%s)
                - Thời gian: %s ngày %s
                - Lý do từ chối: %s

                Bạn vui lòng đặt lại lịch khám khác phù hợp hoặc liên hệ quầy lễ tân để được hỗ trợ.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(
                appointment.getPatient().getFullName(),
                appointment.getAppointmentCode(),
                doctorDisplay,
                appointment.getDoctor().getSpecialty().getName(),
                slotTime,
                slotDate,
                reason
        );

        NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
        notificationRepository.save(Notification.builder()
                .user(patientUser)
                .appointment(appointment)
                .type(TYPE_APPOINTMENT_REJECTED)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(emailStatus)
                .build());
    }

    /**
     * Gửi thông báo In-app cho Bác sĩ khi bệnh nhân đã Check-in vào hàng chờ (FR-APT-02).
     */
    public void notifyAppointmentCheckedIn(Appointment appointment, boolean lateOverride) {
        if (appointment == null || appointment.getDoctor() == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
            return;
        }
        User doctorUser = appointment.getDoctor().getUser();
        if (doctorUser == null) {
            return;
        }

        TimeSlot slot = appointment.getTimeSlot();
        String slotTime = slot.getStartTime().format(TIME_FMT) + " - " + slot.getEndTime().format(TIME_FMT);
        String queueLabel = appointment.getQueueNumber() != null ? "STT #" + appointment.getQueueNumber() : "Đã xếp hàng";
        String lateSuffix = lateOverride ? " (check-in trễ)" : "";

        String title = "Bệnh nhân " + appointment.getPatient().getFullName() + " đã Check-in (" + queueLabel + ")";
        String message = """
                Bệnh nhân %s (mã lịch %s) đã hoàn tất check-in%s cho khung giờ %s.
                - Số thứ tự trong ca: %s
                - Phòng khám: %s
                """.formatted(
                appointment.getPatient().getFullName(),
                appointment.getAppointmentCode(),
                lateSuffix,
                slotTime,
                queueLabel,
                appointment.getDoctor().getRoomNumber() != null ? appointment.getDoctor().getRoomNumber() : "Đang cập nhật"
        );

        notificationRepository.save(Notification.builder()
                .user(doctorUser)
                .appointment(appointment)
                .type(TYPE_APPOINTMENT_CHECKED_IN)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(NotificationEmailStatus.SKIPPED)
                .build());
    }

    /**
     * Gửi thông báo hoàn thành buổi khám cho Bệnh nhân để xem hồ sơ bệnh án (FR-APT-03 AC-1).
     */
    public void notifyAppointmentCompleted(Appointment appointment) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
            return;
        }
        User patientUser = appointment.getPatient().getUser();
        if (patientUser == null) {
            return;
        }

        TimeSlot slot = appointment.getTimeSlot();
        String slotDate = slot.getSlotDate().format(DATE_FMT);
        String doctorTitle = appointment.getDoctor().getTitle() != null ? appointment.getDoctor().getTitle().trim() : "";
        String doctorFullName = appointment.getDoctor().getUser().getFullName();
        String doctorDisplay = doctorTitle.isEmpty() ? doctorFullName : doctorTitle + " " + doctorFullName;

        String title = "Buổi khám " + appointment.getAppointmentCode() + " đã hoàn thành";
        String message = """
                Xin chào %s,

                Buổi khám ngày %s với %s (%s) đã hoàn thành.
                Bạn có thể đăng nhập hệ thống để xem hồ sơ bệnh án và đơn thuốc (nếu có) của lần khám này.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(
                appointment.getPatient().getFullName(),
                slotDate,
                doctorDisplay,
                appointment.getDoctor().getSpecialty().getName()
        );

        NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
        notificationRepository.save(Notification.builder()
                .user(patientUser)
                .appointment(appointment)
                .type(TYPE_APPOINTMENT_COMPLETED)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(emailStatus)
                .build());
    }

    /**
     * Gửi thông báo đánh dấu vắng mặt NO_SHOW cho Bệnh nhân (FR-APT-03, BR-16).
     */
    public void notifyAppointmentNoShow(Appointment appointment, boolean autoMarked) {
        if (appointment == null || appointment.getPatient() == null || appointment.getTimeSlot() == null) {
            return;
        }
        User patientUser = appointment.getPatient().getUser();
        if (patientUser == null) {
            return;
        }

        TimeSlot slot = appointment.getTimeSlot();
        String slotDate = slot.getSlotDate().format(DATE_FMT);
        String slotTime = slot.getStartTime().format(TIME_FMT) + " - " + slot.getEndTime().format(TIME_FMT);
        String sourceNote = autoMarked
                ? "Hệ thống tự động ghi nhận vắng mặt do quá 30 phút kể từ giờ hẹn mà chưa check-in."
                : "Lễ tân đã ghi nhận vắng mặt do quá thời gian check-in quy định.";

        String title = "Lịch khám " + appointment.getAppointmentCode() + " được ghi nhận vắng mặt (NO_SHOW)";
        String message = """
                Xin chào %s,

                Lịch khám %s vào lúc %s ngày %s đã được chuyển sang trạng thái vắng mặt (NO_SHOW).
                %s

                Nếu bạn vẫn có nhu cầu thăm khám, vui lòng đặt lịch hẹn mới trên hệ thống.

                Trân trọng,
                Phòng khám Đa khoa CABS
                """.formatted(
                appointment.getPatient().getFullName(),
                appointment.getAppointmentCode(),
                slotTime,
                slotDate,
                sourceNote
        );

        NotificationEmailStatus emailStatus = sendEmailSafe(patientUser.getEmail(), title, message);
        notificationRepository.save(Notification.builder()
                .user(patientUser)
                .appointment(appointment)
                .type(TYPE_APPOINTMENT_NO_SHOW)
                .title(title)
                .message(message)
                .isRead(false)
                .emailStatus(emailStatus)
                .build());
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
