
package com.caredesk.caredesk.repository;

import com.caredesk.caredesk.model.MedicalNotes;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MedicalNotesRepository extends JpaRepository<MedicalNotes, Long> {

    Optional<MedicalNotes> findByAppointmentId(Long appointmentId);

    @Query("""
            SELECT n
            FROM MedicalNotes n
            WHERE n.appointment.doctor.id = :doctorId
            """)
    List<MedicalNotes> findByDoctorId(@Param("doctorId") Long doctorId);
}
