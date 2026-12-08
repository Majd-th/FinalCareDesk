package com.caredesk.caredesk.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfig {
    @Bean PasswordEncoder passwordEncoder() { return new PasswordEncoder() {
        private final PasswordEncoder delegate = new BCryptPasswordEncoder();
        @Override public String encode(CharSequence rawPassword) {
            if (rawPassword == null || rawPassword.length() < 12
                    || rawPassword.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Password must be at least 12 characters and at most 72 UTF-8 bytes");
            }
            return delegate.encode(rawPassword);
        }
        @Override public boolean matches(CharSequence rawPassword, String encodedPassword) {
            return delegate.matches(rawPassword, encodedPassword);
        }
    }; }
}

