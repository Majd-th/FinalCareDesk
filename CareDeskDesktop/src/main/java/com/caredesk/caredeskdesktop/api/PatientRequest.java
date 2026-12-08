package com.caredesk.caredeskdesktop.api;

import java.time.LocalDate;

public record PatientRequest(String nationalId,
                             String fullName, LocalDate dateOfBirth,
                             String phoneNumber,
                             String allergies) {
}
