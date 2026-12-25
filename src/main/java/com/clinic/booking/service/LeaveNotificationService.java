package com.clinic.booking.service;

import com.clinic.booking.dto.leave.AffectedAppointmentAction;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorLeave;
import com.clinic.booking.entity.LeaveType;
import com.clinic.booking.entity.Notification;
import com.clinic.booking.entity.NotificationEmailStatus;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.NotificationRepository;
import com.clinic.booking.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LeaveNotificationService {

    public static final String TYPE_DOCTOR_LEAVE_AFFECTED = "DOCTOR_LEAVE_AFFECTED";
    public static final String TYPE_DOCTOR_LEAVE_RECEPTION_ALERT = "DOCTOR_LEAVE_RECEPTION_ALERT";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AsyncEmailDispatcher asyncEmailDispatcher;

    @Value("${app.mail.from:no-reply@clinic.local}")
    private String fromAddress;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    public LeaveNotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            ObjectProvider<JavaMailSender> mailSenderProvider
    ) {
        this(notificationRepository, userRepository, mailSenderProvider, null);
    }

    @Autowired
    public LeaveNotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            AsyncEmailDispatcher asyncEmailDispatcher
    ) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.mailSenderProvider = mailSenderProvider;
        this.asyncEmailDispatcher = asyncEmailDispatcher;
    }

    /**
     * Gửi thông báo In-app & Email theo BR-13 cho từng bệnh nhân có lịch bị ảnh hưởng
     * và toàn bộ Lễ tân đang hoạt động.
     * Nếu không có lịch hẹn nào bị ảnh hưởng (FR-SCH-02 A1) thì không gửi thông báo.
     */
    public void notifyAffectedAppointments(
            DoctorLeave leave,
            List<Appointment> affectedAppointments,
            AffectedAppointmentAction action
    ) {
        if (affectedAppointments == null || affectedAppointments.isEmpty()) {
            return;
        }

        String doctorDisplayName = formatDoctorDisplayName(leave.getDoctor());
        String leaveLabel = leave.getLeaveType() == LeaveType.EMERGENCY ? "nghỉ đột xuất" : "nghỉ phép";
        boolean cancelled = action == AffectedAppointmentAction.CANCEL_APPOINTMENTS;
        boolean deferAsync = asyncEmailDispatcher != null
                && TransactionSynchronizationManager.isActualTransactionActive();

        List<Notification> notificationsToSave = new ArrayList<>();
        List<PendingEmailTask> pendingEmailTasks = new ArrayList<>();

        for (Appointment appointment : affectedAppointments) {
            User patientUser = appointment.getPatient().getUser();
            if (patientUser == null) {
                continue;
            }
            TimeSlot slot = appointment.getTimeSlot();
            String slotTime = slot.getStartTime().format(TIME_FMT) + " - " + slot.getEndTime().format(TIME_FMT);
            String slotDate = slot.getSlotDate().format(DATE_FMT);

            String title = cancelled
                    ? "Lịch khám " + appointment.getAppointmentCode() + " đã bị hủy do bác sĩ " + leaveLabel
                    : "Cần đổi lịch khám " + appointment.getAppointmentCode() + " do bác sĩ " + leaveLabel;

            String actionGuidance = cancelled
                    ? "Lịch hẹn đã được hủy tự động do bác sĩ " + leaveLabel + ". Vui lòng đặt lại lịch khám mới hoặc liên hệ Lễ tân để được hỗ trợ."
                    : "Lịch hẹn của bạn đã được đánh dấu cần đổi lịch. Vui lòng đổi sang khung giờ/bác sĩ khác hoặc liên hệ Lễ tân để được hỗ trợ sớm nhất.";

            String message = """
                    Xin chào %s,

                    %s có lịch %s (%s) từ %s đến %s (Lý do: %s), ảnh hưởng đến lịch khám %s vào %s ngày %s.
                    %s

                    Trân trọng,
                    Phòng khám Đa khoa CABS
                    """.formatted(
                    appointment.getPatient().getFullName(),
                    doctorDisplayName,
                    leaveLabel,
                    leave.getLeaveType().name(),
                    leave.getStartDateTime().format(DATETIME_FMT),
                    leave.getEndDateTime().format(DATETIME_FMT),
                    leave.getReason(),
                    appointment.getAppointmentCode(),
                    slotTime,
                    slotDate,
                    actionGuidance
            );

            NotificationEmailStatus emailStatus = deferAsync
                    ? initialAsyncStatus(patientUser.getEmail())
                    : sendEmailSafe(patientUser.getEmail(), title, message);

            Notification notification = Notification.builder()
                    .user(patientUser)
                    .appointment(appointment)
                    .type(TYPE_DOCTOR_LEAVE_AFFECTED)
                    .title(title)
                    .message(message)
                    .isRead(false)
                    .emailStatus(emailStatus)
                    .build();
            notificationsToSave.add(notification);
            if (deferAsync && emailStatus == NotificationEmailStatus.PENDING) {
                pendingEmailTasks.add(new PendingEmailTask(notification, patientUser.getEmail(), title, message));
            }
        }

        List<User> activeReceptionists = userRepository.findByRoleAndStatus(Role.RECEPTIONIST, UserStatus.ACTIVE);
        if (!activeReceptionists.isEmpty()) {
            String codesSummary = affectedAppointments.stream()
                    .map(Appointment::getAppointmentCode)
                    .collect(Collectors.joining(", "));
            String title = "Cảnh báo BR-13: " + affectedAppointments.size() + " lịch hẹn cần xử lý do bác sĩ " + leaveLabel;
            String message = """
                    %s có lịch %s (%s) từ %s đến %s (Lý do: %s).
                    Số lịch hẹn bị ảnh hưởng: %d (%s).
                    Trạng thái xử lý: %s. Vui lòng liên hệ bệnh nhân để hỗ trợ đổi lịch hoặc hủy lịch kịp thời.
                    """.formatted(
                    doctorDisplayName,
                    leaveLabel,
                    leave.getLeaveType().name(),
                    leave.getStartDateTime().format(DATETIME_FMT),
                    leave.getEndDateTime().format(DATETIME_FMT),
                    leave.getReason(),
                    affectedAppointments.size(),
                    codesSummary,
                    cancelled ? "Đã hủy tự động" : "Đã gắn cờ cần đổi lịch (requires_reschedule = true)"
            );
            Appointment primaryAppointment = affectedAppointments.get(0);
            for (User receptionist : activeReceptionists) {
                NotificationEmailStatus emailStatus = deferAsync
                        ? initialAsyncStatus(receptionist.getEmail())
                        : sendEmailSafe(receptionist.getEmail(), title, message);

                Notification notification = Notification.builder()
                        .user(receptionist)
                        .appointment(primaryAppointment)
                        .type(TYPE_DOCTOR_LEAVE_RECEPTION_ALERT)
                        .title(title)
                        .message(message)
                        .isRead(false)
                        .emailStatus(emailStatus)
                        .build();
                notificationsToSave.add(notification);
                if (deferAsync && emailStatus == NotificationEmailStatus.PENDING) {
                    pendingEmailTasks.add(new PendingEmailTask(notification, receptionist.getEmail(), title, message));
                }
            }
        }

        if (!notificationsToSave.isEmpty()) {
            notificationRepository.saveAll(notificationsToSave);
            if (deferAsync && !pendingEmailTasks.isEmpty()) {
                List<PendingEmailTask> snapshot = List.copyOf(pendingEmailTasks);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        for (PendingEmailTask task : snapshot) {
                            asyncEmailDispatcher.sendAndUpdateNotificationStatus(
                                    task.notification().getId(),
                                    task.email(),
                                    task.subject(),
                                    task.body()
                            );
                        }
                    }
                });
            }
        }
    }

    private NotificationEmailStatus initialAsyncStatus(String toEmail) {
        if (toEmail == null || toEmail.isBlank() || !mailEnabled || mailSenderProvider.getIfAvailable() == null) {
            return NotificationEmailStatus.SKIPPED;
        }
        return NotificationEmailStatus.PENDING;
    }

    private String formatDoctorDisplayName(Doctor doctor) {
        String fullName = doctor.getUser().getFullName();
        if (doctor.getTitle() == null || doctor.getTitle().isBlank()) {
            return fullName;
        }
        return doctor.getTitle().trim() + " " + fullName;
    }

    private NotificationEmailStatus sendEmailSafe(String toEmail, String subject, String text) {
        if (toEmail == null || toEmail.isBlank()) {
            return NotificationEmailStatus.SKIPPED;
        }
        if (!mailEnabled) {
            log.debug("Email sending disabled (app.mail.enabled=false); skipped doctor-leave email for {}", toEmail);
            return NotificationEmailStatus.SKIPPED;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("JavaMailSender bean is unavailable; skipped doctor-leave email for {}", toEmail);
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
            log.warn("Failed to send doctor-leave notification email to {}: {}", toEmail, ex.getMessage());
            return NotificationEmailStatus.FAILED;
        }
    }

    private record PendingEmailTask(Notification notification, String email, String subject, String body) {
    }
}
