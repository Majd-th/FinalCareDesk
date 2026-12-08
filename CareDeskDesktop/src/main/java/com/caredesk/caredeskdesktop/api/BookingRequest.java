package com.caredesk.caredeskdesktop.api;

import java.time.OffsetDateTime;

public record BookingRequest(
      Long patientId,
      Long doctorId,
      OffsetDateTime appointmentTime,
        Integer durationMinutes

) {
}
