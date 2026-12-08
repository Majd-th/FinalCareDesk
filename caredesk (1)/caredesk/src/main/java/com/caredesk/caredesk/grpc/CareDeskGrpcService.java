
package com.caredesk.caredesk.grpc;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.dto.DoctorSchedulesDto;
import com.caredesk.caredesk.dto.MedicalNotesDto;
import com.caredesk.caredesk.dto.PatientsDto;
import com.caredesk.caredesk.security.AuthorizationService;
import com.caredesk.caredesk.security.CustomUserDetails;
import com.caredesk.caredesk.security.JwtGrpcInterceptor;
import com.caredesk.caredesk.service.AppointmentsService;
import com.caredesk.caredesk.service.DoctorSchedulesService;
import com.caredesk.caredesk.service.MedicalNotesService;
import com.caredesk.caredesk.service.PatientsService;
import com.caredesk.caredesk.service.UsersService;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;

import org.springframework.grpc.server.service.GrpcService;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Supplier;

/** Exposes authenticated staff workflows and doctor-owned schedule and appointment RPCs. */
@GrpcService
public class CareDeskGrpcService
        extends CareDeskGrpcServiceGrpc.CareDeskGrpcServiceImplBase {

    private final DoctorSchedulesService doctorSchedulesService;
    private final AppointmentsService appointmentsService;

    private final UsersService usersService;
    private final PatientsService patientsService;
    private final MedicalNotesService medicalNotesService;
    private final AuthorizationService authorizationService;

    public CareDeskGrpcService(
            DoctorSchedulesService doctorSchedulesService,
            AppointmentsService appointmentsService,
            UsersService usersService,
            PatientsService patientsService,
            MedicalNotesService medicalNotesService,
            AuthorizationService authorizationService
    ) {
        this.doctorSchedulesService = doctorSchedulesService;
        this.appointmentsService = appointmentsService;
        this.usersService = usersService;
        this.patientsService = patientsService;
        this.medicalNotesService = medicalNotesService;
        this.authorizationService = authorizationService;
    }

    // Ensures the authenticated doctor can only access their own records.
    private void authorizeDoctor(long requestedDoctorId) {

        if (requestedDoctorId <= 0) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("Doctor ID must be positive.")
                    .asRuntimeException();
        }

        CustomUserDetails currentUser =
                JwtGrpcInterceptor.CURRENT_USER.get();

        if (currentUser == null) {
            throw Status.UNAUTHENTICATED
                    .withDescription("Authentication is required.")
                    .asRuntimeException();
        }

        boolean isDoctor = currentUser.getAuthorities()
                .stream()
                .anyMatch(authority ->
                        authority.getAuthority().equals("ROLE_DOCTOR"));

        if (!isDoctor) {
            throw Status.PERMISSION_DENIED
                    .withDescription("Doctor role is required.")
                    .asRuntimeException();
        }

        if (!currentUser.getId().equals(requestedDoctorId)) {
            throw Status.PERMISSION_DENIED
                    .withDescription("You can only access your own doctor records.")
                    .asRuntimeException();
        }
    }

    /**
     * Returns the authenticated doctor's schedule rows in a single response.
     *
     * @param request the caller's doctor ID
     * @param responseObserver receives the schedule or gRPC authorization/error status
     */
    @Override
    public void getDoctorSchedule(
            DoctorScheduleRequest request,
            StreamObserver<DoctorScheduleResponse> responseObserver
    ) {
        try {
            authorizeDoctor(request.getDoctorId());

            List<DoctorSchedulesDto.Response> schedules =
                    doctorSchedulesService.findByDoctorId(
                            request.getDoctorId()
                    );

            DoctorScheduleResponse.Builder response =
                    DoctorScheduleResponse.newBuilder();

            for (DoctorSchedulesDto.Response schedule : schedules) {
                response.addSchedules(
                        DoctorScheduleMessage.newBuilder()
                                .setId(schedule.getId())
                                .setDoctorId(schedule.getDoctorId())
                                .setDayOfWeek(schedule.getDayOfWeek())
                                .setStartTime(schedule.getStartTime().toString())
                                .setEndTime(schedule.getEndTime().toString())
                                .build()
                );
            }

            responseObserver.onNext(response.build());
            responseObserver.onCompleted();

        } catch (StatusRuntimeException exception) {
            responseObserver.onError(exception);

        } catch (Exception exception) {
            responseObserver.onError(
                    GrpcExceptionMapper.toStatus(exception)
                            .asRuntimeException()
            );
        }
    }

    /**
     * Returns the authenticated doctor's appointments in a single response.
     * A blank status requests all statuses.
     *
     * @param request the caller's doctor ID and optional status
     * @param responseObserver receives the appointment list or gRPC error status
     */
    @Override
    public void getDoctorAppointments(
            DoctorAppointmentsRequest request,
            StreamObserver<DoctorAppointmentsResponse> responseObserver
    ) {
        try {
            authorizeDoctor(request.getDoctorId());

            List<AppointmentsDto.Response> appointments;

            if (request.getStatus().isBlank()) {
                appointments = appointmentsService.findByDoctorId(
                        request.getDoctorId()
                );
            } else {
                appointments = appointmentsService.findByDoctorIdAndStatus(
                        request.getDoctorId(),
                        request.getStatus()
                );
            }

            DoctorAppointmentsResponse.Builder response =
                    DoctorAppointmentsResponse.newBuilder();

            for (AppointmentsDto.Response appointment : appointments) {
                response.addAppointments(
                        toAppointmentMessage(appointment)
                );
            }

            responseObserver.onNext(response.build());
            responseObserver.onCompleted();

        } catch (StatusRuntimeException exception) {
            responseObserver.onError(exception);

        } catch (Exception exception) {
            responseObserver.onError(
                    GrpcExceptionMapper.toStatus(exception)
                            .asRuntimeException()
            );
        }
    }

    /**
     * Emits a finite stream of the authenticated doctor's appointment rows and completes.
     *
     * @param request the caller's doctor ID and optional status
     * @param responseObserver receives individual rows, completion, or an error
     */
    @Override
    public void streamDoctorAppointments(
            DoctorAppointmentsRequest request,
            StreamObserver<AppointmentMessage> responseObserver
    ) {
        try {
            authorizeDoctor(request.getDoctorId());

            List<AppointmentsDto.Response> appointments;

            if (request.getStatus().isBlank()) {
                appointments = appointmentsService.findByDoctorId(
                        request.getDoctorId()
                );
            } else {
                appointments = appointmentsService.findByDoctorIdAndStatus(
                        request.getDoctorId(),
                        request.getStatus()
                );
            }

            for (AppointmentsDto.Response appointment : appointments) {
                responseObserver.onNext(
                        toAppointmentMessage(appointment)
                );
            }

            responseObserver.onCompleted();

        } catch (StatusRuntimeException exception) {
            responseObserver.onError(exception);

        } catch (Exception exception) {
            responseObserver.onError(
                    GrpcExceptionMapper.toStatus(exception)
                            .asRuntimeException()
            );
        }
    }

    @Override
    public void listDoctorDirectory(StaffListRequest request, StreamObserver<DoctorDirectoryResponse> observer) {
        unary(observer, () -> {
            authorizationService.requireRole("ADMIN", "DOCTOR", "RECEPTIONIST");
            var response = DoctorDirectoryResponse.newBuilder();
            for (var doctor : usersService.findDoctorDirectory()) {
                response.addDoctors(DoctorDirectoryEntryMessage.newBuilder()
                        .setUserId(doctor.userId())
                        .setFullName(doctor.fullName()));
            }
            return response.build();
        });
    }

    @Override
    public void listPatients(StaffListRequest request, StreamObserver<PatientListResponse> observer) {
        unary(observer, () -> PatientListResponse.newBuilder()
                .addAllPatients(patientsService.findAll().stream().map(this::toPatientMessage).toList())
                .build());
    }

    @Override
    public void getAppointment(GetAppointmentRequest request, StreamObserver<VersionedAppointment> observer) {
        unary(observer, () -> toVersionedAppointment(
                appointmentsService.findById(positive(request.getAppointmentId(), "Appointment ID"))));
    }

    @Override
    public void bookAppointment(BookAppointmentRequest request, StreamObserver<VersionedAppointment> observer) {
        unary(observer, () -> {
            var booking = AppointmentsDto.BookingRequest.builder()
                    .patientId(positive(request.getPatientId(), "Patient ID"))
                    .doctorId(positive(request.getDoctorId(), "Doctor ID"))
                    .appointmentTime(parseAppointmentTime(request.getAppointmentTime()))
                    .durationMinutes((int) positive(request.getDurationMinutes(), "Duration in minutes"))
                    .build();
            return toVersionedAppointment(appointmentsService.create(booking));
        });
    }

    @Override
    public void updateAppointmentStatus(UpdateAppointmentStatusRequest request,
                                        StreamObserver<VersionedAppointment> observer) {
        unary(observer, () -> {
            if (!request.hasVersion() || request.getVersion() < 0) {
                throw new IllegalArgumentException("An appointment version of zero or greater is required.");
            }
            var update = AppointmentsDto.StatusUpdateRequest.builder()
                    .status(request.getStatus())
                    .version(request.getVersion())
                    .build();
            return toVersionedAppointment(appointmentsService.updateStatus(
                    positive(request.getAppointmentId(), "Appointment ID"), update));
        });
    }

    @Override
    public void listMedicalNotes(StaffListRequest request, StreamObserver<MedicalNoteListResponse> observer) {
        unary(observer, () -> MedicalNoteListResponse.newBuilder()
                .addAllNotes(medicalNotesService.findAll().stream().map(this::toMedicalNoteMessage).toList())
                .build());
    }

    @Override
    public void createMedicalNote(CreateMedicalNoteRequest request, StreamObserver<MedicalNoteMessage> observer) {
        unary(observer, () -> {
            if (request.getDiagnosis().isBlank()) {
                throw new IllegalArgumentException("Diagnosis cannot be blank.");
            }
            var note = new MedicalNotesDto.CreateRequest();
            note.setDiagnosis(request.getDiagnosis());
            note.setPrescription(request.hasPrescription() ? request.getPrescription() : null);
            return toMedicalNoteMessage(medicalNotesService.create(
                    positive(request.getAppointmentId(), "Appointment ID"), note));
        });
    }

    private static <T> void unary(StreamObserver<T> observer, Supplier<T> operation) {
        T result;
        try {
            result = operation.get();
        } catch (Exception exception) {
            observer.onError(GrpcExceptionMapper.toStatus(exception).asRuntimeException());
            return;
        }
        observer.onNext(result);
        observer.onCompleted();
    }

    private static long positive(long value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
        return value;
    }

    private static OffsetDateTime parseAppointmentTime(String value) {
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Appointment time must include a UTC offset.", exception);
        }
    }

    private VersionedAppointment toVersionedAppointment(AppointmentsDto.Response appointment) {
        return VersionedAppointment.newBuilder()
                .setAppointment(toAppointmentMessage(appointment))
                .setVersion(appointment.getVersion())
                .build();
    }

    private PatientMessage toPatientMessage(PatientsDto.Response patient) {
        var message = PatientMessage.newBuilder()
                .setPatientId(patient.getPatientId())
                .setNationalId(patient.getNationalId())
                .setFullName(patient.getFullName())
                .setDateOfBirth(patient.getDateOfBirth().toString())
                .setPhoneNumber(patient.getPhoneNumber())
                .setStatus(patient.getStatus())
                .setMessage(patient.getMessage());
        if (patient.getAllergies() != null) {
            message.setAllergies(patient.getAllergies());
        }
        return message.build();
    }

    private MedicalNoteMessage toMedicalNoteMessage(MedicalNotesDto.Response note) {
        var message = MedicalNoteMessage.newBuilder()
                .setNoteId(note.getNoteId())
                .setAppointmentId(note.getAppointmentId())
                .setDiagnosis(note.getDiagnosis())
                .setNewStatus(note.getNewStatus());
        if (note.getPrescription() != null) {
            message.setPrescription(note.getPrescription());
        }
        return message.build();
    }

    // Converts the existing appointment DTO into a gRPC message.
    private AppointmentMessage toAppointmentMessage(
            AppointmentsDto.Response appointment
    ) {
        return AppointmentMessage.newBuilder()
                .setId(appointment.getId())
                .setPatientId(appointment.getPatientId())
                .setPatientName(appointment.getPatientName())
                .setDoctorId(appointment.getDoctorId())
                .setDoctorName(appointment.getDoctorName())
                .setAppointmentTime(
                        appointment.getAppointmentTime().toString()
                )
                .setDurationMinutes(appointment.getDurationMinutes())
                .setStatus(appointment.getStatus())
                .build();
    }
}
