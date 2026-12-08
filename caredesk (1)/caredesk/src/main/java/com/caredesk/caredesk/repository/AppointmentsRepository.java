
package com.caredesk.caredesk.repository;

import com.caredesk.caredesk.model.Appointments;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface AppointmentsRepository extends JpaRepository<Appointments, Long> {

    List<Appointments> findByDoctorId(Long doctorId);

    List<Appointments> findByDoctorIdAndStatus(Long doctorId, String status);

    /**
     * Finds scheduled appointments that could overlap with the requested time.
     * The current appointment is excluded when appointmentId is provided.
     */
    @Query("""
            SELECT a FROM Appointments a
            WHERE a.doctor.id = :doctorId
            AND a.status = 'SCHEDULED'
            AND (:appointmentId IS NULL OR a.id <> :appointmentId)
            AND :endTime > a.appointmentTime
            """)
    List<Appointments> findPotentialConflicts(
            @Param("doctorId") Long doctorId,
            @Param("endTime") OffsetDateTime endTime,
            @Param("appointmentId") Long appointmentId
    );

    /**
     * Filters potential conflicts using the complete appointment duration.
     */
    default List<Appointments> findConflictingAppointments(
            Long doctorId,
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            Long appointmentId) {

        return findPotentialConflicts(doctorId, endTime, appointmentId)
                .stream()
                .filter(existing ->
                        startTime.isBefore(
                                existing.getAppointmentTime()
                                        .plusMinutes(existing.getDurationMinutes())
                        )
                )
                .toList();
    }

    /**
     * Finds scheduled appointments within a specified time window.
     */
    @Query("""
            SELECT a FROM Appointments a
            WHERE a.status = 'SCHEDULED'
            AND a.appointmentTime >= :startTime
            AND a.appointmentTime < :endTime
            ORDER BY a.appointmentTime ASC
            """)
    List<Appointments> findUpcomingAppointments(
            @Param("startTime") OffsetDateTime startTime,
            @Param("endTime") OffsetDateTime endTime
    );
}

