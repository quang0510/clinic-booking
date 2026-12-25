package com.clinic.booking.security.oauth2;

import com.clinic.booking.controller.AuthController;
import com.clinic.booking.dto.auth.AuthResponse;
import com.clinic.booking.entity.AuthProvider;
import com.clinic.booking.exception.BusinessException;
import com.clinic.booking.security.JwtService;
import com.clinic.booking.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Slf4j
@Component
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final AuthService authService;
    private final JwtService jwtService;
    private final HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;

    @Value("${app.oauth2.frontend-callback-url:http://localhost:5173/auth/oauth2/callback}")
    private String frontendCallbackUrl;

    @Value("${app.jwt.cookie-secure:false}")
    private boolean cookieSecure;

    public OAuth2AuthenticationSuccessHandler(
            @Lazy AuthService authService,
            JwtService jwtService,
            HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository
    ) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.authorizationRequestRepository = authorizationRequestRepository;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) throws IOException {
        authorizationRequestRepository.removeAuthorizationRequestCookies(request, response);

        if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)) {
            redirectWithError(request, response, "Phiên xác thực OAuth2 không hợp lệ.");
            return;
        }

        try {
            AuthProvider provider = AuthProvider.fromRegistrationId(oauthToken.getAuthorizedClientRegistrationId());
            OAuth2User oauthUser = oauthToken.getPrincipal();

            String providerId = extractProviderId(provider, oauthUser);
            String email = oauthUser.getAttribute("email");
            String fullName = oauthUser.getAttribute("name");
            boolean emailVerified = extractEmailVerified(provider, oauthUser);

            AuthResponse authResponse = authService.authenticateOAuth2Patient(
                    provider,
                    providerId,
                    email,
                    fullName,
                    emailVerified,
                    request.getRemoteAddr()
            );

            ResponseCookie refreshCookie = ResponseCookie.from(
                            AuthController.REFRESH_TOKEN_COOKIE_NAME,
                            authResponse.refreshToken()
                    )
                    .httpOnly(true)
                    .secure(cookieSecure)
                    .sameSite("Lax")
                    .path("/api/v1/auth")
                    .maxAge(Duration.ofSeconds(jwtService.getRefreshExpirationSeconds()))
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());

            // Không đưa refreshToken vào URL fragment — refreshToken chỉ giữ trong HttpOnly cookie
            String fragment = "accessToken=" + encode(authResponse.accessToken())
                    + "&expiresIn=" + authResponse.expiresIn()
                    + "&userId=" + authResponse.user().id()
                    + "&fullName=" + encode(authResponse.user().fullName())
                    + "&email=" + encode(authResponse.user().email())
                    + "&role=" + encode(authResponse.user().role().name())
                    + "&provider=" + encode(provider.name());

            getRedirectStrategy().sendRedirect(request, response, frontendCallbackUrl + "#" + fragment);
        } catch (BusinessException ex) {
            redirectWithError(request, response, ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Unexpected OAuth2 login error: {}", ex.getMessage(), ex);
            redirectWithError(request, response, "Không thể hoàn tất đăng nhập qua nhà cung cấp bên thứ ba.");
        }
    }

    private String extractProviderId(AuthProvider provider, OAuth2User oauthUser) {
        if (provider == AuthProvider.GOOGLE) {
            Object sub = oauthUser.getAttribute("sub");
            if (sub != null) {
                return String.valueOf(sub);
            }
        }
        Object id = oauthUser.getAttribute("id");
        return id != null ? String.valueOf(id) : oauthUser.getName();
    }

    private boolean extractEmailVerified(AuthProvider provider, OAuth2User oauthUser) {
        Object verifiedAttr = oauthUser.getAttribute("email_verified");
        if (verifiedAttr instanceof Boolean flag) {
            return flag;
        }
        if (verifiedAttr instanceof String text) {
            return Boolean.parseBoolean(text);
        }
        // Google OIDC luôn cung cấp email_verified; Facebook không trả cờ email_verified chuẩn OIDC nên không auto-link tài khoản LOCAL
        return provider == AuthProvider.GOOGLE && Boolean.TRUE.equals(verifiedAttr);
    }

    private void redirectWithError(
            HttpServletRequest request,
            HttpServletResponse response,
            String message
    ) throws IOException {
        getRedirectStrategy().sendRedirect(request, response, frontendCallbackUrl + "#error=" + encode(message));
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
