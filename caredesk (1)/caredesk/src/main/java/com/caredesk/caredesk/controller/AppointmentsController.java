package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.service.AppointmentsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Appointment booking and status endpoints. Access is scoped by the appointment service. */
@RestController
@RequestMapping("/api/appointments")
public class AppointmentsController {

    // Appointment service dependency
    private final AppointmentsService appointmentsService;

    // Explicit constructor injection
    public AppointmentsController(AppointmentsService appointmentsService) {
        this.appointmentsService = appointmentsService;
    }

    /** Books an appointment after validating the doctor's schedule and conflicts. */
    @PostMapping
    public AppointmentsDto.Response create(
            @Valid
            @RequestBody
            AppointmentsDto.BookingRequest request) {
        return appointmentsService.create(request);
    }

    /** Lists appointments visible to administrative and reception staff. */
    @GetMapping
    public List<AppointmentsDto.Response> findAll() {
        return appointmentsService.findAll();
    }

    /** Lists the signed-in doctor’s appointments. */
    @GetMapping("/me")
    public List<AppointmentsDto.Response> findMyAppointments() {
        return appointmentsService.findMyAppointments();
    }

    /** Retrieves a booking subject to the caller's access rights. */
    @GetMapping("/{id}")
    public AppointmentsDto.Response findById(@PathVariable Long id) {
        return appointmentsService.findById(id);
    }

    /** Lists appointments for the requested doctor and status, subject to access checks. */
    @GetMapping("/doctor/{doctorId}")
    public List<AppointmentsDto.Response> findByDoctorIdAndStatus(
            @PathVariable Long doctorId,
            // Extracts query string status filter
            @RequestParam String status) {
        return appointmentsService.findByDoctorIdAndStatus(doctorId, status);
    }

    /** Applies a validated JSON status change and returns the new optimistic-lock version. */
    @PatchMapping("/{id}/status")
    public AppointmentsDto.Response updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody AppointmentsDto.StatusUpdateRequest request) {

        return appointmentsService.updateStatus(id, request);
    }

    /** Removes a booking under the service's authorization and integrity checks. */
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        appointmentsService.delete(id);
    }
}

