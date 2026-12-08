package com.caredesk.caredesk.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/** Creates signed JWTs and verifies them before extracting the CareDesk user ID. */
@Service
public class JwtService {
    private final SecretKey key;
    private final long expirationMinutes;
    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-minutes:60}") long expirationMinutes) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) throw new IllegalArgumentException("app.jwt.secret must be at least 32 UTF-8 bytes");
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        if (expirationMinutes <= 0) throw new IllegalArgumentException("JWT expiration must be positive");
        this.expirationMinutes = expirationMinutes;
    }
    /** Signs a token with the supplied user ID as its subject and the configured lifetime. */
    public String generateToken(Long userId) {
        Instant now = Instant.now();
        return Jwts.builder().subject(userId.toString()).issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationMinutes * 60)))
                .signWith(key).compact();
    }
    /** Verifies the signature and expiration before returning the numeric user subject. */
    public Long extractUserId(String token) {
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || claims.getSubject() == null || claims.getSubject().isBlank()) {
            throw new io.jsonwebtoken.JwtException("Required JWT claims missing");
        }
        return Long.valueOf(claims.getSubject());
    }
}

