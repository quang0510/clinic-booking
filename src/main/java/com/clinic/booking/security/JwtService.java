package com.clinic.booking.security;

import com.clinic.booking.config.TimeConfig;
import com.clinic.booking.entity.Role;
import com.clinic.booking.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    public static final String CLAIM_USER_ID = "userId";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_TOKEN_TYPE = "tokenType";
    public static final String CLAIM_IAT_MS = "iatMs";

    private static final int MIN_SECRET_BYTES = 32;

    private final JwtProperties jwtProperties;
    private final SecretKey signingKey;
    private final Clock clock;

    public JwtService(JwtProperties jwtProperties) {
        this(jwtProperties, Clock.system(TimeConfig.CLINIC_ZONE));
    }

    @Autowired
    public JwtService(JwtProperties jwtProperties, Clock clinicClock) {
        this.jwtProperties = jwtProperties;
        this.signingKey = buildSigningKey(jwtProperties.getSecret());
        this.clock = clinicClock != null ? clinicClock : Clock.system(TimeConfig.CLINIC_ZONE);
    }

    public String generateAccessToken(User user) {
        return generateToken(user, JwtTokenType.ACCESS, jwtProperties.getAccessExpirationMs());
    }

    public String generateRefreshToken(User user) {
        return generateToken(user, JwtTokenType.REFRESH, jwtProperties.getRefreshExpirationMs());
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    public Long extractUserId(String token) {
        Object value = parseClaims(token).get(CLAIM_USER_ID);
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public Role extractRole(String token) {
        String role = parseClaims(token).get(CLAIM_ROLE, String.class);
        return role != null ? Role.valueOf(role) : null;
    }

    public JwtTokenType extractTokenType(String token) {
        String type = parseClaims(token).get(CLAIM_TOKEN_TYPE, String.class);
        return type != null ? JwtTokenType.valueOf(type) : null;
    }

    public String extractTokenId(String token) {
        return parseClaims(token).getId();
    }

    public Instant extractExpiration(String token) {
        Date expiration = parseClaims(token).getExpiration();
        return expiration != null ? expiration.toInstant() : null;
    }

    public boolean isAccessTokenValid(String token, UserDetails userDetails) {
        return isTokenValid(token, userDetails, JwtTokenType.ACCESS);
    }

    public boolean isRefreshTokenValid(String token, UserDetails userDetails) {
        return isTokenValid(token, userDetails, JwtTokenType.REFRESH);
    }

    public boolean isClaimsValidForUser(Claims claims, UserDetails userDetails, JwtTokenType expectedType) {
        if (claims == null || userDetails == null) {
            return false;
        }
        String subject = claims.getSubject();
        String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        Date expiration = claims.getExpiration();
        if (subject == null
                || !subject.equalsIgnoreCase(userDetails.getUsername())
                || !expectedType.name().equals(tokenType)
                || expiration == null
                || !expiration.toInstant().isAfter(clock.instant())) {
            return false;
        }

        if (userDetails instanceof ClinicUserDetails clinicUser && clinicUser.getTokensValidAfter() != null) {
            long validAfterMs = clinicUser.getTokensValidAfter()
                    .atZone(TimeConfig.CLINIC_ZONE)
                    .toInstant()
                    .toEpochMilli();
            Object iatMsObj = claims.get(CLAIM_IAT_MS);
            long tokenIssuedAtMs;
            if (iatMsObj instanceof Number num) {
                tokenIssuedAtMs = num.longValue();
            } else {
                Date issuedAt = claims.getIssuedAt();
                if (issuedAt == null) {
                    return false;
                }
                tokenIssuedAtMs = issuedAt.toInstant().toEpochMilli();
            }
            if (tokenIssuedAtMs < validAfterMs) {
                return false;
            }
        }
        return true;
    }

    public boolean isTokenValid(String token, UserDetails userDetails, JwtTokenType expectedType) {
        if (token == null || token.isBlank() || userDetails == null) {
            return false;
        }
        try {
            Claims claims = parseClaims(token);
            return isClaimsValidForUser(claims, userDetails, expectedType);
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    public long getAccessExpirationSeconds() {
        return jwtProperties.getAccessExpirationMs() / 1000L;
    }

    public long getRefreshExpirationSeconds() {
        return jwtProperties.getRefreshExpirationMs() / 1000L;
    }

    private String generateToken(User user, JwtTokenType tokenType, long expirationMs) {
        if (user == null || user.getEmail() == null || user.getRole() == null) {
            throw new IllegalArgumentException("User, email, and role must not be null when generating JWT.");
        }
        Instant now = clock.instant();
        long iatMs = now.toEpochMilli();
        if (user.getTokensValidAfter() != null) {
            long validAfterMs = user.getTokensValidAfter()
                    .atZone(TimeConfig.CLINIC_ZONE)
                    .toInstant()
                    .toEpochMilli();
            if (iatMs < validAfterMs) {
                iatMs = validAfterMs;
            }
        }
        Instant expiry = now.plusMillis(expirationMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(user.getEmail())
                .claim(CLAIM_USER_ID, user.getId())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_TOKEN_TYPE, tokenType.name())
                .claim(CLAIM_IAT_MS, iatMs)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    private SecretKey buildSigningKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.jwt.secret must not be blank.");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes for HS256.");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
