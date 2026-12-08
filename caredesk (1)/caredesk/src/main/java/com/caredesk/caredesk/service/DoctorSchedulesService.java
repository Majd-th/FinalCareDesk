
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.DoctorSchedulesDto;
import com.caredesk.caredesk.exception.*;
import com.caredesk.caredesk.mapper.DoctorSchedulesMapper;
import com.caredesk.caredesk.model.DoctorSchedules;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.DoctorSchedulesRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import com.caredesk.caredesk.security.AuthorizationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/** Shares authorized doctor-schedule queries and schedule management across transports. */
@Service
@Transactional(readOnly = true)
public class DoctorSchedulesService {

    private final DoctorSchedulesRepository repository;
    private final UsersRepository users;
    private final DoctorSchedulesMapper mapper;
    private final AuthorizationService authorizationService;

    public DoctorSchedulesService(
            DoctorSchedulesRepository repository,
            UsersRepository users,
            DoctorSchedulesMapper mapper,
            AuthorizationService authorizationService) {
        this.repository = repository;
        this.users = users;
        this.mapper = mapper;
        this.authorizationService = authorizationService;
    }

    // Doctors can only view their own schedules.
    /** Returns one doctor's schedules after enforcing the caller's role and ownership. */
    public List<DoctorSchedulesDto.Response> findByDoctorId(Long doctorId) {
        requireScheduleAccess(doctorId);

        return repository.findByDoctorId(doctorId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    // Admins and receptionists see all schedules; doctors see their own.
    /** Lists all schedules for admin and reception, or only the caller's schedules for doctors. */
    public List<DoctorSchedulesDto.Response> findAll() {
        List<DoctorSchedules> schedules;

        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            schedules = repository.findAll();
        } else if (authorizationService.hasRole("DOCTOR")) {
            schedules = repository.findByDoctorId(
                    authorizationService.getCurrentUserId());
        } else {
            throw new AccessDeniedException("You are not authorized to view schedules.");
        }

        return schedules.stream()
                .map(mapper::toResponse)
                .toList();
    }

    /** Returns a schedule after checking access to its doctor. */
    public DoctorSchedulesDto.Response findById(Long id) {
        DoctorSchedules schedule = findEntity(id);
        requireScheduleAccess(schedule.getDoctor().getId());

        return mapper.toResponse(schedule);
    }

    @Transactional
    /** Adds a validated working-hours entry for a user with the doctor role. */
    public DoctorSchedulesDto.Response create(DoctorSchedulesDto.Request request) {
        return save(new DoctorSchedules(), request);
    }

    @Transactional
    /** Updates a doctor's working-hours entry under the schedule validation rules. */
    public DoctorSchedulesDto.Response update(
            Long id,
            DoctorSchedulesDto.Request request) {

        DoctorSchedules schedule = findEntity(id);

        // Check ownership of the existing schedule first.
        requireScheduleAccess(schedule.getDoctor().getId());

        // save() also checks ownership of the requested target doctor.
        return save(schedule, request);
    }

    private DoctorSchedulesDto.Response save(
            DoctorSchedules schedule,
            DoctorSchedulesDto.Request request) {

        if (!request.getStartTime().isBefore(request.getEndTime())) {
            throw new InvalidScheduleException(
                    "Start time must be earlier than end time");
        }

        Users doctor = users.findById(request.getDoctorId())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Doctor not found " + request.getDoctorId()));

        if (doctor.getRole() == null
                || !"DOCTOR".equals(doctor.getRole().getName())) {
            throw new InvalidScheduleException(
                    "The referenced user must have the DOCTOR role");
        }

        // Prevent doctors from creating or moving schedules to another doctor.
        requireScheduleAccess(doctor.getId());

        boolean overlaps = repository
                .findByDoctorIdAndDayOfWeek(
                        doctor.getId(), request.getDayOfWeek().name())
                .stream()
                .filter(existing ->
                        !Objects.equals(existing.getId(), schedule.getId()))
                .anyMatch(existing ->
                        request.getStartTime().isBefore(existing.getEndTime())
                                && request.getEndTime().isAfter(existing.getStartTime()));

        if (overlaps) {
            throw new ConflictException(
                    "Doctor already has an overlapping schedule on this day");
        }

        mapper.updateEntity(request, doctor, schedule);

        return mapper.toResponse(repository.save(schedule));
    }

    @Transactional
    public void deleteById(Long id) {
        DoctorSchedules schedule = findEntity(id);
        requireScheduleAccess(schedule.getDoctor().getId());

        repository.delete(schedule);
    }

    private void requireScheduleAccess(Long doctorId) {
        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            return;
        }

        if (authorizationService.hasRole("DOCTOR")) {
            authorizationService.requireDoctorOwnership(doctorId);
            return;
        }

        throw new AccessDeniedException(
                "You are not authorized to manage this schedule.");
    }

    private DoctorSchedules findEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Schedule not found " + id));
    }
}
