package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.RolesDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;
import com.caredesk.caredesk.model.Roles;
import com.caredesk.caredesk.repository.RolesRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Enforces reserved role names and protects the roles used by authorization. */
@Service
public class RolesService {
    private static final Set<String> BUILT_IN_ROLES = Set.of("ADMIN", "DOCTOR", "RECEPTIONIST");

    private final RolesRepository repository;

    public RolesService(RolesRepository repository) {
        this.repository = repository;
    }

    /** Persists a custom role and returns its generated ID and name. */
    public RolesDto.Response create(String name) {
        requireCustomName(name);
        Roles customRole = new Roles();
        customRole.setName(name);
        return toResponse(repository.save(customRole));
    }

    /** Returns all configured roles for administrator lookups. */
    public List<RolesDto.Response> findAll() {
        return repository.findAll().stream().map(RolesService::toResponse).toList();
    }

    /** Returns the role with the specified ID or raises a not-found error. */
    public RolesDto.Response findById(Integer id) {
        return toResponse(findEntity(id));
    }

    /** Returns the exact stored name match or raises a not-found error. */
    public RolesDto.Response findByName(String name) {
        Roles role = repository.findByName(name)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found with name " + name));
        return toResponse(role);
    }

    /** Updates a custom name while protecting built-in roles and reserved names. */
    public RolesDto.Response update(Integer id, String name) {
        Roles role = findEntity(id);
        if (Objects.equals(role.getName(), name)) {
            return toResponse(role);
        }
        if (isBuiltIn(role.getName())) {
            throw new ConflictException("Built-in roles cannot be renamed.");
        }
        requireCustomName(name);
        role.setName(name);
        return toResponse(repository.save(role));
    }

    /** Deletes a custom role by ID, subject to the existing database constraints. */
    public void delete(Integer id) {
        Roles role = findEntity(id);
        if (isBuiltIn(role.getName())) {
            throw new ConflictException("Built-in roles cannot be deleted.");
        }
        repository.delete(role);
    }

    private static RolesDto.Response toResponse(Roles role) {
        return new RolesDto.Response(role.getId(), role.getName());
    }

    private static void requireCustomName(String name) {
        if (isBuiltIn(name)) {
            throw new ConflictException("Built-in role names are reserved.");
        }
    }

    private static boolean isBuiltIn(String name) {
        return name != null && BUILT_IN_ROLES.contains(
                name.toUpperCase(Locale.ROOT).replaceFirst("^ROLE_", ""));
    }

    private Roles findEntity(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found " + id));
    }
}
