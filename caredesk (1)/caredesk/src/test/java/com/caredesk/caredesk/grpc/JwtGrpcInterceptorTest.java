
package com.caredesk.caredesk.grpc;

import com.caredesk.caredesk.security.JwtGrpcInterceptor;
import com.caredesk.caredesk.security.CustomUserDetails;
import com.caredesk.caredesk.security.CustomUserDetailsService;
import com.caredesk.caredesk.security.JwtService;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.Status;

import io.jsonwebtoken.JwtException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JwtGrpcInterceptorTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final CustomUserDetailsService users =
            mock(CustomUserDetailsService.class);

    private final JwtGrpcInterceptor interceptor =
            new JwtGrpcInterceptor(jwtService, users);

    private final ServerCall<String, String> call =
            mock(ServerCall.class);

    private final ServerCallHandler<String, String> next =
            mock(ServerCallHandler.class);

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of(
                    "authorization",
                    Metadata.ASCII_STRING_MARSHALLER
            );

    @AfterEach
    void cleanSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void missingTokenShouldReturnUnauthenticated() {
        Metadata headers = new Metadata();

        interceptor.interceptCall(call, headers, next);

        verify(call).close(
                argThat((Status status) ->
                        status.getCode() == Status.Code.UNAUTHENTICATED),
                any(Metadata.class)
        );

        verifyNoInteractions(jwtService, users);
        verifyNoInteractions(next);
    }

    @Test
    void invalidTokenShouldReturnUnauthenticated() {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer invalid-token");

        when(jwtService.extractUserId("invalid-token"))
                .thenThrow(new JwtException("Invalid token"));

        interceptor.interceptCall(call, headers, next);

        verify(call).close(
                argThat((Status status) ->
                        status.getCode() == Status.Code.UNAUTHENTICATED),
                any(Metadata.class)
        );

        verifyNoInteractions(next);
    }

    @Test
    void validTokenShouldAuthenticateUserBeforeNextInterceptor() {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer valid-token");

        CustomUserDetails user = new CustomUserDetails(
                10L,
                "doctor@example.com",
                "password-hash",
                AuthorityUtils.createAuthorityList("ROLE_DOCTOR")
        );

        when(jwtService.extractUserId("valid-token"))
                .thenReturn(user.getId());

        when(users.loadUserById(user.getId()))
                .thenReturn(user);

        when(next.startCall(
                any(ServerCall.class),
                any(Metadata.class)
        )).thenAnswer(invocation -> {
            var authentication =
                    SecurityContextHolder.getContext().getAuthentication();

            assertNotNull(authentication);
            assertEquals(
                    "doctor@example.com",
                    authentication.getName()
            );
            assertTrue(authentication.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_DOCTOR")));

            return new ServerCall.Listener<String>() {
                @Override
                public void onHalfClose() {
                    assertSame(user, JwtGrpcInterceptor.CURRENT_USER.get());
                    assertSame(user, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
                }
            };
        });

        var listener = interceptor.interceptCall(call, headers, next);

        verify(next).startCall(
                any(ServerCall.class),
                any(Metadata.class)
        );

        assertNull(
                SecurityContextHolder.getContext().getAuthentication(),
                "Authentication must not leak into the calling thread"
        );

        listener.onHalfClose();
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNull(JwtGrpcInterceptor.CURRENT_USER.get());
    }
}
