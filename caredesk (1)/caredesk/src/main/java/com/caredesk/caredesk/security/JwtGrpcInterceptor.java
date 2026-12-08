package com.caredesk.caredesk.security;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;

import io.jsonwebtoken.JwtException;

import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/** Authenticates gRPC bearer metadata and propagates the principal to Spring Security on call callbacks. */
@Component
@GlobalServerInterceptor
public class JwtGrpcInterceptor implements ServerInterceptor {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of(
                    "authorization",
                    Metadata.ASCII_STRING_MARSHALLER
            );

    public static final Context.Key<CustomUserDetails> CURRENT_USER =
            Context.key("caredesk-current-user");

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    public JwtGrpcInterceptor(
            JwtService jwtService,
            CustomUserDetailsService userDetailsService
    ) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    /** Rejects invalid credentials and scopes the authenticated principal to the RPC lifecycle. */
    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next
    ) {
        String authorization = headers.get(AUTHORIZATION);

        if (authorization == null ||
                !authorization.startsWith("Bearer ")) {

            call.close(
                    Status.UNAUTHENTICATED
                            .withDescription("Missing or invalid authentication credentials."),
                    new Metadata()
            );

            return new ServerCall.Listener<>() {};
        }

        String token = authorization.substring(7).trim();

        if (token.isBlank()) {
            call.close(
                    Status.UNAUTHENTICATED
                            .withDescription("Missing authentication token."),
                    new Metadata()
            );

            return new ServerCall.Listener<>() {};
        }

        try {
            UserDetails user = userDetailsService.loadUserById(jwtService.extractUserId(token));

            if (!(user instanceof CustomUserDetails customUser)) {
                call.close(
                        Status.UNAUTHENTICATED
                                .withDescription("Invalid user credentials."),
                        new Metadata()
                );

                return new ServerCall.Listener<>() {};
            }

            Context authenticatedContext = Context.current().withValue(CURRENT_USER, customUser);
            return Contexts.interceptCall(authenticatedContext, call, headers, (rpc, metadata) -> {
                ServerCall.Listener<ReqT> listener =
                        withSpringAuthentication(customUser, () -> next.startCall(rpc, metadata));
                return new ForwardingServerCallListener.SimpleForwardingServerCallListener<ReqT>(listener) {
                    private void authenticated(Runnable callback) {
                        withSpringAuthentication(customUser, () -> {
                            callback.run();
                            return null;
                        });
                    }

                    @Override public void onMessage(ReqT message) {
                        authenticated(() -> super.onMessage(message));
                    }

                    @Override public void onHalfClose() {
                        authenticated(super::onHalfClose);
                    }

                    @Override public void onCancel() {
                        authenticated(super::onCancel);
                    }

                    @Override public void onComplete() {
                        authenticated(super::onComplete);
                    }

                    @Override public void onReady() {
                        authenticated(super::onReady);
                    }
                };
            });

        } catch (JwtException | UsernameNotFoundException |
                 IllegalArgumentException exception) {

            call.close(
                    Status.UNAUTHENTICATED
                            .withDescription("Invalid or expired authentication token."),
                    new Metadata()
            );

            return new ServerCall.Listener<>() {};
        }
    }

    private static <T> T withSpringAuthentication(CustomUserDetails user, Supplier<T> action) {
        // gRPC invokes listener callbacks later, potentially on a different worker thread.
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext current = SecurityContextHolder.createEmptyContext();
        current.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(current);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }
}
