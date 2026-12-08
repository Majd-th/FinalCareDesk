package com.caredesk.caredeskdesktop.api;

import java.time.OffsetDateTime;

/** Appointment data and the version to send with the next status update. */
public record AppointmentResponse(Long id,
                                  Long patientId,
                                  String patientName,
                                  Long doctorId,
                                  String doctorName,
                                  OffsetDateTime appointmentTime,
                                  Integer durationMinutes,
                                  String status,
                                  Long version){
}
