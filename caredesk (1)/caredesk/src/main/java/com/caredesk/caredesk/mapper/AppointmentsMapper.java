package com.caredesk.caredesk.mapper;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.model.Patients;
import com.caredesk.caredesk.model.Users;
import org.springframework.stereotype.Component;

@Component
public class AppointmentsMapper {
    /**
     * Creates an unsaved scheduled appointment from validated booking data.
     * @param request booking time and duration
     * @param patient resolved patient for the booking
     * @param doctor resolved doctor for the booking
     * @return the new appointment, or null when the request is null
     */
    public Appointments toEntity(AppointmentsDto.BookingRequest request, Patients patient, Users doctor) {
        if (request == null) return null;
        return Appointments.builder()
                .patient(patient)
                .doctor(doctor)
                .appointmentTime(request.getAppointmentTime())
                .durationMinutes(request.getDurationMinutes())
                .status("SCHEDULED")
                .build();
    }

    /**
     * Projects a persisted appointment, including its optimistic-lock version.
     * @param entity appointment with its patient and doctor available for mapping
     * @return the transport-neutral response, or null when the entity is null
     */
    public AppointmentsDto.Response toResponse(Appointments entity) {
        if (entity == null) return null;
        return AppointmentsDto.Response.builder()
                .id(entity.getId())
                .patientId(entity.getPatient() != null ? entity.getPatient().getId() : null)
                .patientName(entity.getPatient() != null ? entity.getPatient().getFullName() : null)
                .doctorId(entity.getDoctor() != null ? entity.getDoctor().getId() : null)
                .doctorName(entity.getDoctor() != null ? entity.getDoctor().getFullName() : null)
                .appointmentTime(entity.getAppointmentTime())
                .durationMinutes(entity.getDurationMinutes())
                .status(entity.getStatus())
                .version(entity.getVersion())
                .build();
    }
}

