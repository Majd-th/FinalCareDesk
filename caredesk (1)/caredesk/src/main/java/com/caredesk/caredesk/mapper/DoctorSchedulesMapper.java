package com.caredesk.caredesk.mapper;

import com.caredesk.caredesk.dto.DoctorSchedulesDto;
import com.caredesk.caredesk.model.DoctorSchedules;
import com.caredesk.caredesk.model.Users;
import org.springframework.stereotype.Component;

@Component
public class DoctorSchedulesMapper {
    /**
     * Applies the requested working hours to the supplied schedule.
     * @param request validated day and time range
     * @param doctor doctor resolved by the service
     * @param schedule mutable schedule to populate
     */
    public void updateEntity(DoctorSchedulesDto.Request request, Users doctor, DoctorSchedules schedule) {
        schedule.setDoctor(doctor);
        schedule.setDayOfWeek(request.getDayOfWeek().name());
        schedule.setStartTime(request.getStartTime());
        schedule.setEndTime(request.getEndTime());
    }
    /**
     * Projects a doctor's working-hours entry.
     * @param schedule schedule with the doctor association available
     * @return schedule details including the doctor ID
     */
    public DoctorSchedulesDto.Response toResponse(DoctorSchedules schedule) {
        return DoctorSchedulesDto.Response.builder()
                .id(schedule.getId()).doctorId(schedule.getDoctor().getId())
                .dayOfWeek(schedule.getDayOfWeek()).startTime(schedule.getStartTime())
                .endTime(schedule.getEndTime()).build();
    }
}

