package com.clinic.booking.service;

import com.clinic.booking.entity.Appointment;
import com.clinic.booking.entity.AppointmentStatus;
import com.clinic.booking.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Task T20 (F08): Kiểm thử đầy đủ ma trận 7x7 = 49 cặp chuyển trạng thái
 * của AppointmentStateMachine theo BR-14 (SRS mục 8.6).
 */
class AppointmentStateMachineTest {

    private final AppointmentStateMachine stateMachine = new AppointmentStateMachine();

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> EXPECTED_TRANSITIONS = Map.of(
            AppointmentStatus.PENDING, Set.of(
                    AppointmentStatus.CONFIRMED,
                    AppointmentStatus.REJECTED,
                    AppointmentStatus.CANCELLED
            ),
            AppointmentStatus.CONFIRMED, Set.of(
                    AppointmentStatus.CHECKED_IN,
                    AppointmentStatus.CANCELLED,
                    AppointmentStatus.NO_SHOW
            ),
            AppointmentStatus.CHECKED_IN, Set.of(
                    AppointmentStatus.COMPLETED
            ),
            AppointmentStatus.REJECTED, Set.of(),
            AppointmentStatus.CANCELLED, Set.of(),
            AppointmentStatus.NO_SHOW, Set.of(),
            AppointmentStatus.COMPLETED, Set.of()
    );

    @Test
    @DisplayName("BR-14: Kiểm tra toàn bộ 49 cặp (from, to) đều khớp chính xác đặc tả vòng đời lịch khám")
    void allFortyNinePairsMatchBr14Specification() {
        for (AppointmentStatus from : AppointmentStatus.values()) {
            Set<AppointmentStatus> expectedAllowed = EXPECTED_TRANSITIONS.get(from);
            assertThat(stateMachine.allowedTransitions(from))
                    .as("allowedTransitions(%s)", from)
                    .containsExactlyInAnyOrderElementsOf(expectedAllowed);

            for (AppointmentStatus to : AppointmentStatus.values()) {
                boolean expected = expectedAllowed.contains(to);
                assertThat(stateMachine.canTransition(from, to))
                        .as("canTransition(%s -> %s)", from, to)
                        .isEqualTo(expected);

                if (expected) {
                    stateMachine.validateTransition(from, to);
                    stateMachine.validateTransitionOrConflict(from, to);
                } else {
                    assertThatThrownBy(() -> stateMachine.validateTransition(from, to))
                            .isInstanceOf(BusinessException.class)
                            .satisfies(ex -> {
                                BusinessException be = (BusinessException) ex;
                                assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                                assertThat(be.getErrorCode()).isEqualTo("INVALID_STATUS_TRANSITION");
                            });

                    assertThatThrownBy(() -> stateMachine.validateTransitionOrConflict(from, to))
                            .isInstanceOf(BusinessException.class)
                            .satisfies(ex -> {
                                BusinessException be = (BusinessException) ex;
                                assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                                assertThat(be.getErrorCode()).isEqualTo("APPOINTMENT_STATUS_CONFLICT");
                                assertThat(be.getMessage()).contains(from.name());
                            });
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"REJECTED", "CANCELLED", "NO_SHOW", "COMPLETED"})
    @DisplayName("BR-14: Các trạng thái kết thúc (terminal) được nhận diện chính xác")
    void terminalStatesAreIdentifiedCorrectly(AppointmentStatus terminalStatus) {
        assertThat(stateMachine.isTerminal(terminalStatus)).isTrue();
        assertThat(stateMachine.allowedTransitions(terminalStatus)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = {"PENDING", "CONFIRMED", "CHECKED_IN"})
    @DisplayName("BR-14: Các trạng thái đang hoạt động không phải trạng thái kết thúc")
    void activeStatesAreNotTerminal(AppointmentStatus activeStatus) {
        assertThat(stateMachine.isTerminal(activeStatus)).isFalse();
        assertThat(stateMachine.allowedTransitions(activeStatus)).isNotEmpty();
    }

    @Test
    @DisplayName("Xử lý an toàn khi đầu vào null")
    void nullInputsAreHandledSafely() {
        assertThat(stateMachine.canTransition(null, AppointmentStatus.CONFIRMED)).isFalse();
        assertThat(stateMachine.canTransition(AppointmentStatus.PENDING, null)).isFalse();
        assertThat(stateMachine.allowedTransitions(null)).isEmpty();
        assertThat(stateMachine.isTerminal(null)).isFalse();
    }

    @Test
    @DisplayName("transition() và transitionOrConflict() cập nhật trạng thái và trả về trạng thái trước đó")
    void transitionHelpersUpdateAppointmentStatus() {
        Appointment appointment = Appointment.builder()
                .status(AppointmentStatus.PENDING)
                .build();

        AppointmentStatus prev1 = stateMachine.transitionOrConflict(appointment, AppointmentStatus.CONFIRMED);
        assertThat(prev1).isEqualTo(AppointmentStatus.PENDING);
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        AppointmentStatus prev2 = stateMachine.transition(appointment, AppointmentStatus.CHECKED_IN);
        assertThat(prev2).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CHECKED_IN);

        AppointmentStatus prev3 = stateMachine.transition(appointment, AppointmentStatus.COMPLETED);
        assertThat(prev3).isEqualTo(AppointmentStatus.CHECKED_IN);
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
    }
}
