
package com.caredesk.caredeskdesktop.api;

import java.time.LocalDate;

public record PatientResponse(
        Long patientId,
        String nationalId,
        String fullName,
        LocalDate dateOfBirth,
        String phoneNumber,
        String allergies,
        String status,
        String message
) {
}
