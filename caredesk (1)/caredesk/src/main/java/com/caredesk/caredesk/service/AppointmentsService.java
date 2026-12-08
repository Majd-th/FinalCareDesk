
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.InvalidAppointmentStatusException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;
import com.caredesk.caredesk.mapper.AppointmentsMapper;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.model.Patients;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.AppointmentsRepository;
import com.caredesk.caredesk.repository.DoctorSchedulesRepository;
import com.caredesk.caredesk.repository.PatientsRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import com.caredesk.caredesk.security.AuthorizationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
/** Coordinates booking and status transitions with doctor-row locking, availability checks, and version checks. */
@Service
public class AppointmentsService {

    private final AppointmentsRepository repository;
    private final PatientsRepository patientRepository;
    private final UsersRepository userRepository;
    private final AppointmentsMapper mapper;
    private final DoctorSchedulesRepository schedulesRepository;
    private final AuthorizationService authorizationService;

    @PersistenceContext
    private EntityManager entityManager;

    public AppointmentsService(
            AppointmentsRepository repository,
            PatientsRepository patientRepository,
            UsersRepository userRepository,
            AppointmentsMapper mapper,
            DoctorSchedulesRepository schedulesRepository,AuthorizationService authorizationService) {

        this.repository = repository;
        this.patientRepository = patientRepository;
        this.userRepository = userRepository;
        this.mapper = mapper;
        this.schedulesRepository = schedulesRepository;
        this.authorizationService = authorizationService;
    }

    /**
     * Creates an appointment after validating the patient, doctor,
     * working schedule, and appointment conflicts.
     *
     * @param request validated booking details
     * @return committed appointment data and its current version
     * @throws ResourceNotFoundException if the patient or doctor is missing
     * @throws ConflictException if the doctor or requested time is unavailable
     */
    @Transactional
    public AppointmentsDto.Response create(AppointmentsDto.BookingRequest request) {
        authorizationService.requireRole("ADMIN", "RECEPTIONIST");
        // Verify that the patient exists.
        Patients patient = patientRepository.findById(request.getPatientId())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Patient not found " + request.getPatientId()
                        )
                );

        // Lock the doctor to serialize booking operations for this doctor.
        Users doctor = userRepository.findByIdForUpdate(request.getDoctorId())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Doctor not found " + request.getDoctorId()
                        )
                );
        if (!doctor.isActive()) {
            throw new ConflictException.InvalidState("The selected doctor account is inactive.");
        }

        OffsetDateTime startTime = request.getAppointmentTime();
        OffsetDateTime endTime =
                startTime.plusMinutes(request.getDurationMinutes());

        // Retrieve the doctor's working schedule.
        var schedules = schedulesRepository.findByDoctorId(request.getDoctorId());

        if (schedules.isEmpty()) {
            throw new ConflictException.InvalidState(
                    "Doctor has no working schedule configured."
            );
        }

        // Convert appointment times to the application's local time zone.
        var localStart = startTime.atZoneSameInstant(ZoneId.systemDefault());
        var localEnd = endTime.atZoneSameInstant(localStart.getZone());

        // Ensure the appointment fits completely within a working schedule.
        boolean withinSchedule = schedules.stream().anyMatch(schedule ->
                schedule.getDayOfWeek().equals(localStart.getDayOfWeek().name())
                        && localStart.toLocalDate().equals(localEnd.toLocalDate())
                        && !localStart.toLocalTime().isBefore(schedule.getStartTime())
                        && !localEnd.toLocalTime().isAfter(schedule.getEndTime())
        );

        if (!withinSchedule) {
            throw new ConflictException.InvalidState(
                    "Appointment must fit completely within the doctor's working hours."
            );
        }

        // Check for overlapping appointments.
        // Null means this is a new appointment, so there is no ID to exclude.
        List<Appointments> conflicts =
                repository.findConflictingAppointments(
                        request.getDoctorId(),
                        startTime,
                        endTime,
                        null
                );

        if (!conflicts.isEmpty()) {
            throw new ConflictException(
                    "Doctor ID " + request.getDoctorId()
                            + " already has a scheduled appointment during this time window."
            );
        }

        // Convert the request DTO into an entity and save it.
        Appointments appointment = mapper.toEntity(request, patient, doctor);

        Appointments savedAppointment = repository.saveAndFlush(appointment);

        return mapper.toResponse(savedAppointment);
    }

    /**
     * Retrieves all appointments.
     */
    @Transactional(readOnly = true)
    public List<AppointmentsDto.Response> findAll() {
        authorizationService.requireRole("ADMIN", "RECEPTIONIST");
        return repository.findAll()
                .stream()
                .map(mapper::toResponse)
                .toList();
    }
    private void requireAppointmentReadAccess(Long doctorId) {
        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            return;
        }

        authorizationService.requireDoctorOwnership(doctorId);
    }
    /**
     * Retrieves an appointment by its ID.
     */
    @Transactional(readOnly = true)
    public AppointmentsDto.Response findById(Long id) {

        Appointments appointment = findEntity(id);
        requireAppointmentReadAccess(appointment.getDoctor().getId());
        return mapper.toResponse(appointment);
    }

    /**
     * Retrieves appointments belonging to a doctor with a specific status.
     */
    @Transactional(readOnly = true)
    public List<AppointmentsDto.Response> findByDoctorIdAndStatus(
            Long doctorId,
            String status) {
        requireAppointmentReadAccess(doctorId);
        return repository.findByDoctorIdAndStatus(doctorId, status)
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    /**
     * Retrieves all appointments belonging to a doctor.
     */
    @Transactional(readOnly = true)
    public List<AppointmentsDto.Response> findByDoctorId(Long doctorId) {
        requireAppointmentReadAccess(doctorId);
        return repository.findByDoctorId(doctorId)
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AppointmentsDto.Response> findMyAppointments() {
        authorizationService.requireRole("DOCTOR");
        return findByDoctorId(authorizationService.getCurrentUserId());
    }

    /**
     * Updates an appointment's status while checking its version,
     * doctor's schedule, and possible overlapping appointments.
     *
     * @param id appointment identifier
     * @param request requested status and the client's last known version
     * @return updated appointment data and its current version
     * @throws InvalidAppointmentStatusException if the status is unsupported
     * @throws ConflictException if the version is stale or the transition conflicts with current data
     * @throws ResourceNotFoundException if the appointment or doctor is missing
     */
    @Transactional
    public AppointmentsDto.Response updateStatus(
            Long id,
            AppointmentsDto.StatusUpdateRequest request) {

        String status = request.getStatus().trim().toUpperCase(Locale.ROOT);
        if (!List.of("SCHEDULED", "COMPLETED", "CANCELLED").contains(status)) {
            throw new InvalidAppointmentStatusException();
        }

        // Load the appointment to identify its doctor.
        Appointments appointment = findEntity(id);
        Long doctorId = appointment.getDoctor().getId();

        // Acquire the same doctor lock used during appointment creation.
        userRepository.findByIdForUpdate(doctorId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Doctor not found " + doctorId
                        )
                );

        // Refresh the appointment after obtaining the doctor lock.
        entityManager.refresh(appointment);

        authorizationService.requireAppointmentStatusPermission(doctorId, status);

        // Only an authorized caller should learn whether the version is stale.
        if (!Objects.equals(appointment.getVersion(), request.getVersion())) {
            throw new ConflictException.StaleVersion(
                    "Appointment was modified by another user. Please refresh and try again."
            );
        }
        // Prevent completing an appointment before its scheduled end.
        if ("COMPLETED".equals(status)
                && OffsetDateTime.now().isBefore(
                appointment.getAppointmentTime()
                        .plusMinutes(appointment.getDurationMinutes()))) {

            throw new ConflictException.InvalidState(
                    "Appointment cannot be completed before its scheduled end time."
            );
        }

        // When restoring an appointment to SCHEDULED, validate its availability.
        if ("SCHEDULED".equals(status)) {

            OffsetDateTime startTime = appointment.getAppointmentTime();

            OffsetDateTime endTime = startTime.plusMinutes(
                    appointment.getDurationMinutes()
            );

            var schedules = schedulesRepository.findByDoctorId(doctorId);

            if (schedules.isEmpty()) {
                throw new ConflictException.InvalidState(
                        "Doctor has no working schedule configured."
                );
            }

            var localStart = startTime.atZoneSameInstant(ZoneId.systemDefault());
            var localEnd = endTime.atZoneSameInstant(localStart.getZone());

            boolean withinSchedule = schedules.stream().anyMatch(schedule ->
                    schedule.getDayOfWeek().equals(localStart.getDayOfWeek().name())
                            && localStart.toLocalDate().equals(localEnd.toLocalDate())
                            && !localStart.toLocalTime().isBefore(schedule.getStartTime())
                            && !localEnd.toLocalTime().isAfter(schedule.getEndTime())
            );

            if (!withinSchedule) {
                throw new ConflictException.InvalidState(
                        "Appointment no longer fits the doctor's working hours."
                );
            }

            // Check for overlapping appointments, excluding this appointment.
            List<Appointments> conflicts =
                    repository.findConflictingAppointments(
                            doctorId,
                            startTime,
                            endTime,
                            id
                    );

            if (!conflicts.isEmpty()) {
                throw new ConflictException(
                        "Cannot schedule this appointment because the doctor "
                                + "already has another appointment during this time."
                );
            }
        }

        appointment.setStatus(status);

        // Flush updates now so JPA checks optimistic locking
        // and increments the version before creating the response.
        repository.flush();

        return mapper.toResponse(appointment);
    }

    /**
     * Deletes an appointment by its ID.
     */
    @Transactional
    public void delete(Long id) {
        authorizationService.requireRole("ADMIN", "RECEPTIONIST");
        Appointments appointment = findEntity(id);

        repository.delete(appointment);
    }

    /**
     * Finds an appointment entity or throws an exception if it does not exist.
     */
    public Appointments findEntity(Long id) {

        return repository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Appointment not found " + id
                        )
                );
    }
}



