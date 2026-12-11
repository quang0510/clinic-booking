package com.clinic.booking.security;

import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import com.clinic.booking.entity.UserStatus;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = "test-clinic-booking-jwt-secret-key-at-least-32-bytes";

    private JwtService jwtService;
    private User sampleUser;
    private ClinicUserDetails userDetails;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(TEST_SECRET);
        properties.setAccessExpirationMs(1_800_000L);
        properties.setRefreshExpirationMs(604_800_000L);

        jwtService = new JwtService(properties);

        sampleUser = User.builder()
                .id(42L)
                .email("bs.nguyenvanan@clinic.local")
                .passwordHash("$2a$10$dummyhash")
                .fullName("Nguyễn Văn An")
                .phone("0902000001")
                .role(Role.DOCTOR)
                .status(UserStatus.ACTIVE)
                .build();
        userDetails = new ClinicUserDetails(sampleUser);
    }

    @Test
    void shouldGenerateAndValidateAccessTokenWithExpectedClaims() {
        String accessToken = jwtService.generateAccessToken(sampleUser);

        assertThat(accessToken).isNotBlank();
        assertThat(jwtService.extractEmail(accessToken)).isEqualTo("bs.nguyenvanan@clinic.local");
        assertThat(jwtService.extractUserId(accessToken)).isEqualTo(42L);
        assertThat(jwtService.extractRole(accessToken)).isEqualTo(Role.DOCTOR);
        assertThat(jwtService.extractTokenType(accessToken)).isEqualTo(JwtTokenType.ACCESS);
        assertThat(jwtService.extractTokenId(accessToken)).isNotBlank();
        assertThat(jwtService.extractExpiration(accessToken)).isAfter(Instant.now());
        assertThat(jwtService.getAccessExpirationSeconds()).isEqualTo(1800L);

        assertThat(jwtService.isAccessTokenValid(accessToken, userDetails)).isTrue();
        assertThat(jwtService.isRefreshTokenValid(accessToken, userDetails)).isFalse();
    }

    @Test
    void shouldGenerateAndValidateRefreshTokenSeparatelyFromAccessToken() {
        String refreshToken = jwtService.generateRefreshToken(sampleUser);

        assertThat(refreshToken).isNotBlank();
        assertThat(jwtService.extractEmail(refreshToken)).isEqualTo("bs.nguyenvanan@clinic.local");
        assertThat(jwtService.extractTokenType(refreshToken)).isEqualTo(JwtTokenType.REFRESH);
        assertThat(jwtService.getRefreshExpirationSeconds()).isEqualTo(604_800L);

        assertThat(jwtService.isRefreshTokenValid(refreshToken, userDetails)).isTrue();
        assertThat(jwtService.isAccessTokenValid(refreshToken, userDetails)).isFalse();
    }

    @Test
    void shouldRejectExpiredToken() {
        JwtProperties shortLivedProps = new JwtProperties();
        shortLivedProps.setSecret(TEST_SECRET);
        shortLivedProps.setAccessExpirationMs(-1_000L);
        shortLivedProps.setRefreshExpirationMs(604_800_000L);

        JwtService expiredJwtService = new JwtService(shortLivedProps);
        String expiredToken = expiredJwtService.generateAccessToken(sampleUser);

        assertThat(jwtService.isAccessTokenValid(expiredToken, userDetails)).isFalse();
        assertThatThrownBy(() -> jwtService.parseClaims(expiredToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shouldRejectTamperedOrDifferentSecretToken() {
        String validToken = jwtService.generateAccessToken(sampleUser);
        String tamperedToken = validToken.substring(0, validToken.length() - 2) + "xx";

        assertThat(jwtService.isAccessTokenValid(tamperedToken, userDetails)).isFalse();

        JwtProperties otherProps = new JwtProperties();
        otherProps.setSecret("another-completely-different-secret-key-at-least-32-bytes");
        JwtService otherJwtService = new JwtService(otherProps);
        String foreignToken = otherJwtService.generateAccessToken(sampleUser);

        assertThat(jwtService.isAccessTokenValid(foreignToken, userDetails)).isFalse();
    }

    @Test
    void shouldRejectTokenWhenUserEmailDoesNotMatch() {
        String token = jwtService.generateAccessToken(sampleUser);

        User otherUser = User.builder()
                .id(99L)
                .email("patient1@clinic.local")
                .passwordHash("$2a$10$dummyhash")
                .fullName("Nguyễn Minh Khôi")
                .phone("0913000001")
                .role(Role.PATIENT)
                .status(UserStatus.ACTIVE)
                .build();

        assertThat(jwtService.isAccessTokenValid(token, new ClinicUserDetails(otherUser))).isFalse();
    }

    @Test
    void shouldFailFastWhenSecretIsTooShort() {
        JwtProperties weakProps = new JwtProperties();
        weakProps.setSecret("too-short-secret");

        assertThatThrownBy(() -> new JwtService(weakProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
