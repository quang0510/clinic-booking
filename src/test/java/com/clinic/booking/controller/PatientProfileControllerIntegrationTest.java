package com.clinic.booking.controller;

import com.clinic.booking.dto.patient.UpdatePatientProfileRequest;
import com.clinic.booking.entity.Gender;
import com.clinic.booking.entity.Patient;
import com.clinic.booking.entity.User;
import com.clinic.booking.repository.PatientRepository;
import com.clinic.booking.repository.UserRepository;
import com.clinic.booking.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PatientProfileControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String originalFullName;
    private String originalPhone;
    private LocalDate originalDob;
    private Gender originalGender;
    private String originalAddress;
    private String originalBloodType;
    private String originalAllergies;
    private String originalChronicConditions;
    private String originalEmergencyName;
    private String originalEmergencyPhone;

    @BeforeEach
    void captureSeedPatient1State() {
        User user = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        Patient patient = patientRepository.findByUserId(user.getId()).orElseThrow();
        originalFullName = patient.getFullName();
        originalPhone = patient.getPhone();
        originalDob = patient.getDateOfBirth();
        originalGender = patient.getGender();
        originalAddress = patient.getAddress();
        originalBloodType = patient.getBloodType();
        originalAllergies = patient.getAllergies();
        originalChronicConditions = patient.getChronicConditions();
        originalEmergencyName = patient.getEmergencyContactName();
        originalEmergencyPhone = patient.getEmergencyContactPhone();
    }

    @AfterEach
    void restoreSeedPatient1State() {
        jdbcTemplate.update("DELETE FROM system_audit_logs WHERE action = 'UPDATE_PATIENT_PROFILE'");
        User user = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        user.setFullName(originalFullName);
        user.setPhone(originalPhone);
        userRepository.save(user);

        Patient patient = patientRepository.findByUserId(user.getId()).orElseThrow();
        patient.setFullName(originalFullName);
        patient.setPhone(originalPhone);
        patient.setDateOfBirth(originalDob);
        patient.setGender(originalGender);
        patient.setAddress(originalAddress);
        patient.setBloodType(originalBloodType);
        patient.setAllergies(originalAllergies);
        patient.setChronicConditions(originalChronicConditions);
        patient.setEmergencyContactName(originalEmergencyName);
        patient.setEmergencyContactPhone(originalEmergencyPhone);
        patientRepository.save(patient);
    }

    @Test
    void getMyProfile_asPatient_returnsOwnProfileOnly() throws Exception {
        String patient1Token = accessTokenFor("patient1@clinic.local");

        mockMvc.perform(get("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientCode").value("PAT-20261201-0001"))
                .andExpect(jsonPath("$.email").value("patient1@clinic.local"))
                .andExpect(jsonPath("$.fullName").value("Nguyễn Minh Khôi"))
                .andExpect(jsonPath("$.bloodType").value("O+"))
                .andExpect(jsonPath("$.allergies").value("Dị ứng Penicillin (phát ban), dị ứng hải sản vỏ cứng"));
    }

    @Test
    void updateMyProfile_validPayload_persistsToPatientsAndSyncsUsers_AC1_TC03() throws Exception {
        String patient1Token = accessTokenFor("patient1@clinic.local");

        UpdatePatientProfileRequest request = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi (Đã cập nhật)",
                "0913000111",
                LocalDate.of(1988, 5, 14),
                Gender.MALE,
                "88 Nguyễn Trãi, Thanh Xuân, Hà Nội",
                "AB+",
                "Dị ứng Penicillin",
                "Tăng huyết áp độ 1, rối loạn mỡ máu",
                "Nguyễn Thị Lan Anh",
                "0913000222"
        );

        mockMvc.perform(put("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientCode").value("PAT-20261201-0001"))
                .andExpect(jsonPath("$.fullName").value("Nguyễn Minh Khôi (Đã cập nhật)"))
                .andExpect(jsonPath("$.phone").value("0913000111"))
                .andExpect(jsonPath("$.bloodType").value("AB+"))
                .andExpect(jsonPath("$.allergies").value("Dị ứng Penicillin"))
                .andExpect(jsonPath("$.chronicConditions").value("Tăng huyết áp độ 1, rối loạn mỡ máu"))
                .andExpect(jsonPath("$.emergencyContactName").value("Nguyễn Thị Lan Anh"))
                .andExpect(jsonPath("$.emergencyContactPhone").value("0913000222"));

        // Tải lại hồ sơ qua GET xác nhận đã lưu bền vững vào CSDL (FR-PAT-01 AC-1)
        mockMvc.perform(get("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies").value("Dị ứng Penicillin"))
                .andExpect(jsonPath("$.bloodType").value("AB+"));

        // Xác nhận bảng users đã được đồng bộ full_name & phone (FR-PAT-01 Hậu điều kiện)
        User updatedUser = userRepository.findByEmailIgnoreCase("patient1@clinic.local").orElseThrow();
        assertThat(updatedUser.getFullName()).isEqualTo("Nguyễn Minh Khôi (Đã cập nhật)");
        assertThat(updatedUser.getPhone()).isEqualTo("0913000111");

        // Xác nhận hồ sơ bệnh nhân khác (patient2) không bị ảnh hưởng
        User patient2User = userRepository.findByEmailIgnoreCase("patient2@clinic.local").orElseThrow();
        Patient patient2 = patientRepository.findByUserId(patient2User.getId()).orElseThrow();
        assertThat(patient2.getFullName()).isEqualTo("Trần Ngọc Linh");
        assertThat(patient2.getBloodType()).isEqualTo("A+");

        // Xác nhận đã ghi system_audit_logs
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_audit_logs WHERE action = 'UPDATE_PATIENT_PROFILE'",
                Integer.class
        );
        assertThat(auditCount).isEqualTo(1);
    }

    @Test
    void updateMyProfile_futureDateOfBirth_returns400_AC2() throws Exception {
        String patient1Token = accessTokenFor("patient1@clinic.local");

        UpdatePatientProfileRequest request = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi",
                "0913000001",
                LocalDate.of(2030, 1, 1),
                Gender.MALE,
                "Hà Nội",
                "O+",
                "Không",
                "Không",
                "Nguyễn Thị Lan",
                "0913000099"
        );

        mockMvc.perform(put("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_DATE_OF_BIRTH"))
                .andExpect(jsonPath("$.message").value("Ngày sinh phải nhỏ hơn ngày hiện tại."));
    }

    @Test
    void updateMyProfile_invalidPhoneAndBloodType_returns400ValidationError_E2() throws Exception {
        String patient1Token = accessTokenFor("patient1@clinic.local");

        UpdatePatientProfileRequest request = new UpdatePatientProfileRequest(
                "Nguyễn Minh Khôi",
                "12345",
                LocalDate.of(1988, 5, 14),
                Gender.MALE,
                "Hà Nội",
                "XYZ",
                null,
                null,
                null,
                "invalid-phone"
        );

        mockMvc.perform(put("/api/v1/patients/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    @Test
    void accessControl_blocksUnauthenticatedAndNonPatientRoles() throws Exception {
        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/v1/patients/me"))
                .andExpect(status().isUnauthorized());

        // DOCTOR, RECEPTIONIST, ADMIN -> 403 Forbidden
        for (String staffEmail : new String[]{
                "bs.nguyenvanan@clinic.local",
                "reception@clinic.local",
                "admin@clinic.local"
        }) {
            String token = accessTokenFor(staffEmail);
            mockMvc.perform(get("/api/v1/patients/me")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }
    }

    private String accessTokenFor(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return jwtService.generateAccessToken(user);
    }
}
