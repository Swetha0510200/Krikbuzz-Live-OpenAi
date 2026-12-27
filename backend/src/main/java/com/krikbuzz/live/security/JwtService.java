package com.krikbuzz.live.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtService(
            @Value("${krikbuzz.jwt.secret:}") String secret,
            @Value("${krikbuzz.jwt.expiration-ms:86400000}") long expirationMs) {
        this.secretKey = deriveKey(secret);
        this.expirationMs = expirationMs;
    }

    private SecretKey deriveKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET environment variable must be set (minimum 32 characters). Refusing to start with an insecure default secret.");
        }
        String trimmed = secret.trim();
        if (trimmed.startsWith("replace_with_") || trimmed.contains("change_this")) {
            throw new IllegalStateException(
                    "JWT_SECRET is still set to a placeholder value. Provide a strong random secret (>= 32 characters).");
        }
        byte[] raw = trimmed.getBytes(StandardCharsets.UTF_8);
        if (raw.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long (received " + raw.length + ").");
        }
        return Keys.hmacShaKeyFor(raw);
    }

    public String generateToken(Long userId, String email, String name, String role) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMs);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("name", name)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }

    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Long userId = Long.parseLong(claims.getSubject());
        String email = claims.get("email", String.class);
        String name = claims.get("name", String.class);
        String role = claims.get("role", String.class);
        return new AuthenticatedUser(userId, email, name, role);
    }
}
