package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.MedicalNotesDto;
import com.caredesk.caredesk.service.MedicalNotesService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// REST Controller for doctor clinical notes and prescription entries
/** Exposes appointment-linked medical notes under role and appointment access rules. */
@RestController
@RequestMapping("/api/medical-notes")
public class MedicalNotesController {

    // Medical notes service dependency
    private final MedicalNotesService medicalNotesService;

    // Explicit constructor injection
    public MedicalNotesController(MedicalNotesService medicalNotesService) {
        this.medicalNotesService = medicalNotesService;
    }

    // Handles POST requests to /api/medical-notes/appointment/{appointmentId} to log diagnostic notes
    /** Creates a note for an ended, non-cancelled appointment and completes it. */
    @PostMapping("/appointment/{appointmentId}")
    public MedicalNotesDto.Response create(
            // Extracts appointment ID from URL path to link consultation record
            @PathVariable Long appointmentId,
            @Valid
            @RequestBody
            MedicalNotesDto.CreateRequest request) {
        return medicalNotesService.create(appointmentId, request);
    }

    // Handles GET requests to /api/medical-notes listing all consultation notes
    /** Lists medical notes within the caller's access scope. */
    @GetMapping
    public List<MedicalNotesDto.Response> findAll() {
        return medicalNotesService.findAll();
    }

    // Handles GET requests to /api/medical-notes/{id} retrieving a single note record
    /** Returns a note by its note ID after checking access to its appointment. */
    @GetMapping("/{id}")
    public MedicalNotesDto.Response findById(@PathVariable Long id) {
        return medicalNotesService.findById(id);
    }

    // Handles PUT requests to /api/medical-notes/{id} for updating clinical notes or prescriptions
    /** Updates the diagnosis and prescription on an existing note. */
    @PutMapping("/{id}")
    public MedicalNotesDto.Response update(
            @PathVariable Long id,
            @Valid
            @RequestBody
            MedicalNotesDto.CreateRequest request) {
        return medicalNotesService.update(id, request);
    }

    // Handles DELETE requests to /api/medical-notes/{id} removing a consultation note entry
    /** Removes a medical note through the administrator-only service operation. */
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        medicalNotesService.delete(id);
    }
}
