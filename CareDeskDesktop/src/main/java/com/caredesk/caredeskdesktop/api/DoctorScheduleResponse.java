
package com.caredesk.caredeskdesktop.api;

import java.time.LocalTime;

public record DoctorScheduleResponse(
        Long id,
        Long doctorId,
        String dayOfWeek,
        LocalTime startTime,
        LocalTime endTime
) {
}
