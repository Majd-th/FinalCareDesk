
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.mapper.AppointmentsMapper;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.model.DoctorSchedules;
import com.caredesk.caredesk.model.Patients;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.AppointmentsRepository;
import com.caredesk.caredesk.repository.DoctorSchedulesRepository;
import com.caredesk.caredesk.repository.PatientsRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import com.caredesk.caredesk.security.AuthorizationService;
import jakarta.persistence.EntityManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentsServiceTest {

    @Mock
    private AuthorizationService authorizationService;

    @Mock
    private EntityManager entityManager;

    @Mock
    private AppointmentsRepository repository;

    @Mock
    private PatientsRepository patientRepository;

    @Mock
    private UsersRepository userRepository;

    @Mock
    private AppointmentsMapper mapper;

    @Mock
    private DoctorSchedulesRepository schedulesRepository;

    @InjectMocks
    private AppointmentsService appointmentsService;

    private Patients patient;
    private Users doctor;
    private Appointments appointment;
    private AppointmentsDto.BookingRequest request;

    @BeforeEach
    void setUp() {

        patient = new Patients();
        patient.setId(1L);

        doctor = new Users();
        doctor.setId(2L);

        request = AppointmentsDto.BookingRequest.builder()
                .patientId(1L)
                .doctorId(2L)
                .appointmentTime(
                        OffsetDateTime.now()
                                .withHour(10)
                                .withMinute(0)
                                .withSecond(0)
                                .withNano(0)
                                .with( java.time.temporal.TemporalAdjusters.next(
                                        java.time.DayOfWeek.MONDAY))
                )
                .durationMinutes(60)
                .build();

        appointment = Appointments.builder()
                .patient(patient)
                .doctor(doctor)
                .appointmentTime(request.getAppointmentTime())
                .durationMinutes(60)
                .status("SCHEDULED")
                .build();
    }

    @Test
    void createAppointmentSuccessfully() {

        // Arrange: simulate existing patient and doctor.
        when(patientRepository.findById(1L))
                .thenReturn(Optional.of(patient));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        // Arrange: doctor works Monday from 09:00 to 17:00.
        String day = request.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        // No overlapping appointment exists.
        when(repository.findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                isNull()
        )).thenReturn(List.of());

        // Arrange: mapper and repository save behavior.
        when(mapper.toEntity(request, patient, doctor))
                .thenReturn(appointment);

        when(repository.saveAndFlush(appointment))
                .thenReturn(appointment);

        AppointmentsDto.Response expectedResponse =
                AppointmentsDto.Response.builder()
                        .id(10L)
                        .patientId(1L)
                        .doctorId(2L)
                        .appointmentTime(request.getAppointmentTime())
                        .durationMinutes(60)
                        .status("SCHEDULED")
                        .version(0L)
                        .build();

        when(mapper.toResponse(appointment))
                .thenReturn(expectedResponse);

        // Act: call the service.
        AppointmentsDto.Response result =
                appointmentsService.create(request);

        // Assert: verify returned data.
        assertNotNull(result);
        assertEquals(10L, result.getId());
        assertEquals(1L, result.getPatientId());
        assertEquals(2L, result.getDoctorId());
        assertEquals("SCHEDULED", result.getStatus());

        // Verify that the appointment was saved.
        verify(repository).saveAndFlush(appointment);
    }

    @Test
    void createAppointmentShouldRejectOverlappingAppointment() {

        when(patientRepository.findById(1L))
                .thenReturn(Optional.of(patient));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = request.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        // Simulate an existing appointment that overlaps.
        Appointments existingAppointment = new Appointments();

        when(repository.findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                isNull()
        )).thenReturn(List.of(existingAppointment));

        // The service must reject this booking.
        assertThrows(
                com.caredesk.caredesk.exception.ConflictException.class,
                () -> appointmentsService.create(request)
        );

        // Verify that no new appointment was saved.
        verify(repository, never()).saveAndFlush(any(Appointments.class));
    }

    @Test
    void createAppointmentShouldAllowNonOverlappingAppointment() {

        when(patientRepository.findById(1L))
                .thenReturn(Optional.of(patient));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = request.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        // No overlapping appointments exist.
        when(repository.findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                isNull()
        )).thenReturn(List.of());

        when(mapper.toEntity(request, patient, doctor))
                .thenReturn(appointment);

        when(repository.saveAndFlush(appointment))
                .thenReturn(appointment);

        when(mapper.toResponse(appointment))
                .thenReturn(AppointmentsDto.Response.builder()
                        .id(11L)
                        .status("SCHEDULED")
                        .build());

        AppointmentsDto.Response result =
                appointmentsService.create(request);

        assertNotNull(result);
        assertEquals("SCHEDULED", result.getStatus());

        verify(repository).saveAndFlush(appointment);
    }

    @Test
    void createAppointmentShouldRejectBookingOutsideWorkingHours() {

        when(patientRepository.findById(1L))
                .thenReturn(Optional.of(patient));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = request.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        // Move appointment to 17:00, outside the available schedule.
        request.setAppointmentTime(
                request.getAppointmentTime().withHour(17)
        );

        assertThrows(
                com.caredesk.caredesk.exception.ConflictException.class,
                () -> appointmentsService.create(request)
        );

        // Conflict checking and saving must not happen.
        verify(repository, never()).findConflictingAppointments(
                anyLong(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                isNull()
        );

        verify(repository, never()).saveAndFlush(any(Appointments.class));
    }
    @Test
    void createAppointmentShouldRejectBookingWhenDoctorHasNoSchedule() {

        when(patientRepository.findById(1L))
                .thenReturn(Optional.of(patient));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of());

        assertThrows(
                com.caredesk.caredesk.exception.ConflictException.class,
                () -> appointmentsService.create(request)
        );

        // No schedule means no conflict check and no booking.
        verify(repository, never()).findConflictingAppointments(
                anyLong(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                isNull()
        );

        verify(repository, never()).saveAndFlush(any(Appointments.class));
    }@Test
    void updateStatusShouldCancelAppointmentSuccessfully() {
        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );
        appointment.setId(10L);
        appointment.setVersion(0L);

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("CANCELLED")
                        .version(0L)
                        .build();

        AppointmentsDto.Response expectedResponse =
                AppointmentsDto.Response.builder()
                        .id(10L)
                        .status("CANCELLED")
                        .version(1L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        when(mapper.toResponse(appointment))
                .thenReturn(expectedResponse);

        AppointmentsDto.Response result =
                appointmentsService.updateStatus(10L, statusRequest);

        assertNotNull(result);
        assertEquals("CANCELLED", result.getStatus());

        assertEquals("CANCELLED", appointment.getStatus());

        verify(entityManager).refresh(appointment);
        verify(repository).flush();

        // Cancelling should not require a schedule or conflict check.
        verify(schedulesRepository, never()).findByDoctorId(anyLong());
        verify(repository, never()).findConflictingAppointments(
                anyLong(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                anyLong()
        );
    }
    @Test
    void updateStatusShouldRestoreCancelledAppointmentSuccessfully() {

        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );

        appointment.setId(10L);
        appointment.setVersion(0L);
        appointment.setStatus("CANCELLED");

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("SCHEDULED")
                        .version(0L)
                        .build();

        AppointmentsDto.Response expectedResponse =
                AppointmentsDto.Response.builder()
                        .id(10L)
                        .status("SCHEDULED")
                        .version(1L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = appointment.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        when(repository.findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                eq(10L)
        )).thenReturn(List.of());

        when(mapper.toResponse(appointment))
                .thenReturn(expectedResponse);

        AppointmentsDto.Response result =
                appointmentsService.updateStatus(10L, statusRequest);

        assertNotNull(result);
        assertEquals("SCHEDULED", result.getStatus());
        assertEquals("SCHEDULED", appointment.getStatus());

        verify(entityManager).refresh(appointment);
        verify(repository).flush();

        // The appointment must exclude itself from conflict checking.
        verify(repository).findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                eq(10L)
        );
    }

    @Test
    void updateStatusShouldRejectStaleVersion() {

        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );

        appointment.setId(10L);
        appointment.setVersion(2L);
        appointment.setStatus("SCHEDULED");

        // Client submits version 1, but the current version is 2.
        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("CANCELLED")
                        .version(1L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        assertThrows(
                ConflictException.class,
                () -> appointmentsService.updateStatus(10L, statusRequest)
        );

        // The appointment must remain unchanged.
        assertEquals("SCHEDULED", appointment.getStatus());

        // No database update should happen.
        verify(repository, never()).flush();

        // The service should refresh before checking the version.
        verify(entityManager).refresh(appointment);
    }
    @Test
    void updateStatusShouldRejectEarlyCompletion() {

        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );

        appointment.setId(10L);
        appointment.setVersion(0L);
        appointment.setStatus("SCHEDULED");

        // Ensure the appointment is scheduled in the future.
        appointment.setAppointmentTime(
                OffsetDateTime.now().plusHours(3)
        );

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("COMPLETED")
                        .version(0L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        assertThrows(
                ConflictException.class,
                () -> appointmentsService.updateStatus(10L, statusRequest)
        );

        // Appointment must remain scheduled.
        assertEquals("SCHEDULED", appointment.getStatus());

        // No update should be persisted.
        verify(repository, never()).flush();

        verify(entityManager).refresh(appointment);
    }

    @Test
    void updateStatusShouldRejectRestorationWhenSlotIsOccupied() {

        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );

        appointment.setId(10L);
        appointment.setVersion(0L);
        appointment.setStatus("CANCELLED");

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("SCHEDULED")
                        .version(0L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = appointment.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        // Another appointment already occupies this time.
        Appointments conflictingAppointment = Appointments.builder()
                .doctor(doctor)
                .appointmentTime(appointment.getAppointmentTime())
                .durationMinutes(60)
                .status("SCHEDULED")
                .build();

        when(repository.findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                eq(10L)
        )).thenReturn(List.of(conflictingAppointment));

        assertThrows(
                ConflictException.class,
                () -> appointmentsService.updateStatus(10L, statusRequest)
        );

        // The original appointment must remain cancelled.
        assertEquals("CANCELLED", appointment.getStatus());

        verify(repository).findConflictingAppointments(
                eq(2L),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                eq(10L)
        );

        verify(repository, never()).flush();
    }

    @Test
    void updateStatusShouldRejectRestorationOutsideWorkingHours() {

        ReflectionTestUtils.setField(
                appointmentsService,
                "entityManager",
                entityManager
        );

        appointment.setId(10L);
        appointment.setVersion(0L);
        appointment.setStatus("CANCELLED");

        // Appointment starts at 17:00, but the doctor finishes at 17:00.
        appointment.setAppointmentTime(
                appointment.getAppointmentTime().withHour(17)
        );

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("SCHEDULED")
                        .version(0L)
                        .build();

        when(repository.findById(10L))
                .thenReturn(Optional.of(appointment));

        when(userRepository.findByIdForUpdate(2L))
                .thenReturn(Optional.of(doctor));

        String day = appointment.getAppointmentTime()
                .atZoneSameInstant(ZoneId.systemDefault())
                .getDayOfWeek()
                .name();

        DoctorSchedules schedule = DoctorSchedules.builder()
                .doctor(doctor)
                .dayOfWeek(day)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .build();

        when(schedulesRepository.findByDoctorId(2L))
                .thenReturn(List.of(schedule));

        assertThrows(
                ConflictException.class,
                () -> appointmentsService.updateStatus(10L, statusRequest)
        );

        assertEquals("CANCELLED", appointment.getStatus());

        // No conflict query or database update should happen.
        verify(repository, never()).findConflictingAppointments(
                anyLong(),
                any(OffsetDateTime.class),
                any(OffsetDateTime.class),
                anyLong()
        );

        verify(repository, never()).flush();
    }

    @Test
    void updateStatusShouldRejectInvalidStatus() {
        appointment.setId(10L);
        appointment.setVersion(0L);
        appointment.setStatus("SCHEDULED");

        AppointmentsDto.StatusUpdateRequest statusRequest =
                AppointmentsDto.StatusUpdateRequest.builder()
                        .status("PENDING")
                        .version(0L)
                        .build();

        assertThrows(
                com.caredesk.caredesk.exception.InvalidAppointmentStatusException.class,
                () -> appointmentsService.updateStatus(10L, statusRequest)
        );

        // Invalid status must not change the appointment.
        assertEquals("SCHEDULED", appointment.getStatus());

        verify(repository, never()).flush();
    }
}


