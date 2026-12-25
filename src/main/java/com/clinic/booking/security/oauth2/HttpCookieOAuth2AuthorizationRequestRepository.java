package com.clinic.booking.security.oauth2;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Lưu OAuth2AuthorizationRequest vào HttpOnly Cookie bằng JSON + chữ ký HMAC-SHA256
 * (không dùng Java ObjectInputStream / SerializationUtils.deserialize để phòng chống CWE-502 RCE).
 */
@Slf4j
@Component
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String OAUTH2_AUTH_REQUEST_COOKIE_NAME = "cabs_oauth2_auth_req";
    private static final int COOKIE_EXPIRE_SECONDS = 180;
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final ObjectMapper objectMapper;
    private final byte[] signingSecret;
    private final boolean cookieSecure;

    public HttpCookieOAuth2AuthorizationRequestRepository(
            ObjectMapper objectMapper,
            @Value("${app.jwt.secret:clinic-booking-default-dev-jwt-secret-key-min-32-bytes}") String secret,
            @Value("${app.jwt.cookie-secure:false}") boolean cookieSecure
    ) {
        this.objectMapper = objectMapper;
        this.signingSecret = ("oauth2-cookie-hmac:" + secret).getBytes(StandardCharsets.UTF_8);
        this.cookieSecure = cookieSecure;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return getCookie(request, OAUTH2_AUTH_REQUEST_COOKIE_NAME)
                .map(cookie -> deserializeSigned(cookie.getValue()))
                .orElse(null);
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (authorizationRequest == null) {
            removeAuthorizationRequestCookies(request, response);
            return;
        }
        String signedPayload = serializeAndSign(authorizationRequest);
        ResponseCookie cookie = ResponseCookie.from(OAUTH2_AUTH_REQUEST_COOKIE_NAME, signedPayload)
                .path("/")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .maxAge(Duration.ofSeconds(COOKIE_EXPIRE_SECONDS))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
        removeAuthorizationRequestCookies(request, response);
        return authorizationRequest;
    }

    public void removeAuthorizationRequestCookies(HttpServletRequest request, HttpServletResponse response) {
        if (request.getCookies() == null) {
            return;
        }
        for (Cookie cookie : request.getCookies()) {
            if (OAUTH2_AUTH_REQUEST_COOKIE_NAME.equals(cookie.getName())) {
                ResponseCookie expired = ResponseCookie.from(OAUTH2_AUTH_REQUEST_COOKIE_NAME, "")
                        .path("/")
                        .httpOnly(true)
                        .secure(cookieSecure)
                        .sameSite("Lax")
                        .maxAge(Duration.ZERO)
                        .build();
                response.addHeader(HttpHeaders.SET_COOKIE, expired.toString());
            }
        }
    }

    private Optional<Cookie> getCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return Optional.of(cookie);
            }
        }
        return Optional.empty();
    }

    String serializeAndSign(OAuth2AuthorizationRequest request) {
        try {
            StoredAuthRequest payload = new StoredAuthRequest(
                    request.getAuthorizationUri(),
                    request.getClientId(),
                    request.getRedirectUri(),
                    request.getScopes() != null ? new LinkedHashSet<>(request.getScopes()) : Set.of(),
                    request.getState(),
                    toStringMap(request.getAdditionalParameters()),
                    toStringMap(request.getAttributes())
            );
            byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
            String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
            String signature = computeHmac(encodedPayload);
            return encodedPayload + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể mã hóa yêu cầu xác thực OAuth2.", ex);
        }
    }

    OAuth2AuthorizationRequest deserializeSigned(String cookieValue) {
        if (cookieValue == null || cookieValue.isBlank()) {
            return null;
        }
        int dotIndex = cookieValue.indexOf('.');
        if (dotIndex <= 0 || dotIndex != cookieValue.lastIndexOf('.')) {
            return null;
        }

        String encodedPayload = cookieValue.substring(0, dotIndex);
        String providedSig = cookieValue.substring(dotIndex + 1);
        try {
            String expectedSig = computeHmac(encodedPayload);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    providedSig.getBytes(StandardCharsets.UTF_8)
            )) {
                log.warn("Rejected OAuth2 authorization request cookie with invalid HMAC signature.");
                return null;
            }

            byte[] jsonBytes = Base64.getUrlDecoder().decode(encodedPayload);
            StoredAuthRequest dto = objectMapper.readValue(jsonBytes, StoredAuthRequest.class);
            if (dto.authorizationUri() == null || dto.clientId() == null) {
                return null;
            }

            OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(dto.authorizationUri())
                    .clientId(dto.clientId())
                    .redirectUri(dto.redirectUri())
                    .scopes(dto.scopes() != null ? dto.scopes() : Set.of())
                    .state(dto.state());

            if (dto.additionalParameters() != null && !dto.additionalParameters().isEmpty()) {
                builder.additionalParameters(new LinkedHashMap<>(dto.additionalParameters()));
            }
            if (dto.attributes() != null && !dto.attributes().isEmpty()) {
                builder.attributes(attrs -> attrs.putAll(dto.attributes()));
            }
            return builder.build();
        } catch (Exception ex) {
            log.debug("Ignored invalid OAuth2 authorization request cookie: {}", ex.getMessage());
            return null;
        }
    }

    private String computeHmac(String payload) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(signingSecret, HMAC_ALGORITHM));
        byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private Map<String, String> toStringMap(Map<String, Object> source) {
        Map<String, String> result = new LinkedHashMap<>();
        if (source == null) {
            return result;
        }
        source.forEach((key, value) -> {
            if (key != null && value != null) {
                result.put(key, String.valueOf(value));
            }
        });
        return result;
    }

    private record StoredAuthRequest(
            String authorizationUri,
            String clientId,
            String redirectUri,
            Set<String> scopes,
            String state,
            Map<String, String> additionalParameters,
            Map<String, String> attributes
    ) {
    }
}
