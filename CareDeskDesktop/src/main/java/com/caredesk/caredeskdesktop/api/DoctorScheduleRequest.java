
package com.caredesk.caredeskdesktop.api;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record DoctorScheduleRequest(
        Long doctorId,
        DayOfWeek dayOfWeek,
        LocalTime startTime,
        LocalTime endTime
) {
}
