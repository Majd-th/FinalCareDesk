package com.caredesk.caredesk.mapper;

import com.caredesk.caredesk.dto.PatientsDto;
import com.caredesk.caredesk.model.Patients;
import org.springframework.stereotype.Component;

@Component
public class PatientsMapper {
    /**
     * Builds a patient entity without persisting it.
     * @param request validated patient registration fields
     * @return the new patient, or null when the request is null
     */
    public Patients toEntity(PatientsDto.RegistrationRequest request) {
        if (request == null) return null;
        return Patients.builder()
                .nationalId(request.getNationalId())
                .fullName(request.getFullName())
                .dateOfBirth(request.getDateOfBirth())
                .phoneNumber(request.getPhoneNumber())
                .allergies(request.getAllergies())
                .build();
    }

    /**
     * Projects a patient and attaches the caller's operation feedback.
     * @param entity patient record to project
     * @param status operation status exposed to the client
     * @param message human-readable operation result
     * @return the response, or null when the entity is null
     */
    public PatientsDto.Response toResponse(Patients entity, String status, String message) {
        if (entity == null) return null;
        return PatientsDto.Response.builder()
                .patientId(entity.getId())
                .nationalId(entity.getNationalId())
                .fullName(entity.getFullName())
                .dateOfBirth(entity.getDateOfBirth())
                .phoneNumber(entity.getPhoneNumber())
                .allergies(entity.getAllergies())
                .status(status)
                .message(message)
                .build();
    }
}

