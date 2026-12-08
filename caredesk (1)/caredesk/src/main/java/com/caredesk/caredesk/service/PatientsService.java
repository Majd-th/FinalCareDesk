
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.PatientsDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;
import com.caredesk.caredesk.mapper.PatientsMapper;
import com.caredesk.caredesk.model.Patients;
import com.caredesk.caredesk.repository.PatientsRepository;
import com.caredesk.caredesk.security.AuthorizationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PatientsService {

    private final PatientsRepository repository;
    private final PatientsMapper mapper;
    private final AuthorizationService authorizationService;

    public PatientsService(
            PatientsRepository repository,
            PatientsMapper mapper,
            AuthorizationService authorizationService) {
        this.repository = repository;
        this.mapper = mapper;
        this.authorizationService = authorizationService;
    }

    // Admin and receptionist can register patients.
    public PatientsDto.Response create(PatientsDto.RegistrationRequest request) {
        authorizationService.requireRole("ADMIN", "RECEPTIONIST");

        if (repository.existsByNationalId(request.getNationalId())) {
            throw new ConflictException(
                    "Patient with National ID " + request.getNationalId() + " already exists.");
        }

        Patients patient = mapper.toEntity(request);
        Patients savedPatient = repository.save(patient);

        return mapper.toResponse(savedPatient, "CREATED", "Patient registered successfully.");
    }

    // Doctors see only patients assigned to them.
    // Admins and receptionists see all patients.
    public List<PatientsDto.Response> findAll() {
        List<Patients> patients;

        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            patients = repository.findAll();
        } else if (authorizationService.hasRole("DOCTOR")) {
            patients = repository.findPatientsByDoctorId(
                    authorizationService.getCurrentUserId());
        } else {
            throw new AccessDeniedException("You are not authorized to view patients.");
        }

        return patients.stream()
                .map(patient -> mapper.toResponse(patient, "ACTIVE", "Retrieved successfully."))
                .toList();
    }

    // A doctor can view an individual patient only if that patient
    // has an appointment assigned to the doctor.
    public PatientsDto.Response findById(Long id) {
        Patients patient = findEntity(id);
        requirePatientReadAccess(patient);

        return mapper.toResponse(patient, "ACTIVE", "Retrieved successfully.");
    }

    // Only admins and receptionists can update patient information.
    public PatientsDto.Response update(Long id, PatientsDto.RegistrationRequest request) {
        authorizationService.requireRole("ADMIN", "RECEPTIONIST");

        Patients patient = findEntity(id);

        patient.setFullName(request.getFullName());
        patient.setPhoneNumber(request.getPhoneNumber());
        patient.setAllergies(request.getAllergies());
        patient.setDateOfBirth(request.getDateOfBirth());

        Patients updatedPatient = repository.save(patient);

        return mapper.toResponse(updatedPatient, "UPDATED", "Patient details updated.");
    }

    // Only administrators can delete patient records.
    public void delete(Long id) {
        authorizationService.requireRole("ADMIN");

        Patients patient = findEntity(id);
        repository.delete(patient);
    }

    private void requirePatientReadAccess(Patients patient) {
        if (authorizationService.hasRole("ADMIN")
                || authorizationService.hasRole("RECEPTIONIST")) {
            return;
        }

        if (authorizationService.hasRole("DOCTOR")) {
            boolean assignedToDoctor = repository
                    .findPatientsByDoctorId(authorizationService.getCurrentUserId())
                    .stream()
                    .anyMatch(assignedPatient -> assignedPatient.getId().equals(patient.getId()));

            if (assignedToDoctor) {
                return;
            }
        }

        throw new AccessDeniedException("You are not authorized to access this patient.");
    }

    public Patients findEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Patient not found " + id));
    }
}
