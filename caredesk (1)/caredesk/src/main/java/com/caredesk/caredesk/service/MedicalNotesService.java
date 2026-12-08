
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.MedicalNotesDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;
import com.caredesk.caredesk.mapper.MedicalNotesMapper;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.model.MedicalNotes;
import com.caredesk.caredesk.repository.AppointmentsRepository;
import com.caredesk.caredesk.repository.MedicalNotesRepository;
import com.caredesk.caredesk.security.AuthorizationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

/** Manages appointment notes and enforces access through the associated appointment. */
@Service
public class MedicalNotesService {

    private final MedicalNotesRepository repository;
    private final AppointmentsRepository appointmentRepository;
    private final MedicalNotesMapper mapper;
    private final AuthorizationService authorizationService;

    public MedicalNotesService(
            MedicalNotesRepository repository,
            AppointmentsRepository appointmentRepository,
            MedicalNotesMapper mapper,
            AuthorizationService authorizationService) {
        this.repository = repository;
        this.appointmentRepository = appointmentRepository;
        this.mapper = mapper;
        this.authorizationService = authorizationService;
    }

    /**
     * Saves the note and completes the associated appointment in the same transaction.
     *
     * @param appointmentId identifier of the ended appointment
     * @param request diagnosis and optional prescription
     * @return saved note and updated appointment status
     * @throws ConflictException if the appointment was cancelled or has not ended
     * @throws ResourceNotFoundException if the appointment is missing
     * @throws AccessDeniedException if the caller cannot write a note for the appointment
     */
    // Admins and the assigned doctor can create medical notes.
    @Transactional
    public MedicalNotesDto.Response create(
            Long appointmentId,
            MedicalNotesDto.CreateRequest request) {

        authorizationService.requireRole("ADMIN", "DOCTOR");

        Appointments appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Appointment not found " + appointmentId));

        requireAppointmentAccess(appointment);

        if ("CANCELLED".equals(appointment.getStatus())) {
            throw new ConflictException.InvalidState("Cannot add a medical note to a cancelled appointment.");
        }

        if (OffsetDateTime.now().isBefore(
                appointment.getAppointmentTime().plusMinutes(appointment.getDurationMinutes()))) {
            throw new ConflictException.InvalidState(
                    "Appointment cannot be completed before its scheduled end time.");
        }

        appointment.setStatus("COMPLETED");
        appointmentRepository.save(appointment);

        MedicalNotes note = mapper.toEntity(request, appointment);
        return mapper.toResponse(repository.save(note));
    }

    /** Lists all notes for administrators and receptionists, and assigned appointment notes for doctors. */
    // Admins and receptionists see all notes; doctors see only their own.
    @Transactional(readOnly = true)
    public List<MedicalNotesDto.Response> findAll() {
        List<MedicalNotes> notes;

        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            notes = repository.findAll();
        } else if (authorizationService.hasRole("DOCTOR")) {
            notes = repository.findByDoctorId(
                    authorizationService.getCurrentUserId());
        } else {
            throw new AccessDeniedException("You are not authorized to view medical notes.");
        }

        return notes.stream()
                .map(mapper::toResponse)
                .toList();
    }

    // Receptionists can view notes; doctors only their own.
    public MedicalNotesDto.Response findById(Long id) {
        MedicalNotes note = findEntity(id);
        requireAppointmentAccess(note.getAppointment());
        return mapper.toResponse(note);
    }

    /** Changes the note text after checking write access to its appointment. */
    // Only admins and the assigned doctor can update notes.
    @Transactional
    public MedicalNotesDto.Response update(
            Long id,
            MedicalNotesDto.CreateRequest request) {

        authorizationService.requireRole("ADMIN", "DOCTOR");

        MedicalNotes note = findEntity(id);
        requireAppointmentAccess(note.getAppointment());

        note.setDiagnosis(request.getDiagnosis());
        note.setPrescription(request.getPrescription());

        return mapper.toResponse(repository.save(note));
    }

    // Only administrators can delete medical notes.
    public void delete(Long id) {
        authorizationService.requireRole("ADMIN");

        MedicalNotes note = findEntity(id);
        repository.delete(note);
    }

    private void requireAppointmentAccess(Appointments appointment) {
        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            return;
        }

        if (authorizationService.hasRole("DOCTOR")) {
            authorizationService.requireDoctorOwnership(appointment.getDoctor().getId());
            return;
        }

        throw new AccessDeniedException(
                "You are not authorized to access this medical note.");
    }

    public MedicalNotes findEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Medical note not found " + id));
    }
}
