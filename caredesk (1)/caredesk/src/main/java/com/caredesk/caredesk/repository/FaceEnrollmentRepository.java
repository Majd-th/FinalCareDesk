package com.caredesk.caredesk.repository;

import com.caredesk.caredesk.model.FaceEnrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface FaceEnrollmentRepository
        extends JpaRepository<FaceEnrollment, Long> {

    Optional<FaceEnrollment> findByUser_Id(Long userId);

    Optional<FaceEnrollment> findByComprefaceSubjectId(UUID subjectId);

    boolean existsByUser_Id(Long userId);
}
