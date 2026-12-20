package com.clinic.booking.controller;

import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.dto.auth.ChangePasswordRequest;
import com.clinic.booking.dto.auth.ForgotPasswordRequest;
import com.clinic.booking.dto.auth.LoginRequest;
import com.clinic.booking.dto.auth.LogoutRequest;
import com.clinic.booking.dto.auth.MessageResponse;
import com.clinic.booking.dto.auth.OAuth2ProviderInfo;
import com.clinic.booking.dto.auth.RefreshTokenRequest;
import com.clinic.booking.dto.auth.RegisterRequest;
import com.clinic.booking.dto.auth.RegisterResponse;
import com.clinic.booking.dto.auth.ResetPasswordRequest;
import com.clinic.booking.security.ClinicUserDetails;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Đăng ký bệnh nhân, đăng nhập, làm mới token và đăng xuất (FR-AUTH-01..03)")
public class AuthController {

    public static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final AuthService authService;
    private final JwtService jwtService;

    @Value("${app.jwt.cookie-secure:false}")
    private boolean cookieSecure;

    @Value("${spring.security.oauth2.client.registration.google.client-id:}")
    private String googleClientId;

    @Value("${spring.security.oauth2.client.registration.facebook.client-id:}")
    private String facebookClientId;

    @GetMapping("/oauth2/providers")
    @Operation(summary = "Danh sách nhà cung cấp đăng nhập bên thứ ba (Google, Facebook)")
    public ResponseEntity<List<OAuth2ProviderInfo>> getOAuth2Providers() {
        return ResponseEntity.ok(List.of(
                new OAuth2ProviderInfo(
                        "google",
                        "Google",
                        isConfiguredClientId(googleClientId),
                        "/oauth2/authorization/google"
                ),
                new OAuth2ProviderInfo(
                        "facebook",
                        "Facebook",
                        isConfiguredClientId(facebookClientId),
                        "/oauth2/authorization/facebook"
                )
        ));
    }

    private boolean isConfiguredClientId(String clientId) {
        return clientId != null && !clientId.isBlank() && !clientId.startsWith("placeholder-");
    }

    @PostMapping("/register")
    @Operation(summary = "Đăng ký tài khoản bệnh nhân mới (FR-AUTH-01)")
    public ResponseEntity<RegisterResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        RegisterResponse response = authService.register(request, extractClientIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập và cấp JWT Access/Refresh Token (FR-AUTH-02)")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        AuthResponse response = authService.login(request, extractClientIp(httpRequest));
        ResponseCookie cookie = buildRefreshCookie(response.refreshToken(), jwtService.getRefreshExpirationSeconds());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(response);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Làm mới Access Token bằng Refresh Token (FR-AUTH-02 A1)")
    public ResponseEntity<AuthResponse> refresh(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(name = REFRESH_TOKEN_COOKIE_NAME, required = false) String refreshTokenCookie,
            HttpServletRequest httpRequest
    ) {
        String rawRefreshToken = resolveRefreshToken(
                request != null ? request.refreshToken() : null,
                refreshTokenCookie
        );
        AuthResponse response = authService.refreshToken(rawRefreshToken, extractClientIp(httpRequest));
        ResponseCookie cookie = buildRefreshCookie(response.refreshToken(), jwtService.getRefreshExpirationSeconds());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(response);
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất và thu hồi Refresh Token (FR-AUTH-03)")
    public ResponseEntity<Void> logout(
            @RequestBody(required = false) LogoutRequest request,
            @CookieValue(name = REFRESH_TOKEN_COOKIE_NAME, required = false) String refreshTokenCookie,
            @AuthenticationPrincipal ClinicUserDetails userDetails,
            HttpServletRequest httpRequest
    ) {
        String rawRefreshToken = resolveRefreshToken(
                request != null ? request.refreshToken() : null,
                refreshTokenCookie
        );
        Long authenticatedUserId = userDetails != null ? userDetails.getId() : null;
        authService.logout(rawRefreshToken, authenticatedUserId, extractClientIp(httpRequest));

        ResponseCookie clearedCookie = buildRefreshCookie("", 0);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearedCookie.toString())
                .build();
    }

    @PostMapping("/change-password")
    @Operation(summary = "Đổi mật khẩu cho tài khoản đang đăng nhập (FR-AUTH-05 A1)")
    public ResponseEntity<MessageResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal ClinicUserDetails userDetails,
            HttpServletRequest httpRequest
    ) {
        MessageResponse response = authService.changePassword(
                userDetails.getId(),
                request,
                extractClientIp(httpRequest)
        );
        ResponseCookie clearedCookie = buildRefreshCookie("", 0);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, clearedCookie.toString())
                .body(response);
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Yêu cầu gửi email khôi phục mật khẩu (FR-AUTH-05)")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        MessageResponse response = authService.forgotPassword(request, extractClientIp(httpRequest));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Đặt lại mật khẩu bằng token khôi phục 15 phút (FR-AUTH-05)")
    public ResponseEntity<MessageResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        MessageResponse response = authService.resetPassword(request, extractClientIp(httpRequest));
        return ResponseEntity.ok(response);
    }

    private String resolveRefreshToken(String bodyToken, String cookieToken) {
        if (bodyToken != null && !bodyToken.isBlank()) {
            return bodyToken.trim();
        }
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken.trim();
        }
        return null;
    }

    private ResponseCookie buildRefreshCookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ofSeconds(maxAgeSeconds))
                .build();
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
