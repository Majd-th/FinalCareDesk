package com.caredesk.caredesk.repository;


import com.caredesk.caredesk.model.Roles;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RolesRepository extends JpaRepository<Roles, Integer> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from Roles r order by r.id")
    java.util.List<Roles> lockRolesForUserManagement();

    // Finds a role by name (e.g., "DOCTOR", "RECEPTIONIST", "ROLE_ADMIN")
    Optional<Roles> findByName(String name);

    // Checks if a role exists before attempting database seeding
    boolean existsByName(String name);
}

