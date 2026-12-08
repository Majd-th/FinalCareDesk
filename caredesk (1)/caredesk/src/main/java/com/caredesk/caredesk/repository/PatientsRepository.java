
package com.caredesk.caredesk.repository;

import com.caredesk.caredesk.model.Patients;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PatientsRepository extends JpaRepository<Patients, Long> {

    boolean existsByNationalId(String nationalId);

    Optional<Patients> findByNationalId(String nationalId);

    @Query("""
            SELECT DISTINCT p
            FROM Patients p
            JOIN Appointments a ON a.patient.id = p.id
            WHERE a.doctor.id = :doctorId
            """)
    List<Patients> findPatientsByDoctorId(
            @Param("doctorId") Long doctorId
    );
}
