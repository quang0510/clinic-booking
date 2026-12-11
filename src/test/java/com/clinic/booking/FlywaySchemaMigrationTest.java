package com.clinic.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("h2")
class FlywaySchemaMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void allThirteenTablesExistAfterFlywayMigrations() {
        List<String> expectedTables = List.of(
                "specialties",
                "users",
                "patients",
                "doctors",
                "doctor_schedules",
                "time_slots",
                "doctor_leaves",
                "appointments",
                "medical_records",
                "prescriptions",
                "notifications",
                "ai_audit_logs",
                "system_audit_logs"
        );

        for (String table : expectedTables) {
            Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            assertThat(count)
                    .as("Bảng '%s' phải tồn tại sau Flyway migration", table)
                    .isNotNull();
        }
    }

    @Test
    void seedSampleDataIsLoadedAndPasswordMatches() {
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM specialties", Integer.class)).isEqualTo(8);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(8);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM patients", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM doctors", Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM doctor_schedules", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM time_slots", Integer.class)).isEqualTo(10);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM appointments", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM medical_records", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM prescriptions", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notifications", Integer.class)).isEqualTo(1);

        String adminHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = 'admin@clinic.local'",
                String.class
        );
        assertThat(passwordEncoder.matches("Clinic@123", adminHash)).isTrue();
    }

    @Test
    void timeSlotsUniqueCompositeConstraintPreventsDuplicateSlot() {
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO time_slots (schedule_id, doctor_id, slot_date, start_time, end_time, max_patients, booked_count, status, version)
                VALUES (
                    (SELECT id FROM doctor_schedules WHERE work_date = DATE '2026-12-15' LIMIT 1),
                    (SELECT id FROM doctors WHERE license_number = 'CCHN-HN-00101'),
                    DATE '2026-12-15',
                    TIME '08:00:00',
                    TIME '08:30:00',
                    1, 0, 'AVAILABLE', 0
                )
                """))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
