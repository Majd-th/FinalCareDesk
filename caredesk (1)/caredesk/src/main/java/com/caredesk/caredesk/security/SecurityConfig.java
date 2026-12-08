package com.caredesk.caredesk.security;

import jakarta.servlet.DispatcherType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
public class SecurityConfig {

    @Bean
    FilterRegistrationBean<JwtAuthenticationFilter> jwtRegistration(
            JwtAuthenticationFilter jwt
    ) {
        var registration = new FilterRegistrationBean<>(jwt);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    AuthenticationManager authenticationManager(
            AuthenticationConfiguration config
    ) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwt
    ) throws Exception {

        http
            .csrf(csrf -> csrf.disable())
            .requestCache(cache -> cache.disable())
            .sessionManagement(session ->
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authorizeHttpRequests(auth -> auth

                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

                .requestMatchers(
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**"
                ).permitAll()

                    .requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/login",
                            "/api/auth/face-login"
                    ).permitAll()
                // Face enrollment requires an authenticated staff member
                .requestMatchers(HttpMethod.POST, "/api/face-enrollments")
                .hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST")

                // Administrative endpoints
                .requestMatchers(
                        "/api/auth/register",
                        "/api/roles/**",
                        "/api/users/**"
                ).hasRole("ADMIN")

                .requestMatchers(HttpMethod.GET, "/api/doctor-directory")
                .hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST")

                .requestMatchers(HttpMethod.GET, "/api/appointments/me")
                .hasRole("DOCTOR")

                // Read access
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/patients/**",
                        "/api/appointments/**",
                        "/api/doctor-schedules/**"
                ).hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST")

                .requestMatchers(
                        HttpMethod.PATCH,
                        "/api/appointments/**"
                ).hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST")

                .requestMatchers(
                        HttpMethod.GET,
                        "/api/medical-notes/**"
                ).hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST")

                .requestMatchers("/api/medical-notes/**")
                .hasAnyRole("ADMIN", "DOCTOR")

                // Other patient, appointment and schedule operations
                .requestMatchers(
                        "/api/patients/**",
                        "/api/appointments/**",
                        "/api/doctor-schedules/**"
                ).hasAnyRole("ADMIN", "RECEPTIONIST")

                .anyRequest().denyAll()
            )
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint(
                        (req, res, ex) -> res.sendError(401)
                )
                .accessDeniedHandler(
                        (req, res, ex) -> res.sendError(403)
                )
            )
            .addFilterBefore(
                    jwt,
                    UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }
}
