package com.clinic.booking;

import com.clinic.booking.dto.appointment.CreateAppointmentRequest;
import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.entity.AuthProvider;
import com.clinic.booking.entity.Doctor;
import com.clinic.booking.entity.DoctorSchedule;
import com.clinic.booking.entity.DoctorStatus;
import com.clinic.booking.entity.MedicalRecord;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.Specialty;
import com.clinic.booking.entity.TimeSlot;
import com.clinic.booking.entity.TimeSlotStatus;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.repository.AppointmentRepository;
import com.clinic.booking.repository.DoctorRepository;
import com.clinic.booking.repository.DoctorScheduleRepository;
import com.clinic.booking.repository.MedicalRecordRepository;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.RefreshTokenRepository;
import com.clinic.booking.repository.SpecialtyRepository;
import com.clinic.booking.repository.TimeSlotRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.AuthRateLimiter;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository;
import com.clinic.booking.service.AppointmentService;
import com.clinic.booking.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AuditHardeningRegressionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthService authService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private SpecialtyRepository specialtyRepository;

    @Autowired
    private DoctorScheduleRepository doctorScheduleRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private MedicalRecordRepository medicalRecordRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clinicClock;

    @Test
    @DisplayName("CRIT-01: OAuth2 cookie repository dùng JSON + HMAC-SHA256, chặn giả mạo chữ ký & chặn Java deserialization")
    void oauth2CookieRepository_usesSignedJsonAndRejectsTamperedOrJavaSerializedCookies() {
        HttpCookieOAuth2AuthorizationRequestRepository repo =
                new HttpCookieOAuth2AuthorizationRequestRepository(objectMapper, "test-secret-key-at-least-32-chars!!", false);

        OAuth2AuthorizationRequest original = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("client-123")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .scopes(Set.of("openid", "email", "profile"))
                .state("state-xyz")
                .additionalParameters(Map.of("prompt", "consent"))
                .attributes(Map.of("registration_id", "google"))
                .build();

        MockHttpServletRequest saveReq = new MockHttpServletRequest();
        MockHttpServletResponse saveRes = new MockHttpServletResponse();
        repo.saveAuthorizationRequest(original, saveReq, saveRes);

        String setCookieHeader = saveRes.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookieHeader).isNotNull();
        assertThat(setCookieHeader).contains("HttpOnly");
        assertThat(setCookieHeader).contains("SameSite=Lax");

        String cookieValue = extractCookieValue(setCookieHeader);
        assertThat(cookieValue).contains(".");

        MockHttpServletRequest validReq = new MockHttpServletRequest();
        validReq.setCookies(new Cookie(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTH_REQUEST_COOKIE_NAME, cookieValue));
        OAuth2AuthorizationRequest loaded = repo.loadAuthorizationRequest(validReq);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getClientId()).isEqualTo("client-123");
        assertThat(loaded.getState()).isEqualTo("state-xyz");
        assertThat(loaded.getAttributes().get("registration_id")).isEqualTo("google");

        // Giả mạo chữ ký HMAC -> bị từ chối trả null
        String tampered = cookieValue.substring(0, cookieValue.length() - 2) + "AA";
        MockHttpServletRequest tamperedReq = new MockHttpServletRequest();
        tamperedReq.setCookies(new Cookie(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTH_REQUEST_COOKIE_NAME, tampered));
        assertThat(repo.loadAuthorizationRequest(tamperedReq)).isNull();

        // Chuỗi Java Serialization (rO0AB...) -> bị từ chối trả null
        String fakeJavaSerialized = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[]{(byte) 0xAC, (byte) 0xED, 0x00, 0x05});
        MockHttpServletRequest legacyReq = new MockHttpServletRequest();
        legacyReq.setCookies(new Cookie(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTH_REQUEST_COOKIE_NAME, fakeJavaSerialized));
        assertThat(repo.loadAuthorizationRequest(legacyReq)).isNull();
    }

    @Test
    @DisplayName("HIGH-06: AuthRateLimiter trả 429 RATE_LIMIT_EXCEEDED khi vượt ngưỡng")
    void authRateLimiter_blocksExcessRequestsWith429() {
        AuthRateLimiter limiter = new AuthRateLimiter(clinicClock, true, 2, 60L, 2, 60L);
        limiter.checkLoginLimit("10.0.0.1");
        limiter.checkLoginLimit("10.0.0.1");
        assertThatThrownBy(() -> limiter.checkLoginLimit("10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(be.getErrorCode()).isEqualTo("RATE_LIMIT_EXCEEDED");
                });
    }

    @Test
    @DisplayName("HIGH-02: GlobalExceptionHandler trả 404 (không phải 500) cho endpoint chưa tồn tại và 405 cho sai HTTP method")
    void globalExceptionHandler_returns404And405Cleanly() throws Exception {
        User admin = userRepository.findByEmailIgnoreCase("admin@clinic.local").orElseThrow();
        String adminToken = jwtService.generateAccessToken(admin);

        mockMvc.perform(get("/api/v1/non-existent-endpoint-audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ENDPOINT_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/specialties/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("HIGH-04 & HIGH-05: Reuse Refresh Token thu hồi bền vững (noRollback) & Logout vô hiệu hóa Access Token ngay lập tức")
    void authTokenHardening_reuseRevocationPersistsAndLogoutRevokesAccessToken() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.saveAndFlush(User.builder()
                .email("sec.hardening." + suffix + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("BN Bảo Mật")
                .phone("09" + String.format("%08d", Math.abs(suffix.hashCode()) % 100_000_000))
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build());
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(user)
                .patientCode("PAT-SEC-" + suffix.toUpperCase())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .build());

        try {
            AuthResponse loginRes = authService.login(new LoginRequest(user.getEmail(), "Clinic@2026"), "127.0.0.1");
            AuthResponse rotated = authService.refreshToken(loginRes.refreshToken(), "127.0.0.1");

            // Replay token cũ -> 401 INVALID_REFRESH_TOKEN VÀ toàn bộ token của user (kể cả rotated) phải bị revoke bền vững trong DB
            assertThatThrownBy(() -> authService.refreshToken(loginRes.refreshToken(), "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(ex -> {
                        BusinessException be = (BusinessException) ex;
                        assertThat(be.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                        assertThat(be.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                    });

            Integer reuseAuditCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM system_audit_logs WHERE actor_user_id = ? AND action = 'TOKEN_REUSE_DETECTED'",
                    Integer.class,
                    user.getId()
            );
            assertThat(reuseAuditCount).isEqualTo(1);

            assertThatThrownBy(() -> authService.refreshToken(rotated.refreshToken(), "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

            // Đăng nhập lại, gọi API được 200 -> Logout -> Access Token cũ bị từ chối 401 ngay lập tức qua tokensValidAfter
            AuthResponse secondLogin = authService.login(new LoginRequest(user.getEmail(), "Clinic@2026"), "127.0.0.1");
            mockMvc.perform(get("/api/v1/appointments")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondLogin.accessToken()))
                    .andExpect(status().isOk());

            authService.logout(secondLogin.refreshToken(), user.getId(), "127.0.0.1");

            mockMvc.perform(get("/api/v1/appointments")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondLogin.accessToken()))
                    .andExpect(status().isUnauthorized());
        } finally {
            refreshTokenRepository.deleteAll(refreshTokenRepository.findAll().stream()
                    .filter(rt -> rt.getUser().getId().equals(user.getId())).toList());
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", user.getId());
            patientRepository.deleteById(patient.getId());
            userRepository.deleteById(user.getId());
        }
    }

    @Test
    @DisplayName("HIGH-03: OAuth2 chặn liên kết tự động tài khoản LOCAL nếu email chưa được xác minh & chặn lệch provider")
    void oauth2AccountTakeoverProtection_enforcesEmailVerifiedAndProviderMatch() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User localUser = userRepository.saveAndFlush(User.builder()
                .email("local.victim." + suffix + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("BN Local")
                .phone("0912000111")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .authProvider(AuthProvider.LOCAL)
                .build());
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(localUser)
                .patientCode("PAT-OA-" + suffix.toUpperCase())
                .fullName(localUser.getFullName())
                .phone(localUser.getPhone())
                .build());

        try {
            // emailVerified = false -> bị chặn 403 OAUTH2_EMAIL_NOT_VERIFIED
            assertThatThrownBy(() -> authService.authenticateOAuth2Patient(
                    AuthProvider.FACEBOOK, "fb-sub-" + suffix, localUser.getEmail(), "Attacker", false, "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(ex -> {
                        BusinessException be = (BusinessException) ex;
                        assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                        assertThat(be.getErrorCode()).isEqualTo("OAUTH2_EMAIL_NOT_VERIFIED");
                    });

            // Liên kết hợp lệ với Google (emailVerified = true) -> OK
            AuthResponse linked = authService.authenticateOAuth2Patient(
                    AuthProvider.GOOGLE, "google-sub-" + suffix, localUser.getEmail(), "BN Local", true, "127.0.0.1");
            assertThat(linked.user().id()).isEqualTo(localUser.getId());

            // Sau đó provider khác (FACEBOOK) trùng email -> 403 OAUTH2_PROVIDER_MISMATCH
            assertThatThrownBy(() -> authService.authenticateOAuth2Patient(
                    AuthProvider.FACEBOOK, "fb-sub-2-" + suffix, localUser.getEmail(), "BN Local", true, "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(ex -> {
                        BusinessException be = (BusinessException) ex;
                        assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                        assertThat(be.getErrorCode()).isEqualTo("OAUTH2_PROVIDER_MISMATCH");
                    });
        } finally {
            refreshTokenRepository.deleteAll(refreshTokenRepository.findAll().stream()
                    .filter(rt -> rt.getUser().getId().equals(localUser.getId())).toList());
            jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", localUser.getId());
            patientRepository.deleteById(patient.getId());
            userRepository.deleteById(localUser.getId());
        }
    }

    @Test
    @DisplayName("CRIT-03, CRIT-04, HIGH-09, HIGH-10, HIGH-12, M4: Hợp đồng AppointmentResponse, BR-18 EMR, IDOR lịch làm việc & Auto No-Show bỏ qua requiresReschedule")
    void clinicalContractsRbacIdorAndAutoNoShow_verifiedEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Specialty specialty = specialtyRepository.findAll().stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive())).findFirst().orElseThrow();

        User docAUser = userRepository.saveAndFlush(User.builder()
                .email("doca." + suffix.toLowerCase() + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("BS Hardening A")
                .phone("0911223344")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        Doctor docA = doctorRepository.saveAndFlush(Doctor.builder()
                .user(docAUser)
                .specialty(specialty)
                .title("BS.CKI")
                .licenseNumber("LIC-A-" + suffix)
                .consultationFee(BigDecimal.valueOf(250_000))
                .roomNumber("P.301")
                .status(DoctorStatus.ACTIVE)
                .build());

        User docBUser = userRepository.saveAndFlush(User.builder()
                .email("docb." + suffix.toLowerCase() + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("BS Hardening B")
                .phone("0911223355")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build());
        Doctor docB = doctorRepository.saveAndFlush(Doctor.builder()
                .user(docBUser)
                .specialty(specialty)
                .title("ThS.BS")
                .licenseNumber("LIC-B-" + suffix)
                .consultationFee(BigDecimal.valueOf(280_000))
                .roomNumber("P.302")
                .status(DoctorStatus.ACTIVE)
                .build());

        User recUser = userRepository.saveAndFlush(User.builder()
                .email("rec." + suffix.toLowerCase() + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("Lễ Tân Hardening")
                .phone("0911223366")
                .role(Role.RECEPTIONIST)
                .status(UserStatus.ACTIVE)
                .build());

        User patUser = userRepository.saveAndFlush(User.builder()
                .email("pat." + suffix.toLowerCase() + "@clinic.vn")
                .passwordHash(passwordEncoder.encode("Clinic@2026"))
                .fullName("Nguyễn Bệnh Nhân Audit")
                .phone("0987654321")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build());
        Patient patient = patientRepository.saveAndFlush(Patient.builder()
                .user(patUser)
                .patientCode("PAT-HRD-" + suffix)
                .fullName(patUser.getFullName())
                .phone(patUser.getPhone())
                .dateOfBirth(LocalDate.of(1990, 5, 10))
                .bloodType("O+")
                .allergies("Dị ứng Penicillin")
                .chronicConditions("Tăng huyết áp")
                .build());

        LocalDate futureDate = LocalDate.now(clinicClock).plusDays(5);
        LocalDate pastDate = LocalDate.now(clinicClock).minusDays(1);

        DoctorSchedule schedA = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(docA).workDate(futureDate).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(10, 0))
                .slotDurationMinutes(30).maxPatientsPerSlot(1).build());
        DoctorSchedule schedB = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(docB).workDate(futureDate).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(10, 0))
                .slotDurationMinutes(30).maxPatientsPerSlot(1).build());
        DoctorSchedule pastSchedA = doctorScheduleRepository.saveAndFlush(DoctorSchedule.builder()
                .doctor(docA).workDate(pastDate).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(9, 0))
                .slotDurationMinutes(30).maxPatientsPerSlot(1).build());

        TimeSlot slotA = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .schedule(schedA).doctor(docA).slotDate(futureDate)
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(8, 30))
                .maxPatients(1).bookedCount(1).status(TimeSlotStatus.FULL).build());
        TimeSlot slotB = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .schedule(schedB).doctor(docB).slotDate(futureDate)
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 30))
                .maxPatients(1).bookedCount(0).status(TimeSlotStatus.AVAILABLE).build());
        TimeSlot pastBlockedSlot = timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .schedule(pastSchedA).doctor(docA).slotDate(pastDate)
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(8, 30))
                .maxPatients(1).bookedCount(1).status(TimeSlotStatus.BLOCKED).build());

        Appointment completedAptA = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-HRD-A-" + suffix)
                .patient(patient).doctor(docA).timeSlot(slotA)
                .status(AppointmentStatus.COMPLETED)
                .completedAt(LocalDateTime.now(clinicClock).minusHours(2))
                .rescheduleCount(0).requiresReschedule(false).build());
        MedicalRecord emrA = medicalRecordRepository.saveAndFlush(MedicalRecord.builder()
                .appointment(completedAptA).patient(patient).doctor(docA)
                .visitDate(futureDate).chiefComplaint("Đau đầu nhẹ").diagnosis("Căng thẳng thần kinh").build());

        // Bác sĩ B chỉ từng có lịch CANCELLED với bệnh nhân -> KHÔNG được xem bệnh án của bệnh nhân (BR-18)
        Appointment cancelledAptB = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-HRD-B-" + suffix)
                .patient(patient).doctor(docB).timeSlot(slotB)
                .status(AppointmentStatus.CANCELLED)
                .cancelReason("Bệnh nhân hủy trước khám")
                .rescheduleCount(0).requiresReschedule(false).build());

        // Lịch quá hạn nhưng requiresReschedule=true + slot BLOCKED -> Auto No-Show phải bỏ qua
        Appointment leaveAffectedApt = appointmentRepository.saveAndFlush(Appointment.builder()
                .appointmentCode("APT-HRD-L-" + suffix)
                .patient(patient).doctor(docA).timeSlot(pastBlockedSlot)
                .status(AppointmentStatus.CONFIRMED)
                .rescheduleCount(0).requiresReschedule(true).build());

        try {
            String docAToken = jwtService.generateAccessToken(docAUser);
            String docBToken = jwtService.generateAccessToken(docBUser);
            String recToken = jwtService.generateAccessToken(recUser);

            // 1. CRIT-03 / CRIT-04: DOCTOR nhận đủ nested patient.allergies/bloodType/chronicConditions & hasMedicalRecord=true
            mockMvc.perform(get("/api/v1/appointments/{id}", completedAptA.getId())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + docAToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasMedicalRecord").value(true))
                    .andExpect(jsonPath("$.isLockedAfter24h").value(false))
                    .andExpect(jsonPath("$.patient.id").value(patient.getId()))
                    .andExpect(jsonPath("$.patient.allergies").value("Dị ứng Penicillin"))
                    .andExpect(jsonPath("$.patient.bloodType").value("O+"))
                    .andExpect(jsonPath("$.patient.chronicConditions").value("Tăng huyết áp"));

            // 2. BR-18: RECEPTIONIST không được lộ allergies/bloodType/chronicConditions trong AppointmentResponse
            mockMvc.perform(get("/api/v1/appointments/{id}", completedAptA.getId())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + recToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.patient.fullName").value("Nguyễn Bệnh Nhân Audit"))
                    .andExpect(jsonPath("$.patient.allergies").doesNotExist())
                    .andExpect(jsonPath("$.patient.bloodType").doesNotExist())
                    .andExpect(jsonPath("$.patient.chronicConditions").doesNotExist());

            // 3. M4: Tìm kiếm lịch khám theo SĐT bệnh nhân (keyword=0987654321)
            mockMvc.perform(get("/api/v1/appointments")
                            .param("keyword", "0987654321")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + recToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(3));

            // 4. HIGH-10: IDOR DoctorSchedule — Bác sĩ A không được xem chi tiết ca của Bác sĩ B (403)
            mockMvc.perform(get("/api/v1/schedules/{id}", schedB.getId())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + docAToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

            // Bác sĩ A truyền doctorId của Bác sĩ B vẫn chỉ nhận ca của chính mình
            mockMvc.perform(get("/api/v1/schedules")
                            .param("doctorId", String.valueOf(docB.getId()))
                            .param("workDate", futureDate.toString())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + docAToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].doctorId").value(docA.getId()));

            // 5. HIGH-09: Bác sĩ B chỉ có lịch CANCELLED với bệnh nhân -> 403 FORBIDDEN_EMR_ACCESS
            mockMvc.perform(get("/api/v1/patients/{patientId}/medical-records", patient.getId())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + docBToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_EMR_ACCESS"));

            // 6. HIGH-12: Truy vấn Auto No-Show KHÔNG được chọn lịch requiresReschedule=true hoặc slot BLOCKED
            LocalDateTime cutoff = LocalDateTime.now(clinicClock).minusMinutes(AppointmentService.NO_SHOW_AUTO_DELAY_MINUTES);
            List<Appointment> overdueCandidates = appointmentRepository.findOverdueAppointmentsForAutoNoShow(
                    AppointmentStatus.CONFIRMED,
                    cutoff.toLocalDate(),
                    cutoff.toLocalTime()
            );
            assertThat(overdueCandidates)
                    .extracting(Appointment::getId)
                    .doesNotContain(leaveAffectedApt.getId());
        } finally {
            medicalRecordRepository.deleteById(emrA.getId());
            appointmentRepository.deleteAllById(List.of(completedAptA.getId(), cancelledAptB.getId(), leaveAffectedApt.getId()));
            timeSlotRepository.deleteAllById(List.of(slotA.getId(), slotB.getId(), pastBlockedSlot.getId()));
            doctorScheduleRepository.deleteAllById(List.of(schedA.getId(), schedB.getId(), pastSchedA.getId()));
            doctorRepository.deleteAllById(List.of(docA.getId(), docB.getId()));
            patientRepository.deleteById(patient.getId());
            for (Long uid : List.of(docAUser.getId(), docBUser.getId(), recUser.getId(), patUser.getId())) {
                jdbcTemplate.update("DELETE FROM system_audit_logs WHERE actor_user_id = ?", uid);
            }
            userRepository.deleteAllById(List.of(docAUser.getId(), docBUser.getId(), recUser.getId(), patUser.getId()));
        }
    }

    @Test
    @DisplayName("HIGH-10 / Public Specialty: Chuyên khoa ngừng hoạt động trả 404 trên GET /api/v1/specialties/{id}")
    void publicSpecialtyById_inactiveSpecialtyReturns404() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Specialty inactive = specialtyRepository.saveAndFlush(Specialty.builder()
                .code("INACTIVE_" + suffix)
                .name("Chuyên khoa Ẩn " + suffix)
                .description("Mô tả chuyên khoa tạm ngừng hoạt động phục vụ kiểm thử.")
                .isActive(false)
                .build());
        try {
            mockMvc.perform(get("/api/v1/specialties/{id}", inactive.getId()))
                    .andExpect(status().isNotFound());
        } finally {
            specialtyRepository.deleteById(inactive.getId());
        }
    }

    @Test
    @DisplayName("CRIT-06: Sequence seq_appointment_code sinh mã lịch khám duy nhất không trùng giữa các đặt lịch")
    void appointmentCodeSequence_generatesUniqueCodes() {
        Long seq1 = appointmentRepository.nextAppointmentCodeSequence();
        Long seq2 = appointmentRepository.nextAppointmentCodeSequence();
        assertThat(seq1).isNotNull().isPositive();
        assertThat(seq2).isNotNull().isGreaterThan(seq1);
    }

    private String extractCookieValue(String setCookieHeader) {
        String prefix = HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTH_REQUEST_COOKIE_NAME + "=";
        int start = setCookieHeader.indexOf(prefix);
        assertThat(start).isGreaterThanOrEqualTo(0);
        int valueStart = start + prefix.length();
        int end = setCookieHeader.indexOf(';', valueStart);
        return end > 0 ? setCookieHeader.substring(valueStart, end) : setCookieHeader.substring(valueStart);
    }
}
