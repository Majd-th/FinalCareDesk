package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.DoctorSchedulesDto;
import com.caredesk.caredesk.service.DoctorSchedulesService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

/** Exposes REST schedule reads and staff schedule management. */
@RestController
@RequestMapping("/api/doctor-schedules")
public class DoctorSchedulesController {
    private final DoctorSchedulesService service;
    public DoctorSchedulesController(DoctorSchedulesService service) { this.service = service; }

    /** Lists visible schedules, restricted to the caller's schedules for doctors. */
    @GetMapping
    public List<DoctorSchedulesDto.Response> getAllSchedules() { return service.findAll(); }

    /** Looks up one schedule after checking access to its doctor. */
    @GetMapping("/{id}")
    public DoctorSchedulesDto.Response getScheduleById(@PathVariable Long id) { return service.findById(id); }

    /** Creates a schedule and returns HTTP 201. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DoctorSchedulesDto.Response createSchedule(@Valid @RequestBody DoctorSchedulesDto.Request request) {
        return service.create(request);
    }
    /** Updates a schedule after validating its doctor and working hours. */
    @PutMapping("/{id}")
    public DoctorSchedulesDto.Response updateSchedule(@PathVariable Long id,
                                                     @Valid @RequestBody DoctorSchedulesDto.Request request) {
        return service.update(id, request);
    }
    /** Removes a schedule and returns HTTP 204. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable Long id) {
        service.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}

