package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.InvalidUserRequestException;
import com.caredesk.caredesk.mapper.UsersMapper;
import com.caredesk.caredesk.model.Roles;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.RolesRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import com.caredesk.caredesk.security.CustomUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UsersServiceTest {
    private final UsersRepository users = mock(UsersRepository.class);
    private final RolesRepository roles = mock(RolesRepository.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final UsersService service = new UsersService(users, roles, new UsersMapper(), passwords);
    private final Roles adminRole = role("ROLE_ADMIN");
    private final Roles doctorRole = role("DOCTOR");
    private final Users admin = Users.builder().id(1L).role(adminRole).email("admin@example.org").build();
    private final Users doctor = Users.builder().id(2L).role(doctorRole).email("doctor@example.org")
            .passwordHash("original-hash").build();

    @BeforeEach
    void setUp() {
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(users.findById(2L)).thenReturn(Optional.of(doctor));
        when(roles.findById(2)).thenReturn(Optional.of(doctorRole));
        when(users.saveAndFlush(any(Users.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void rejectsSelfDemotionAndDeactivation() {
        assertThrows(ConflictException.class, () -> service.update(1L, 1L, request(2)));
        assertThrows(ConflictException.class, () -> service.deactivate(1L, 1L));
        assertTrue(admin.isActive());
        assertSame(adminRole, admin.getRole());
    }

    @Test
    void deactivationKeepsTheUserRecord() {
        service.deactivate(1L, 2L);
        assertFalse(doctor.isActive());
        verify(users, never()).delete(any(Users.class));
        assertThrows(UsernameNotFoundException.class,
                () -> new CustomUserDetailsService(users).loadUserById(2L));
    }

    @Test
    void protectsLastActiveAdministrator() {
        doctor.setRole(adminRole);
        when(users.countByActiveTrueAndRole_NameIn(List.of("ADMIN", "ROLE_ADMIN"))).thenReturn(1L);
        assertThrows(ConflictException.class, () -> service.update(1L, 2L, request(2)));
        assertThrows(ConflictException.class, () -> service.deactivate(1L, 2L));
        assertTrue(doctor.isActive());
        assertSame(adminRole, doctor.getRole());
    }

    @Test
    void editKeepsExistingPassword() {
        var result = service.update(1L, 2L, request(2));
        assertEquals("updated@example.org", result.getEmail());
        assertEquals("Updated Name", result.getFullName());
        assertEquals("original-hash", doctor.getPasswordHash());
        verifyNoInteractions(passwords);
    }

    @Test
    void changesAnotherUsersRole() {
        Roles receptionist = role("RECEPTIONIST");
        when(roles.findById(3)).thenReturn(Optional.of(receptionist));
        assertEquals("RECEPTIONIST", service.update(1L, 2L, request(3)).getRole());
        assertSame(receptionist, doctor.getRole());
        assertSame(adminRole, admin.getRole());
    }

    @Test
    void createsAnActiveUserWithAnEncodedPassword() {
        UserDto.Request request = request(2);
        request.setPassword("long-password");
        when(passwords.encode("long-password")).thenReturn("encoded-password");
        assertTrue(service.create(1L, request).isActive());
        verify(users).saveAndFlush(argThat(user -> "encoded-password".equals(user.getPasswordHash())));
    }

    @Test
    void rejectsDuplicateEmailAndUnknownRole() {
        when(users.existsByEmailIgnoreCaseAndIdNot("updated@example.org", 2L)).thenReturn(true);
        assertThrows(ConflictException.class, () -> service.update(1L, 2L, request(2)));
        assertThrows(InvalidUserRequestException.class, () -> service.update(1L, 2L, request(99)));
    }

    private static UserDto.Request request(int roleId) {
        return UserDto.Request.builder().roleId(roleId).email("updated@example.org")
                .fullName("Updated Name").build();
    }

    private static Roles role(String name) {
        Roles role = new Roles();
        role.setName(name);
        return role;
    }
}
