package com.caredesk.caredeskdesktop.api;

import com.caredesk.caredesk.grpc.BookAppointmentRequest;
import com.caredesk.caredesk.grpc.CareDeskGrpcServiceGrpc;
import com.caredesk.caredesk.grpc.CreateMedicalNoteRequest;
import com.caredesk.caredesk.grpc.DoctorScheduleRequest;
import com.caredesk.caredesk.grpc.GetAppointmentRequest;
import com.caredesk.caredesk.grpc.MedicalNoteMessage;
import com.caredesk.caredesk.grpc.StaffListRequest;
import com.caredesk.caredesk.grpc.UpdateAppointmentStatusRequest;
import com.caredesk.caredesk.grpc.VersionedAppointment;
import com.caredesk.caredeskdesktop.Session;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.NettyChannelBuilder;
import io.grpc.stub.MetadataUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** Shared desktop transport for blocking staff RPCs called from JavaFX workers. */
public final class DoctorGrpcClient implements AutoCloseable {
    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static DoctorGrpcClient shared;
    private static boolean stopped;

    private final ManagedChannel channel;

    private DoctorGrpcClient(ManagedChannel channel) {
        this.channel = channel;
    }

    private static synchronized DoctorGrpcClient shared() {
        if (stopped) {
            throw new ApiException(0, "The CareDesk request was cancelled.");
        }
        if (shared == null) {
            String host = System.getProperty("caredesk.grpc.host", "127.0.0.1");
            int port;
            try {
                port = Integer.parseInt(System.getProperty("caredesk.grpc.port", "9090"));
                if (host.isBlank() || port < 1 || port > 65535) {
                    throw new IllegalArgumentException();
                }
                var builder = NettyChannelBuilder.forAddress(host, port);
                if ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "::1".equals(host)) {
                    builder.usePlaintext();
                } else {
                    builder.useTransportSecurity();
                }
                shared = new DoctorGrpcClient(builder.build());
            } catch (IllegalArgumentException ex) {
                throw new ApiException(0, "Check the configured CareDesk gRPC host and port.");
            }
        }
        return shared;
    }

    /**
     * Loads a doctor's schedule over gRPC. Call from a worker with a cancellable context.
     *
     * @param doctorId ID of the doctor in the current session
     * @param token the session JWT, sent only as request metadata
     * @return schedule rows mapped to the desktop table model
     * @throws ApiException when the call cannot complete
     */
    public static List<DoctorScheduleResponse> getDoctorSchedule(Long doctorId, String token) {
        if (doctorId == null || doctorId <= 0 || token == null || token.isBlank()) {
            throw new ApiException(401, "Sign in as a doctor to load your schedule.");
        }
        try {
            var response = stub(token)
                    .getDoctorSchedule(DoctorScheduleRequest.newBuilder().setDoctorId(doctorId).build());
            return response.getSchedulesList().stream()
                    .map(row -> new DoctorScheduleResponse(row.getId(), row.getDoctorId(), row.getDayOfWeek(),
                            LocalTime.parse(row.getStartTime()), LocalTime.parse(row.getEndTime())))
                    .toList();
        } catch (StatusRuntimeException ex) {
            throw switch (ex.getStatus().getCode()) {
                case UNAUTHENTICATED -> new ApiException(401, "Your session expired or is invalid. Sign in again.");
                case PERMISSION_DENIED -> new ApiException(403, "You are not allowed to view this doctor's schedule.");
                case UNAVAILABLE -> new ApiException(503, "The CareDesk gRPC server is unavailable. Try again when it is running.");
                case DEADLINE_EXCEEDED -> new ApiException(504, "The schedule request timed out. Try again.");
                case CANCELLED -> new ApiException(0, "The schedule request was cancelled.");
                default -> new ApiException(0, "The CareDesk gRPC server could not load your schedule.");
            };
        }
    }

    /** Loads the active-doctor picker entries without exposing staff contact information. */
    public static List<DoctorDirectoryEntry> listDoctorDirectory() {
        return call(false, stub -> stub.listDoctorDirectory(StaffListRequest.getDefaultInstance()))
                .getDoctorsList().stream()
                .map(doctor -> new DoctorDirectoryEntry(doctor.getUserId(), doctor.getFullName()))
                .toList();
    }

    /** Loads the patients visible to the signed-in staff member. */
    public static List<PatientResponse> listPatients() {
        return call(false, stub -> stub.listPatients(StaffListRequest.getDefaultInstance()))
                .getPatientsList().stream()
                .map(patient -> new PatientResponse(patient.getPatientId(), patient.getNationalId(),
                        patient.getFullName(), LocalDate.parse(patient.getDateOfBirth()), patient.getPhoneNumber(),
                        patient.hasAllergies() ? patient.getAllergies() : null, patient.getStatus(), patient.getMessage()))
                .toList();
    }

    /**
     * Loads appointment details and the current optimistic-lock version.
     *
     * @param id appointment identifier
     * @return appointment details visible to the signed-in staff member
     * @throws ApiException if the record is missing or the request fails
     */
    public static AppointmentResponse getAppointment(long id) {
        return toAppointment(call(false, stub -> stub.getAppointment(
                GetAppointmentRequest.newBuilder().setAppointmentId(id).build())));
    }

    /**
     * Submits a booking through the shared gRPC channel.
     *
     * @param request patient, doctor, start time, and duration
     * @return the booked appointment and version
     * @throws ApiException if the booking is rejected or its outcome cannot be confirmed
     */
    public static AppointmentResponse bookAppointment(BookingRequest request) {
        var booking = BookAppointmentRequest.newBuilder()
                .setPatientId(request.patientId())
                .setDoctorId(request.doctorId())
                .setAppointmentTime(request.appointmentTime().toString())
                .setDurationMinutes(request.durationMinutes())
                .build();
        return toAppointment(call(true, stub -> stub.bookAppointment(booking)));
    }

    /**
     * Submits a versioned status change on a JavaFX worker.
     *
     * @param id appointment identifier
     * @param status requested status
     * @param version version from the selected appointment
     * @return updated appointment and current version
     * @throws ApiException if the RPC fails, including a stale appointment version
     */
    public static AppointmentResponse updateAppointmentStatus(long id, String status, Long version) {
        var update = UpdateAppointmentStatusRequest.newBuilder().setAppointmentId(id).setStatus(status);
        if (version != null) {
            update.setVersion(version);
        }
        return toAppointment(call(true, stub -> stub.updateAppointmentStatus(update.build())));
    }

    /** Loads the medical notes visible to the current session. */
    public static List<MedicalNotesResponse> listMedicalNotes() {
        return call(false, stub -> stub.listMedicalNotes(StaffListRequest.getDefaultInstance()))
                .getNotesList().stream().map(DoctorGrpcClient::toMedicalNote).toList();
    }

    /**
     * Submits a note and lets the server complete its appointment.
     *
     * @param appointmentId identifier of the appointment
     * @param request diagnosis and optional prescription
     * @return saved note and appointment status
     * @throws ApiException if the server rejects the note or the outcome cannot be confirmed
     */
    public static MedicalNotesResponse createMedicalNote(long appointmentId, MedicalNotesRequest request) {
        var note = CreateMedicalNoteRequest.newBuilder()
                .setAppointmentId(appointmentId)
                .setDiagnosis(request.diagnosis());
        if (request.prescription() != null) {
            note.setPrescription(request.prescription());
        }
        return toMedicalNote(call(true, stub -> stub.createMedicalNote(note.build())));
    }

    private static AppointmentResponse toAppointment(VersionedAppointment response) {
        var row = response.getAppointment();
        return new AppointmentResponse(row.getId(), row.getPatientId(), row.getPatientName(), row.getDoctorId(),
                row.getDoctorName(), OffsetDateTime.parse(row.getAppointmentTime()), row.getDurationMinutes(),
                row.getStatus(), response.getVersion());
    }

    private static MedicalNotesResponse toMedicalNote(MedicalNoteMessage note) {
        return new MedicalNotesResponse(note.getNoteId(), note.getAppointmentId(), note.getDiagnosis(),
                note.hasPrescription() ? note.getPrescription() : null, note.getNewStatus());
    }

    private static CareDeskGrpcServiceGrpc.CareDeskGrpcServiceBlockingStub stub(String token) {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + token);
        return CareDeskGrpcServiceGrpc.newBlockingStub(shared().channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static <T> T call(boolean write, Function<CareDeskGrpcServiceGrpc.CareDeskGrpcServiceBlockingStub, T> rpc) {
        var user = Session.getCurrentUser();
        if (user == null || user.token() == null || user.token().isBlank()) {
            throw new ApiException(401, "Sign in again to continue.");
        }
        try {
            return rpc.apply(stub(user.token()));
        } catch (StatusRuntimeException exception) {
            var status = exception.getStatus();
            String detail = status.getDescription();
            String checkWrite = " The change may have been saved. Refresh and check before trying again.";
            throw switch (status.getCode()) {
                case UNAUTHENTICATED -> new ApiException(401, "Your session expired or is invalid. Sign in again.");
                case PERMISSION_DENIED -> new ApiException(403, "You are not allowed to perform this action.");
                case NOT_FOUND -> new ApiException(404, "The requested record no longer exists.");
                case INVALID_ARGUMENT -> new ApiException(400, detail != null ? detail : "Check the submitted values.");
                case ABORTED -> new ApiException(409, "The appointment changed. Refresh the list and try again.");
                case FAILED_PRECONDITION, ALREADY_EXISTS ->
                        new ApiException(409, detail != null ? detail : "The request conflicts with current data.");
                case UNAVAILABLE -> new ApiException(503, "The CareDesk server is unavailable." + (write ? checkWrite : ""));
                case DEADLINE_EXCEEDED -> new ApiException(504, "The request timed out." + (write ? checkWrite : " Try again."));
                case CANCELLED -> new ApiException(0, "The request was cancelled." + (write ? checkWrite : ""));
                default -> new ApiException(0, "The CareDesk server could not complete the request.");
            };
        }
    }

    /** Prevents new calls and releases the shared channel during JavaFX shutdown. */
    public static synchronized void shutdown() {
        stopped = true;
        if (shared != null) {
            shared.close();
            shared = null;
        }
    }

    /** Closes this client's transport and cancels any calls still using it. */
    @Override
    public void close() {
        channel.shutdownNow();
    }
}
