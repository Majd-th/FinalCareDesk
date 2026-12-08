package com.caredesk.caredesk.mapper;

import com.caredesk.caredesk.dto.MedicalNotesDto;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.model.MedicalNotes;
import org.springframework.stereotype.Component;

@Component
public class MedicalNotesMapper {
    /**
     * Builds an unsaved note associated with an appointment.
     * @param request diagnosis and optional prescription
     * @param appointment appointment to which the note belongs
     * @return the new note, or null when the request is null
     */
    public MedicalNotes toEntity(MedicalNotesDto.CreateRequest request, Appointments appointment) {
        if (request == null) return null;
        return MedicalNotes.builder()
                .appointment(appointment)
                .diagnosis(request.getDiagnosis())
                .prescription(request.getPrescription())
                .build();
    }

    /**
     * Projects a note with its appointment's current status.
     * @param entity note to project
     * @return the client-visible note, or null when the entity is null
     */
    public MedicalNotesDto.Response toResponse(MedicalNotes entity) {
        if (entity == null) return null;
        return MedicalNotesDto.Response.builder()
                .noteId(entity.getId())
                .appointmentId(entity.getAppointment() != null ? entity.getAppointment().getId() : null)
                .diagnosis(entity.getDiagnosis())
                .prescription(entity.getPrescription())
                .newStatus(entity.getAppointment() != null ? entity.getAppointment().getStatus() : null)
                .build();
    }
}

