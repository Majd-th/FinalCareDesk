package com.caredesk.caredesk.repository;


import com.caredesk.caredesk.model.DoctorSchedules;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DoctorSchedulesRepository extends JpaRepository<DoctorSchedules, Long> {

    // Fetches all active shifts for a specific doctor
    List<DoctorSchedules> findByDoctorId(Long doctorId);

    // Checks if doctor has a shift on a specific day of the week (e.g., "MONDAY")
    List<DoctorSchedules> findByDoctorIdAndDayOfWeek(Long doctorId, String dayOfWeek);
}
