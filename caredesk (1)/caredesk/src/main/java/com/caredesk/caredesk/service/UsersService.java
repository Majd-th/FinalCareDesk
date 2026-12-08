package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.InvalidUserRequestException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;
import com.caredesk.caredesk.mapper.UsersMapper;
import com.caredesk.caredesk.model.Roles;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.RolesRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

// Marks this class as a Spring Service managed bean
/** Manages staff accounts and protects the active administrator population. */
@Service
public class UsersService {

    // Dependencies required for user database management, role checking, and DTO conversion
    private final UsersRepository repository;
    private final RolesRepository roleRepository;
    private final UsersMapper mapper;
    private final PasswordEncoder passwords;

    // Explicit constructor injecting all required dependencies
    public UsersService(UsersRepository repository,
                        RolesRepository roleRepository,
                        UsersMapper mapper, PasswordEncoder passwords) {
        this.repository = repository;
        this.roleRepository = roleRepository;
        this.mapper = mapper;
        this.passwords = passwords;
    }

    @Transactional
    /** Creates a staff account with a server-validated role and an encoded password. */
    public UserDto.Response create(Long actorId, UserDto.Request request) {
        authorizeWrite(actorId);
        if (request.getPassword() == null || request.getPassword().isBlank()
                || request.getPassword().length() < 12) {
            throw new InvalidUserRequestException("Enter a password of at least 12 characters.");
        }
        if (request.getPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new InvalidUserRequestException("Password must be at most 72 UTF-8 bytes.");
        }
        if (repository.existsByEmailIgnoreCase(request.getEmail())) {
            throw duplicateEmail();
        }
        Users user = mapper.toEntity(request, requireRole(request.getRoleId()));
        user.setPasswordHash(encode(request.getPassword()));
        return save(user);
    }

    public List<UserDto.Response> findAll() {
        return repository.findAll().stream().map(mapper::toResponse).toList();
    }

    public UserDto.Response findById(Long id) {
        return mapper.toResponse(findEntity(id));
    }

    public List<UserDto.Response> findDoctors() {
        return activeDoctors().stream().map(mapper::toResponse).toList();
    }

    /** Projects active doctors to the minimal directory response. */
    public List<UserDto.DoctorDirectoryEntry> findDoctorDirectory() {
        return activeDoctors().stream()
                .map(user -> new UserDto.DoctorDirectoryEntry(user.getId(), user.getFullName()))
                .toList();
    }

    private List<Users> activeDoctors() {
        return repository.findByActiveTrueAndRole_NameIn(List.of("DOCTOR", "ROLE_DOCTOR"));
    }

    @Transactional
    /** Updates staff profile and role while protecting administrator access. */
    public UserDto.Response update(Long actorId, Long id, UserDto.Request request) {
        authorizeWrite(actorId);
        Users user = findEntity(id);
        Roles role = request.getRoleId() == null ? user.getRole() : requireRole(request.getRoleId());
        if (isAdmin(user.getRole()) && !isAdmin(role)) {
            protectAdmin(actorId, user);
        }
        if (!user.getEmail().equals(request.getEmail())
                && repository.existsByEmailIgnoreCaseAndIdNot(request.getEmail(), id)) {
            throw duplicateEmail();
        }
        user.setEmail(request.getEmail());
        user.setFullName(request.getFullName());
        user.setRole(role);
        if (request.getPassword() != null) {
            user.setPasswordHash(encode(request.getPassword()));
        }
        return save(user);
    }

    @Transactional
    /** Disables login while retaining the account row and its historical relationships. */
    public void deactivate(Long actorId, Long id) {
        authorizeWrite(actorId);
        Users user = findEntity(id);
        if (isAdmin(user.getRole())) {
            protectAdmin(actorId, user);
        }
        user.setActive(false);
    }

    private void authorizeWrite(Long actorId) {
        // Serialize changes before checking the current actor and counting active admins.
        roleRepository.lockRolesForUserManagement();
        Users actor = findEntity(actorId);
        if (!actor.isActive() || !isAdmin(actor.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
    }

    private void protectAdmin(Long actorId, Users user) {
        if (user.getId().equals(actorId)) {
            throw new ConflictException("You cannot demote or deactivate your own administrator account.");
        }
        if (user.isActive() && repository.countByActiveTrueAndRole_NameIn(List.of("ADMIN", "ROLE_ADMIN")) <= 1) {
            throw new ConflictException("At least one active administrator is required.");
        }
    }

    private Roles requireRole(Integer roleId) {
        if (roleId != null) {
            var role = roleRepository.findById(roleId);
            if (role.isPresent() && List.of("ADMIN", "DOCTOR", "RECEPTIONIST")
                    .contains(roleName(role.get()))) {
                return role.get();
            }
        }
        throw new InvalidUserRequestException("Select a valid staff role.");
    }

    private static boolean isAdmin(Roles role) {
        return "ADMIN".equals(roleName(role));
    }

    private static String roleName(Roles role) {
        return role.getName().toUpperCase(java.util.Locale.ROOT).replaceFirst("^ROLE_", "");
    }

    private String encode(String password) {
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new InvalidUserRequestException("The password must be at most 72 UTF-8 bytes.");
        }
        return passwords.encode(password);
    }

    private UserDto.Response save(Users user) {
        try {
            return mapper.toResponse(repository.saveAndFlush(user));
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof java.sql.SQLException sql && "23505".equals(sql.getSQLState())) {
                throw duplicateEmail();
            }
            throw ex;
        }
    }

    private static ConflictException duplicateEmail() {
        return new ConflictException("An account with that email already exists.");
    }

    /**
     * Helper Method: Centralized user database lookup with 404 validation.
     */
    public Users findEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found " + id));
    }
}

