package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.PatientsDto;
import com.caredesk.caredesk.service.PatientsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// REST Controller for patient registration and medical record management
/** Exposes patient registration and record access with role and ownership checks. */
@RestController
@RequestMapping("/api/patients")
public class PatientsController {

    // Patient service dependency
    private final PatientsService patientsService;

    // Explicit constructor injection
    public PatientsController(PatientsService patientsService) {
        this.patientsService = patientsService;
    }

    // Handles POST requests to /api/patients for registering new patients
    /** Registers patient demographics and contact details. */
    @PostMapping
    public PatientsDto.Response create(
            @Valid
            @RequestBody
            PatientsDto.RegistrationRequest request) {
        return patientsService.create(request);
    }

    // Handles GET requests to /api/patients returning all active patient records
    /** Lists the patient records visible to the caller. */
    @GetMapping
    public List<PatientsDto.Response> findAll() {
        return patientsService.findAll();
    }

    // Handles GET requests to /api/patients/{id} fetching single patient profile
    /** Returns one patient record subject to the service's access rules. */
    @GetMapping("/{id}")
    public PatientsDto.Response findById(@PathVariable Long id) {
        return patientsService.findById(id);
    }

    // Handles PUT requests to /api/patients/{id} updating patient demographics and medical info
    /** Updates the selected patient's demographics and clinical intake details. */
    @PutMapping("/{id}")
    public PatientsDto.Response update(
            @PathVariable Long id,
            @Valid
            @RequestBody
            PatientsDto.RegistrationRequest request) {
        return patientsService.update(id, request);
    }

    // Handles DELETE requests to /api/patients/{id} removing patient record
    /** Requests administrator-only deletion under the service's record integrity checks. */
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        patientsService.delete(id);
    }
}
