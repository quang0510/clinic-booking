package com.clinic.booking.security;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import com.clinic.booking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClinicUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    private ClinicUserDetailsService userDetailsService;

    @BeforeEach
    void setUp() {
        userDetailsService = new ClinicUserDetailsService(userRepository);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void loadUserByUsername_mapsEachOfFourRolesToSpringSecurityAuthority(Role role) {
        User user = User.builder()
                .id(100L)
                .email(role.name().toLowerCase() + "@clinic.local")
                .passwordHash("$2a$10$hash")
                .fullName("User " + role.name())
                .phone("0912345678")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();

        when(userRepository.findByEmailIgnoreCase(user.getEmail().toUpperCase()))
                .thenReturn(Optional.of(user));

        UserDetails loaded = userDetailsService.loadUserByUsername(user.getEmail().toUpperCase());

        assertThat(loaded).isInstanceOf(ClinicUserDetails.class);
        assertThat(loaded.getUsername()).isEqualTo(user.getEmail());
        assertThat(loaded.isEnabled()).isTrue();
        assertThat(loaded.isAccountNonLocked()).isTrue();
        assertThat(loaded.isAccountNonExpired()).isTrue();
        assertThat(loaded.isCredentialsNonExpired()).isTrue();
        assertThat(loaded.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_" + role.name());
    }

    @Test
    void loadUserByUsername_reflectsInactiveAndLockedStates() {
        User inactiveUser = User.builder()
                .id(2L)
                .email("inactive@clinic.local")
                .passwordHash("hash")
                .fullName("Inactive")
                .phone("0912345678")
                .role(Role.DOCTOR)
                .status(UserStatus.INACTIVE)
                .build();
        when(userRepository.findByEmailIgnoreCase("inactive@clinic.local"))
                .thenReturn(Optional.of(inactiveUser));

        UserDetails inactiveDetails = userDetailsService.loadUserByUsername("inactive@clinic.local");
        assertThat(inactiveDetails.isEnabled()).isFalse();

        User lockedUser = User.builder()
                .id(3L)
                .email("locked@clinic.local")
                .passwordHash("hash")
                .fullName("Locked")
                .phone("0912345678")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .lockedUntil(LocalDateTime.now(TimeConfig.CLINIC_ZONE).plusMinutes(10))
                .build();
        when(userRepository.findByEmailIgnoreCase("locked@clinic.local"))
                .thenReturn(Optional.of(lockedUser));

        UserDetails lockedDetails = userDetailsService.loadUserByUsername("locked@clinic.local");
        assertThat(lockedDetails.isEnabled()).isTrue();
        assertThat(lockedDetails.isAccountNonLocked()).isFalse();

        User expiredLockUser = User.builder()
                .id(4L)
                .email("unlocked@clinic.local")
                .passwordHash("hash")
                .fullName("Unlocked")
                .phone("0912345678")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .lockedUntil(LocalDateTime.now(TimeConfig.CLINIC_ZONE).minusMinutes(1))
                .build();
        when(userRepository.findByEmailIgnoreCase("unlocked@clinic.local"))
                .thenReturn(Optional.of(expiredLockUser));

        UserDetails unlockedDetails = userDetailsService.loadUserByUsername("unlocked@clinic.local");
        assertThat(unlockedDetails.isAccountNonLocked()).isTrue();
    }

    @Test
    void loadUserByUsername_throwsUsernameNotFoundWhenMissing() {
        when(userRepository.findByEmailIgnoreCase("missing@clinic.local")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("missing@clinic.local"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
