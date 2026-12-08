
package com.caredesk.caredesk.repository;

import com.caredesk.caredesk.model.Users;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UsersRepository extends JpaRepository<Users, Long> {

    Optional<Users> findByEmail(String email);

    boolean existsByEmail(String email);

    List<Users> findByActiveTrueAndRole_NameIn(List<String> names);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    boolean existsByEmailIgnoreCase(String email);

    long countByActiveTrueAndRole_NameIn(List<String> names);

    // Locks the doctor's database row until the current transaction finishes.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Users u WHERE u.id = :doctorId")
    Optional<Users> findByIdForUpdate(@Param("doctorId") Long doctorId);
}

