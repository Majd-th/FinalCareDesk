
package com.caredesk.caredesk.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/** Centralizes authority and resource ownership checks for authenticated service calls. */
@Service
public class AuthorizationService {

    private Authentication getAuthentication() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof CustomUserDetails)) {
            throw new AccessDeniedException("Authentication required");
        }

        return authentication;
    }

    /** Returns the persisted user ID held by the current security principal. */
    public Long getCurrentUserId() {
        CustomUserDetails user =
                (CustomUserDetails) getAuthentication().getPrincipal();

        return user.getId();
    }

    /** Checks an unprefixed role name against the caller's Spring Security authorities. */
    public boolean hasRole(String role) {
        return getAuthentication().getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority().equals("ROLE_" + role));
    }

    public void requireRole(String... allowedRoles) {
        Authentication authentication = getAuthentication();

        boolean allowed = authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        java.util.Arrays.stream(allowedRoles)
                                .anyMatch(role ->
                                        authority.getAuthority().equals("ROLE_" + role)));

        if (!allowed) {
            throw new AccessDeniedException("You are not authorized to perform this action");
        }
    }

    /** Requires a doctor principal whose user ID matches the requested doctor. */
    public void requireDoctorOwnership(Long doctorId) {
        requireRole("DOCTOR");

        if (!getCurrentUserId().equals(doctorId)) {
            throw new AccessDeniedException(
                    "You are not authorized to access another doctor's resources");
        }
    }
    /** Allows administrators and the doctor who owns the resource. */
    public void requireDoctorOrAdminOwnership(Long doctorId) {
        if (hasRole("ADMIN")) {
            return;
        }

        requireDoctorOwnership(doctorId);
    }
/** Enforces role-specific status permissions and requires doctors to own the appointment. */
public void requireAppointmentStatusPermission(
        Long doctorId,
        String status
) {
    if (hasRole("ADMIN")) {
        return;
    }

    if (hasRole("DOCTOR")) {
        requireDoctorOwnership(doctorId);

        if (!"COMPLETED".equals(status)) {
            throw new AccessDeniedException(
                    "Doctors can only complete their own appointments."
            );
        }

        return;
    }

    if (hasRole("RECEPTIONIST")) {
        if (!"CANCELLED".equals(status)) {
            throw new AccessDeniedException(
                    "Receptionists can only cancel appointments."
            );
        }

        return;
    }

    throw new AccessDeniedException(
            "You are not authorized to update appointment status."
    );
}
}
