package com.caredesk.caredesk.mapper;

import com.caredesk.caredesk.dto.AuthDto;
import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.model.Roles;
import com.caredesk.caredesk.model.Users;
import org.springframework.stereotype.Component;

@Component
public class UsersMapper {

    // Converts UserDto.Request into a Users JPA entity
    /**
     * Maps administrative account data without copying the submitted password.
     * @param request staff account details
     * @param role role resolved by the service
     * @return the new entity, or null when the request is null
     */
    public Users toEntity(UserDto.Request request, Roles role) {
        if (request == null) {
            return null;
        }

        return Users.builder()
                .email(request.getEmail())
                .fullName(request.getFullName())
                .role(role)
                .build();
    }

    /**
     * Maps registration details without copying the submitted password.
     * @param request registration details
     * @param role resolved role to assign
     * @return the new entity, or null when the request is null
     */
    public Users toEntity(AuthDto.RegisterRequest request, Roles role) {
        if (request == null) return null;
        return Users.builder()
                .email(request.getEmail())
                .fullName(request.getFullName())
                .role(role)
                .build();
    }

    // Converts Users entity into a UserDto.Response for staff listing / JavaFX dropdowns
    /**
     * Projects the staff directory fields without the password hash.
     * @param user staff account to project
     * @return the staff response, or null when the user is null
     */
    public UserDto.Response toResponse(Users user) {
        if (user == null) {
            return null;
        }

        return UserDto.Response.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole() != null ? user.getRole().getName() : null)
                .active(user.isActive())
                .build();
    }

    // Converts Users entity into AuthDto.AuthResponse for login authentication
    /**
     * Pairs a user identity with the issued session token.
     * @param user authenticated or newly registered account
     * @param token signed session token
     * @return the authentication response, or null when the user is null
     */
    public AuthDto.AuthResponse toAuthResponse(Users user, String token) {
        if (user == null) {
            return null;
        }

        return AuthDto.AuthResponse.builder()
                .token(token)
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole() != null ? user.getRole().getName() : null)
                .build();
    }
}
