
package com.caredesk.caredesk.service;

import com.caredesk.caredesk.dto.AppointmentsDto;
import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.grpc.CareDeskGrpcServiceGrpc;
import com.caredesk.caredesk.grpc.DoctorAppointmentsRequest;
import com.caredesk.caredesk.grpc.DoctorScheduleRequest;
import com.caredesk.caredesk.grpc.BookAppointmentRequest;
import com.caredesk.caredesk.grpc.CreateMedicalNoteRequest;
import com.caredesk.caredesk.grpc.GetAppointmentRequest;
import com.caredesk.caredesk.grpc.StaffListRequest;
import com.caredesk.caredesk.grpc.UpdateAppointmentStatusRequest;
import com.caredesk.caredesk.model.*;
import com.caredesk.caredesk.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.grpc.server.lifecycle.GrpcServerLifecycle;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;

import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import com.caredesk.caredesk.security.CustomUserDetails;
import com.caredesk.caredesk.security.JwtService;
import org.springframework.boot.test.web.server.LocalServerPort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.grpc.server.enabled=true", "spring.grpc.server.port=0",
                "spring.grpc.server.address=127.0.0.1"}
)
@ActiveProfiles("test")
class AppointmentsConcurrencyIntegrationTest {
    @LocalServerPort
    private int port;

    @Autowired
    private JwtService jwt;

    @Autowired
    private GrpcServerLifecycle grpcServer;

    @Test
    void doctorCanReadOwnScheduleAndAppointmentsOverGrpc() throws Exception {
        Appointments first = saveEndedAppointment("COMPLETED");
        Appointments second = saveEndedAppointment("CANCELLED");
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort())
                .usePlaintext().build();
        try {
            var stub = grpcStub(CareDeskGrpcServiceGrpc.newBlockingStub(channel),
                    jwt.generateToken(testData.doctorId()));
            var schedule = DoctorScheduleRequest.newBuilder().setDoctorId(testData.doctorId()).build();
            var schedules = stub.getDoctorSchedule(schedule);
            assertEquals(1, schedules.getSchedulesCount());
            assertEquals(testData.doctorId().longValue(),
                    schedules.getSchedules(0).getDoctorId());

            var query = DoctorAppointmentsRequest.newBuilder().setDoctorId(testData.doctorId()).build();
            var expected = java.util.Set.of(first.getId(), second.getId());
            var unary = stub.getDoctorAppointments(query).getAppointmentsList();
            assertEquals(2, unary.size());
            assertEquals(expected, unary.stream().map(entry -> entry.getId())
                    .collect(java.util.stream.Collectors.toSet()));
            var streamedIds = new java.util.ArrayList<Long>();
            stub.streamDoctorAppointments(query).forEachRemaining(entry -> {
                assertEquals(testData.doctorId().longValue(), entry.getDoctorId());
                streamedIds.add(entry.getId());
            });
            assertEquals(2, streamedIds.size());
            assertEquals(expected, java.util.Set.copyOf(streamedIds));
            var filtered = query.toBuilder().setStatus("COMPLETED").build();
            assertEquals(first.getId().longValue(), stub.getDoctorAppointments(filtered).getAppointments(0).getId());
            var stream = stub.streamDoctorAppointments(filtered);
            assertEquals(first.getId().longValue(), stream.next().getId());
            assertFalse(stream.hasNext());
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void allGrpcMethodsRejectMissingInvalidAndUnauthorizedCredentials() throws Exception {
        Roles adminRole = rolesRepository.findByName("ADMIN")
                .or(() -> rolesRepository.findByName("ROLE_ADMIN")).orElseThrow();
        Users admin = usersRepository.saveAndFlush(Users.builder().role(adminRole)
                .email(UUID.randomUUID() + "@example.test").passwordHash("test-fixture")
                .fullName("RPC Test Admin").build());
        Users otherDoctor = usersRepository.saveAndFlush(Users.builder()
                .role(rolesRepository.findByName("DOCTOR").orElseThrow())
                .email(UUID.randomUUID() + "@example.test").passwordHash("test-fixture")
                .fullName("Other RPC Test Doctor").build());
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort())
                .usePlaintext().build();
        try {
            var base = CareDeskGrpcServiceGrpc.newBlockingStub(channel);
            long doctorId = testData.doctorId();
            assertGrpcDenied(grpcStub(base, null), doctorId, Status.Code.UNAUTHENTICATED);
            assertGrpcDenied(grpcStub(base, "invalid-test-value"), doctorId, Status.Code.UNAUTHENTICATED);
            assertGrpcDenied(grpcStub(base, jwt.generateToken(otherDoctor.getId())), doctorId,
                    Status.Code.PERMISSION_DENIED);
            assertGrpcDenied(grpcStub(base, jwt.generateToken(admin.getId())), doctorId,
                    Status.Code.PERMISSION_DENIED);
        } finally {
            channel.shutdownNow();
            usersRepository.deleteById(otherDoctor.getId());
            usersRepository.deleteById(admin.getId());
        }
    }

    @Test
    void grpcDirectoryPatientAndAppointmentReadsRespectRoles() throws Exception {
        Appointments owned = saveEndedAppointment("SCHEDULED");
        Users receptionist = grpcUser(rolesRepository.findByName("RECEPTIONIST").orElseThrow());
        Roles custom = new Roles();
        custom.setName("RPC_TEST_" + UUID.randomUUID());
        custom = rolesRepository.saveAndFlush(custom);
        Users customUser = grpcUser(custom);
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort()).usePlaintext().build();
        try {
            var base = CareDeskGrpcServiceGrpc.newBlockingStub(channel);
            var staff = grpcStub(base, jwt.generateToken(receptionist.getId()));
            var doctor = grpcStub(base, jwt.generateToken(testData.doctorId()));
            var empty = StaffListRequest.getDefaultInstance();
            assertTrue(staff.listDoctorDirectory(empty).getDoctorsList().stream()
                    .anyMatch(entry -> entry.getUserId() == testData.doctorId()));
            assertGrpcStatus(Status.Code.PERMISSION_DENIED,
                    () -> grpcStub(base, jwt.generateToken(customUser.getId())).listDoctorDirectory(empty));
            assertTrue(staff.listPatients(empty).getPatientsList().stream()
                    .anyMatch(patient -> patient.getPatientId() == testData.patient2Id()));
            assertEquals(List.of(testData.patient1Id()), doctor.listPatients(empty).getPatientsList().stream()
                    .map(patient -> patient.getPatientId()).toList());
            var request = GetAppointmentRequest.newBuilder().setAppointmentId(owned.getId()).build();
            assertEquals(owned.getVersion().longValue(), doctor.getAppointment(request).getVersion());
            assertEquals(owned.getId().longValue(), staff.getAppointment(request).getAppointment().getId());
            assertGrpcStatus(Status.Code.NOT_FOUND,
                    () -> doctor.getAppointment(request.toBuilder().setAppointmentId(Long.MAX_VALUE).build()));
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            usersRepository.deleteById(customUser.getId());
            rolesRepository.deleteById(custom.getId());
            usersRepository.deleteById(receptionist.getId());
        }
    }

    @Test
    void grpcBookingAndStatusUpdatePreserveVersionValidationAndOwnership() throws Exception {
        Users receptionist = grpcUser(rolesRepository.findByName("RECEPTIONIST").orElseThrow());
        Users otherDoctor = grpcUser(rolesRepository.findByName("DOCTOR").orElseThrow());
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort()).usePlaintext().build();
        try {
            var base = CareDeskGrpcServiceGrpc.newBlockingStub(channel);
            var staff = grpcStub(base, jwt.generateToken(receptionist.getId()));
            var stranger = grpcStub(base, jwt.generateToken(otherDoctor.getId()));
            var booking = BookAppointmentRequest.newBuilder().setPatientId(testData.patient1Id())
                    .setDoctorId(testData.doctorId()).setAppointmentTime(testData.startTime().toString())
                    .setDurationMinutes(30).build();
            assertGrpcStatus(Status.Code.INVALID_ARGUMENT,
                    () -> staff.bookAppointment(booking.toBuilder().setAppointmentTime("2026-01-01T10:00").build()));
            assertGrpcStatus(Status.Code.PERMISSION_DENIED, () -> stranger.bookAppointment(booking));
            var booked = staff.bookAppointment(booking);
            assertEquals("SCHEDULED", booked.getAppointment().getStatus());
            assertEquals(0, booked.getVersion());
            assertGrpcStatus(Status.Code.ALREADY_EXISTS, () -> staff.bookAppointment(booking));
            var detail = GetAppointmentRequest.newBuilder().setAppointmentId(booked.getAppointment().getId()).build();
            assertGrpcStatus(Status.Code.PERMISSION_DENIED, () -> stranger.getAppointment(detail));
            var update = UpdateAppointmentStatusRequest.newBuilder()
                    .setAppointmentId(detail.getAppointmentId()).setStatus("CANCELLED").build();
            assertGrpcStatus(Status.Code.INVALID_ARGUMENT, () -> staff.updateAppointmentStatus(update));
            var versioned = update.toBuilder().setVersion(booked.getVersion()).build();
            assertGrpcStatus(Status.Code.INVALID_ARGUMENT,
                    () -> staff.updateAppointmentStatus(versioned.toBuilder().setStatus("PENDING").build()));
            var cancelled = staff.updateAppointmentStatus(versioned);
            assertEquals("CANCELLED", cancelled.getAppointment().getStatus());
            assertTrue(cancelled.getVersion() > booked.getVersion());
            assertGrpcStatus(Status.Code.ABORTED, () -> staff.updateAppointmentStatus(versioned));
            assertGrpcStatus(Status.Code.PERMISSION_DENIED,
                    () -> stranger.updateAppointmentStatus(versioned.toBuilder().setStatus("COMPLETED").build()));
            assertEquals(cancelled, staff.getAppointment(detail));
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            usersRepository.deleteById(otherDoctor.getId());
            usersRepository.deleteById(receptionist.getId());
        }
    }

    @Test
    void grpcMedicalNoteWritesAndReadsRespectOwnershipAndAppointmentState() throws Exception {
        Appointments owned = saveEndedAppointment("SCHEDULED");
        Appointments cancelled = saveEndedAppointment("CANCELLED");
        Users otherDoctor = grpcUser(rolesRepository.findByName("DOCTOR").orElseThrow());
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort()).usePlaintext().build();
        try {
            var base = CareDeskGrpcServiceGrpc.newBlockingStub(channel);
            var doctor = grpcStub(base, jwt.generateToken(testData.doctorId()));
            var stranger = grpcStub(base, jwt.generateToken(otherDoctor.getId()));
            var empty = StaffListRequest.getDefaultInstance();
            var request = CreateMedicalNoteRequest.newBuilder().setAppointmentId(owned.getId())
                    .setDiagnosis("Disposable diagnosis").build();
            assertGrpcStatus(Status.Code.INVALID_ARGUMENT,
                    () -> doctor.createMedicalNote(request.toBuilder().clearDiagnosis().build()));
            assertGrpcStatus(Status.Code.PERMISSION_DENIED, () -> stranger.createMedicalNote(request));
            assertGrpcStatus(Status.Code.FAILED_PRECONDITION,
                    () -> doctor.createMedicalNote(request.toBuilder().setAppointmentId(cancelled.getId()).build()));
            var created = doctor.createMedicalNote(request);
            assertEquals("COMPLETED", created.getNewStatus());
            assertFalse(created.hasPrescription());
            assertEquals(List.of(created), doctor.listMedicalNotes(empty).getNotesList());
            assertEquals(0, stranger.listMedicalNotes(empty).getNotesCount());
            assertGrpcStatus(Status.Code.ALREADY_EXISTS, () -> doctor.createMedicalNote(request));
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            usersRepository.deleteById(otherDoctor.getId());
        }
    }

    @Test
    void newGrpcMethodsRequireValidCredentials() throws Exception {
        var channel = ManagedChannelBuilder.forAddress("127.0.0.1", grpcServer.getPort()).usePlaintext().build();
        try {
            var base = CareDeskGrpcServiceGrpc.newBlockingStub(channel);
            for (var stub : List.of(grpcStub(base, null), grpcStub(base, "invalid-test-value"))) {
                var empty = StaffListRequest.getDefaultInstance();
                List<Executable> calls = List.of(
                        () -> stub.listDoctorDirectory(empty),
                        () -> stub.listPatients(empty),
                        () -> stub.getAppointment(GetAppointmentRequest.getDefaultInstance()),
                        () -> stub.bookAppointment(BookAppointmentRequest.getDefaultInstance()),
                        () -> stub.updateAppointmentStatus(UpdateAppointmentStatusRequest.getDefaultInstance()),
                        () -> stub.listMedicalNotes(empty),
                        () -> stub.createMedicalNote(CreateMedicalNoteRequest.getDefaultInstance()));
                for (var call : calls) {
                    assertGrpcStatus(Status.Code.UNAUTHENTICATED, call);
                }
            }
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private Users grpcUser(Roles role) {
        return usersRepository.saveAndFlush(Users.builder().role(role)
                .email(UUID.randomUUID() + "@example.test").passwordHash("test-fixture")
                .fullName("Disposable RPC Test User").build());
    }

    private static void assertGrpcStatus(Status.Code expected, Executable call) {
        assertEquals(expected, assertThrows(StatusRuntimeException.class, call).getStatus().getCode());
    }

    private static CareDeskGrpcServiceGrpc.CareDeskGrpcServiceBlockingStub grpcStub(
            CareDeskGrpcServiceGrpc.CareDeskGrpcServiceBlockingStub base, String token) {
        if (token != null) {
            Metadata headers = new Metadata();
            headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
            base = base.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
        }
        return base.withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static void assertGrpcDenied(CareDeskGrpcServiceGrpc.CareDeskGrpcServiceBlockingStub stub,
                                         long doctorId, Status.Code expected) {
        var schedule = DoctorScheduleRequest.newBuilder().setDoctorId(doctorId).build();
        var query = DoctorAppointmentsRequest.newBuilder().setDoctorId(doctorId).build();
        assertAll(
                () -> assertEquals(expected, assertThrows(StatusRuntimeException.class,
                        () -> stub.getDoctorSchedule(schedule)).getStatus().getCode()),
                () -> assertEquals(expected, assertThrows(StatusRuntimeException.class,
                        () -> stub.getDoctorAppointments(query)).getStatus().getCode()),
                () -> assertEquals(expected, assertThrows(StatusRuntimeException.class,
                        () -> stub.streamDoctorAppointments(query).hasNext()).getStatus().getCode())
        );
    }

    @Autowired
    private MedicalNotesRepository medicalNotesRepository;

    @Test
    void cancelledAppointmentRejectsMedicalNoteAndKeepsItsStatus() throws Exception {
        Appointments appointment = saveEndedAppointment("CANCELLED");
        var response = postMedicalNote(appointment.getId());
        assertEquals(409, response.statusCode());
        assertEquals("Cannot add a medical note to a cancelled appointment.",
                com.jayway.jsonpath.JsonPath.parse(response.body()).read("$.error", String.class));
        assertTrue(medicalNotesRepository.findByAppointmentId(appointment.getId()).isEmpty());
        var persisted = appointmentsRepository.findById(appointment.getId()).orElseThrow();
        assertEquals("CANCELLED", persisted.getStatus());
        assertEquals(appointment.getVersion(), persisted.getVersion());
    }

    @Test
    void assignedDoctorCanAddMedicalNoteToEndedScheduledAppointment() throws Exception {
        Appointments appointment = saveEndedAppointment("SCHEDULED");
        assertEquals(200, postMedicalNote(appointment.getId()).statusCode());
        assertEquals("Test diagnosis", medicalNotesRepository.findByAppointmentId(appointment.getId())
                .orElseThrow().getDiagnosis());
        assertEquals("COMPLETED", appointmentsRepository.findById(appointment.getId())
                .orElseThrow().getStatus());
    }

    @Test
    void invalidStatusReturnsBadRequestAndValidStatusStillCompletesAppointment() throws Exception {
        Appointments appointment = saveEndedAppointment("SCHEDULED");
        var invalid = patchStatus(appointment, "PENDING");
        assertEquals(400, invalid.statusCode());
        assertEquals("Invalid appointment status. Supported statuses are SCHEDULED, COMPLETED, and CANCELLED.",
                com.jayway.jsonpath.JsonPath.parse(invalid.body()).read("$.error", String.class));
        assertEquals("SCHEDULED", appointmentsRepository.findById(appointment.getId())
                .orElseThrow().getStatus());

        assertEquals(200, patchStatus(appointment, "COMPLETED").statusCode());
        var completed = appointmentsRepository.findById(appointment.getId()).orElseThrow();
        assertEquals("COMPLETED", completed.getStatus());
        assertTrue(completed.getVersion() > appointment.getVersion());
    }

    @Test
    void statusPatchRejectsStaleVersionAndKeepsCommittedUpdate() throws Exception {
        Appointments original = saveEndedAppointment("SCHEDULED");
        var accepted = patchStatus(original, "COMPLETED");
        assertEquals(200, accepted.statusCode());
        Number returnedVersion = com.jayway.jsonpath.JsonPath.parse(accepted.body()).read("$.version");
        assertTrue(returnedVersion.longValue() > original.getVersion());

        assertEquals(409, patchStatus(original, "COMPLETED").statusCode());

        Appointments persisted = appointmentsRepository.findById(original.getId()).orElseThrow();
        assertEquals("COMPLETED", persisted.getStatus());
        assertEquals(returnedVersion.longValue(), persisted.getVersion());
    }

    private Appointments saveEndedAppointment(String status) {
        return transactionTemplate.execute(transaction -> appointmentsRepository.saveAndFlush(
                Appointments.builder().doctor(usersRepository.getReferenceById(testData.doctorId()))
                        .patient(patientsRepository.getReferenceById(testData.patient1Id()))
                        .appointmentTime(OffsetDateTime.now().minusHours(2))
                        .durationMinutes(30).status(status).build()));
    }

    private HttpResponse<String> postMedicalNote(Long appointmentId) throws Exception {
        return send(request("/api/medical-notes/appointment/" + appointmentId, testData.doctorId())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"diagnosis\":\"Test diagnosis\"}"))
                .build());
    }

    private HttpResponse<String> patchStatus(Appointments appointment, String status) throws Exception {
        String body = "{\"status\":\"%s\",\"version\":%d}".formatted(status, appointment.getVersion());
        return send(request("/api/appointments/" + appointment.getId() + "/status", testData.doctorId())
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body)).build());
    }

    @Test
    void staffDirectoryAndDoctorAppointmentAuthorization() throws Exception {
        Roles role = rolesRepository.findByName("RECEPTIONIST").orElseThrow();
        Users receptionist = usersRepository.saveAndFlush(Users.builder()
                .role(role).email(UUID.randomUUID() + "@example.test")
                .passwordHash("test-fixture").fullName("Test Receptionist").build());
        try {
            assertEquals(401, get("/api/doctor-directory", null).statusCode());
            var directory = get("/api/doctor-directory", receptionist.getId());
            assertEquals(200, directory.statusCode());
            var rows = com.jayway.jsonpath.JsonPath.parse(directory.body())
                    .<List<java.util.Map<String, Object>>>read("$[*]");
            assertTrue(rows.stream().anyMatch(row ->
                    ((Number) row.get("userId")).longValue() == testData.doctorId()));
            assertTrue(rows.stream().allMatch(row ->
                    row.keySet().equals(java.util.Set.of("userId", "fullName"))));
            assertEquals(403, get("/api/users", receptionist.getId()).statusCode());
            assertEquals(403, get("/api/users/doctors", receptionist.getId()).statusCode());
            assertEquals(403, get("/api/appointments/me", receptionist.getId()).statusCode());
            assertEquals(200, get("/api/appointments", receptionist.getId()).statusCode());
            assertEquals(200, get("/api/doctor-directory", testData.doctorId()).statusCode());
            assertEquals(401, get("/api/appointments/me", null).statusCode());
            assertEquals(200, get("/api/appointments/me", testData.doctorId()).statusCode());
            assertEquals(403, get("/api/appointments", testData.doctorId()).statusCode());
            assertEquals(403, get("/api/appointments/doctor/-1?status=SCHEDULED",
                    testData.doctorId()).statusCode());
        } finally {
            usersRepository.deleteById(receptionist.getId());
        }
    }

    private HttpResponse<String> get(String path, Long userId) throws Exception {
        return send(request(path, userId).GET().build());
    }

    @Test
    void roleApiProtectsBuiltInRolesAndKeepsAdministratorAccess() throws Exception {
        Roles adminRole = rolesRepository.findByName("ADMIN")
                .or(() -> rolesRepository.findByName("ROLE_ADMIN")).orElseThrow();
        Users admin = usersRepository.saveAndFlush(Users.builder()
                .role(adminRole).email(UUID.randomUUID() + "@example.test")
                .passwordHash("test-fixture").fullName("Role Management Test Admin").build());
        Integer customId = null;
        try {
            for (String name : List.of("ADMIN", "DOCTOR", "RECEPTIONIST")) {
                Roles role = rolesRepository.findByName(name)
                        .or(() -> rolesRepository.findByName("ROLE_" + name)).orElseThrow();
                assertEquals(409, writeRole("PUT", "/api/roles/" + role.getId(),
                        admin.getId(), "{\"name\":\"RENAMED\"}").statusCode());
                assertEquals(409, send(request("/api/roles/" + role.getId(), admin.getId())
                        .DELETE().build()).statusCode());
            }

            String customName = "CUSTOM_" + UUID.randomUUID();
            var created = writeRole("POST", "/api/roles", admin.getId(),
                    "{\"id\":%d,\"name\":\"%s\"}".formatted(adminRole.getId(), customName));
            assertEquals(200, created.statusCode());
            Number id = com.jayway.jsonpath.JsonPath.parse(created.body()).read("$.id");
            customId = id.intValue();
            assertNotEquals(adminRole.getId(), customId);
            assertEquals(409, writeRole("POST", "/api/roles", admin.getId(),
                    "{\"name\":\"role_admin\"}").statusCode());
            assertEquals(409, writeRole("PUT", "/api/roles/" + customId, admin.getId(),
                    "{\"name\":\"role_admin\"}").statusCode());

            String updatedName = customName + "_UPDATED";
            var updated = writeRole("PUT", "/api/roles/" + customId, admin.getId(),
                    "{\"name\":\"%s\"}".formatted(updatedName));
            assertEquals(200, updated.statusCode());
            assertEquals(java.util.Map.of("id", customId, "name", updatedName),
                    com.jayway.jsonpath.JsonPath.parse(updated.body()).read("$"));
            for (String path : List.of("/api/roles/" + customId, "/api/roles/search?name=" + updatedName)) {
                var lookup = get(path, admin.getId());
                assertEquals(200, lookup.statusCode());
                assertEquals(java.util.Map.of("id", customId, "name", updatedName),
                        com.jayway.jsonpath.JsonPath.parse(lookup.body()).read("$"));
            }
            assertEquals(200, get("/api/roles", admin.getId()).statusCode());
            assertEquals(403, get("/api/roles", testData.doctorId()).statusCode());
            assertEquals(400, writeRole("POST", "/api/roles", admin.getId(), "{}").statusCode());
            assertEquals(updatedName, rolesRepository.findById(customId).orElseThrow().getName());
            assertEquals(200, send(request("/api/roles/" + customId, admin.getId())
                    .DELETE().build()).statusCode());
            assertFalse(rolesRepository.existsById(customId));
            customId = null;

            assertEquals(adminRole.getName(),
                    rolesRepository.findById(adminRole.getId()).orElseThrow().getName());
            assertEquals(200, get("/api/users", admin.getId()).statusCode());
            assertEquals(409, send(request("/api/users/" + admin.getId(), admin.getId())
                    .DELETE().build()).statusCode());
            assertTrue(usersRepository.findById(admin.getId()).orElseThrow().isActive());
        } finally {
            if (customId != null && !customId.equals(adminRole.getId())) {
                rolesRepository.deleteById(customId);
            }
            usersRepository.deleteById(admin.getId());
        }
    }

    @Test
    void restValidationReturnsConsistentBadRequestsWithoutEchoingInput() throws Exception {
        Roles adminRole = rolesRepository.findByName("ADMIN")
                .or(() -> rolesRepository.findByName("ROLE_ADMIN")).orElseThrow();
        Users admin = grpcUser(adminRole);
        try {
            long id = admin.getId();
            assertValidationError(writeRole("POST", "/api/roles", id, "{\"name\":\" \"}"), "name");
            assertValidationError(writeRole("POST", "/api/roles", id,
                    "{\"name\":\"" + "a".repeat(256) + "\"}"), "name");
            assertValidationError(writeRole("POST", "/api/patients", id,
                    """
                    {"nationalId":"TEST","fullName":"Validation Patient","dateOfBirth":"1990-01-01"}
                    """), "phoneNumber");
            assertValidationError(writeRole("POST", "/api/patients", id,
                    """
                    {"nationalId":"%s","fullName":"Validation Patient","dateOfBirth":"1990-01-01","phoneNumber":""}
                    """.formatted("a".repeat(51))), "nationalId");
            assertValidationError(writeRole("POST", "/api/appointments", id,
                    """
                    {"patientId":0,"doctorId":-1,"appointmentTime":"2030-01-01T10:00:00Z","durationMinutes":30}
                    """), "patientId", "doctorId");
            String registration = """
                    {"email":"validation@example.test","password":"<redacted-fixture>","fullName":"Test Staff"}
                    """;
            assertValidationError(writeRole("POST", "/api/auth/register?roleId=0", id, registration), "roleId");
            assertValidationError(writeRole("POST", "/api/auth/register", id, registration), "roleId");
            var wrongType = writeRole("POST", "/api/auth/register?roleId=do-not-echo-this", id, registration);
            assertValidationError(wrongType, "roleId");
            assertFalse(wrongType.body().contains("do-not-echo-this"));
            var multipart = request("/api/face-enrollments", id)
                    .header("Content-Type", "multipart/form-data; boundary=validation")
                    .POST(HttpRequest.BodyPublishers.ofString("--validation--\r\n"));
            assertValidationError(send(multipart.build()), "file");
            var wrongContent = request("/api/face-enrollments", id)
                    .header("Content-Type", "multipart/form-data; boundary=validation")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "--validation\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.txt\"\r\n"
                                    + "Content-Type: text/plain\r\n\r\nsynthetic\r\n--validation--\r\n"));
            assertValidationError(send(wrongContent.build()), "must be an image");
            var oversizedUpload = request("/api/face-enrollments", id)
                    .header("Content-Type", "multipart/form-data; boundary=validation")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "--validation\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.jpg\"\r\n"
                                    + "Content-Type: image/jpeg\r\n\r\n"
                                    + "x".repeat(1024 * 1024 + 1) + "\r\n--validation--\r\n"));
            var uploadError = send(oversizedUpload.build());
            assertEquals(413, uploadError.statusCode());
            assertEquals("The upload is too large. Choose a smaller image.",
                    com.jayway.jsonpath.JsonPath.parse(uploadError.body()).read("$.error", String.class));
            String oversizedPassword = registration.replace("<redacted-fixture>", "é".repeat(37));
            var passwordError = writeRole("POST", "/api/auth/register?roleId=2", id, oversizedPassword);
            assertValidationError(passwordError, "72 UTF-8 bytes");
            assertFalse(passwordError.body().contains("é".repeat(37)));
        } finally {
            usersRepository.deleteById(admin.getId());
        }
    }

    private static void assertValidationError(HttpResponse<String> response, String... fields) {
        assertEquals(400, response.statusCode());
        var json = com.jayway.jsonpath.JsonPath.parse(response.body());
        String error = json.read("$.error");
        for (String field : fields) {
            assertTrue(error.contains(field), () -> "Missing validation field: " + field);
        }
    }

    private HttpResponse<String> writeRole(String method, String path, Long userId, String json)
            throws Exception {
        return send(request(path, userId).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json)).build());
    }

    @Test
    void receptionistCanBookAndOnlyTheAssignedDoctorCanListTheBooking() throws Exception {
        Users otherDoctor = usersRepository.saveAndFlush(Users.builder()
                .role(rolesRepository.findByName("DOCTOR").orElseThrow())
                .email(UUID.randomUUID() + "@example.test")
                .passwordHash("test-fixture").fullName("Other Test Doctor").build());
        Users receptionist = usersRepository.saveAndFlush(Users.builder()
                .role(rolesRepository.findByName("RECEPTIONIST").orElseThrow())
                .email(UUID.randomUUID() + "@example.test")
                .passwordHash("test-fixture").fullName("Booking Test Receptionist").build());
        try {
            String body = """
                    {"patientId":%d,"doctorId":%d,"appointmentTime":"%s","durationMinutes":30}
                    """.formatted(testData.patient1Id(), testData.doctorId(), testData.startTime());
            var booking = send(request("/api/appointments", receptionist.getId())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build());
            assertEquals(200, booking.statusCode());
            Number bookedId = com.jayway.jsonpath.JsonPath.parse(booking.body()).read("$.id");

            var assigned = get("/api/appointments/me", testData.doctorId());
            assertEquals(200, assigned.statusCode());
            List<Number> ids = com.jayway.jsonpath.JsonPath.parse(assigned.body()).read("$[*].id");
            assertEquals(List.of(bookedId.longValue()), ids.stream().map(Number::longValue).toList());

            var other = get("/api/appointments/me", otherDoctor.getId());
            assertEquals(200, other.statusCode());
            List<?> otherRows = com.jayway.jsonpath.JsonPath.parse(other.body()).read("$[*]");
            assertTrue(otherRows.isEmpty());
        } finally {
            usersRepository.deleteById(receptionist.getId());
            usersRepository.deleteById(otherDoctor.getId());
        }
    }

    private HttpRequest.Builder request(String path, Long userId) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (userId != null) {
            request.header("Authorization", "Bearer " + jwt.generateToken(userId));
        }
        return request;
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Autowired
    private AppointmentsService appointmentsService;

    @Autowired
    private AppointmentsRepository appointmentsRepository;

    @Autowired
    private PatientsRepository patientsRepository;

    @Autowired
    private UsersRepository usersRepository;

    @Autowired
    private RolesRepository rolesRepository;

    @Autowired
    private DoctorSchedulesRepository schedulesRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;
    private TestData testData;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);

        testData = transactionTemplate.execute(status -> {

            Roles doctorRole = rolesRepository.findByName("DOCTOR")
                    .orElseThrow(() ->
                            new IllegalStateException("DOCTOR role not found")
                    );

            String uniqueId = UUID.randomUUID().toString();

            Users doctor = Users.builder()
                    .role(doctorRole)
                    .email("integration-doctor-" + uniqueId + "@example.test")
                    .passwordHash("test-password-hash")
                    .fullName("Integration Test Doctor")
                    .build();

            doctor = usersRepository.saveAndFlush(doctor);

            Patients patient1 = Patients.builder()
                    .nationalId("TEST-" + uniqueId + "-1")
                    .fullName("Integration Patient One")
                    .dateOfBirth(LocalDate.of(1990, 1, 1))
                    .phoneNumber("0000000001")
                    .build();

            patient1 = patientsRepository.saveAndFlush(patient1);

            Patients patient2 = Patients.builder()
                    .nationalId("TEST-" + uniqueId + "-2")
                    .fullName("Integration Patient Two")
                    .dateOfBirth(LocalDate.of(1992, 2, 2))
                    .phoneNumber("0000000002")
                    .build();

            patient2 = patientsRepository.saveAndFlush(patient2);

            LocalDate appointmentDate =
                    LocalDate.now(ZoneId.systemDefault()).plusDays(2);

            OffsetDateTime startTime = ZonedDateTime.of(
                    appointmentDate,
                    LocalTime.of(10, 0),
                    ZoneId.systemDefault()
            ).toOffsetDateTime();

            DoctorSchedules schedule = DoctorSchedules.builder()
                    .doctor(doctor)
                    .dayOfWeek(appointmentDate.getDayOfWeek().name())
                    .startTime(LocalTime.of(8, 0))
                    .endTime(LocalTime.of(18, 0))
                    .build();

            schedulesRepository.saveAndFlush(schedule);

            return new TestData(
                    doctor.getId(),
                    patient1.getId(),
                    patient2.getId(),
                    startTime
            );
        });

        assertNotNull(testData);
    }

    @AfterEach
    void cleanUp() {
        if (testData == null) {
            return;
        }

        transactionTemplate.execute(status -> {

            for (var appointment : appointmentsRepository.findByDoctorId(testData.doctorId())) {
                medicalNotesRepository.findByAppointmentId(appointment.getId())
                        .ifPresent(medicalNotesRepository::delete);
                appointmentsRepository.delete(appointment);
            }

            schedulesRepository.deleteAll(
                    schedulesRepository.findByDoctorId(testData.doctorId())
            );

            patientsRepository.deleteById(testData.patient1Id());
            patientsRepository.deleteById(testData.patient2Id());

            usersRepository.deleteById(testData.doctorId());

            return null;
        });
    }

    // TEST 1:
    // Two simultaneous overlapping bookings must not both succeed.
    @Test
    void onlyOneOfTwoConcurrentOverlappingBookingsSucceeds()
            throws Exception {

        List<Boolean> results = runConcurrently(

                () -> tryBooking(
                        testData.patient1Id(),
                        testData.startTime(),
                        60
                ),

                () -> tryBooking(
                        testData.patient2Id(),
                        testData.startTime().plusMinutes(15),
                        60
                )
        );

        long successfulBookings = results.stream()
                .filter(Boolean::booleanValue)
                .count();

        assertEquals(
                1,
                successfulBookings,
                "Exactly one overlapping booking should succeed."
        );

        assertEquals(
                1,
                appointmentsRepository.findByDoctorId(testData.doctorId())
                        .size()
        );
    }

    // TEST 2:
    // Two simultaneous bookings in separate time slots should both succeed.
    @Test
    void twoConcurrentNonOverlappingBookingsBothSucceed()
            throws Exception {

        List<Boolean> results = runConcurrently(

                () -> tryBooking(
                        testData.patient1Id(),
                        testData.startTime(),
                        30
                ),

                () -> tryBooking(
                        testData.patient2Id(),
                        testData.startTime().plusMinutes(60),
                        30
                )
        );

        long successfulBookings = results.stream()
                .filter(Boolean::booleanValue)
                .count();

        assertEquals(
                2,
                successfulBookings,
                "Both non-overlapping bookings should succeed."
        );

        assertEquals(
                2,
                appointmentsRepository.findByDoctorId(testData.doctorId())
                        .size()
        );
    }

    // TEST 3:
    // Two requests using the same version must not overwrite each other.
    @Test
    void onlyOneConcurrentUpdateWithSameVersionSucceeds()
            throws Exception {

        AppointmentsDto.Response created = runAsAdmin(() ->
                appointmentsService.create(
                        bookingRequest(
                                testData.patient1Id(),
                                testData.startTime(),
                                60
                        )
                )
        );

        assertNotNull(created.getVersion());

        List<Boolean> results = runConcurrently(

                () -> tryCancel(created.getId(), created.getVersion()),

                () -> tryCancel(created.getId(), created.getVersion())
        );

        long successfulUpdates = results.stream()
                .filter(Boolean::booleanValue)
                .count();

        assertEquals(
                1,
                successfulUpdates,
                "Only one update using the original version should succeed."
        );

        Appointments updated = appointmentsRepository
                .findById(created.getId())
                .orElseThrow();

        assertEquals("CANCELLED", updated.getStatus());
        assertEquals(
                created.getVersion() + 1,
                updated.getVersion()
        );
    }

    private boolean tryBooking(
            Long patientId,
            OffsetDateTime appointmentTime,
            int duration
    ) {
        try {
            appointmentsService.create(
                    bookingRequest(patientId, appointmentTime, duration)
            );

            return true;

        } catch (ConflictException exception) {
            return false;
        }
    }
    private <T> T runAsAdmin(Callable<T> operation) throws Exception {
        CustomUserDetails admin = new CustomUserDetails(
                1L,
                "integration-admin@example.test",
                "test-password",
                AuthorityUtils.createAuthorityList("ROLE_ADMIN")
        );

        var authentication = new UsernamePasswordAuthenticationToken(
                admin,
                null,
                admin.getAuthorities()
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);

        try {
            return operation.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
    private boolean tryCancel(Long appointmentId, Long version) {
        try {
            AppointmentsDto.StatusUpdateRequest request =
                    AppointmentsDto.StatusUpdateRequest.builder()
                            .status("CANCELLED")
                            .version(version)
                            .build();

            appointmentsService.updateStatus(appointmentId, request);

            return true;

        } catch (ConflictException exception) {
            return false;
        }
    }

    private AppointmentsDto.BookingRequest bookingRequest(
            Long patientId,
            OffsetDateTime appointmentTime,
            int duration
    ) {
        return AppointmentsDto.BookingRequest.builder()
                .patientId(patientId)
                .doctorId(testData.doctorId())
                .appointmentTime(appointmentTime)
                .durationMinutes(duration)
                .build();
    }

    // Starts both operations together using independent worker threads.
    private List<Boolean> runConcurrently(
            Callable<Boolean> first,
            Callable<Boolean> second
    ) throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Boolean> synchronizedFirst = () -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Start signal timed out.");
                }

                return runAsAdmin(first);
            };

            Callable<Boolean> synchronizedSecond = () -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Start signal timed out.");
                }


                return runAsAdmin(second);
            };

            Future<Boolean> firstResult =
                    executor.submit(synchronizedFirst);

            Future<Boolean> secondResult =
                    executor.submit(synchronizedSecond);

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Both threads must be ready before starting."
            );

            start.countDown();

            return List.of(
                    firstResult.get(20, TimeUnit.SECONDS),
                    secondResult.get(20, TimeUnit.SECONDS)
            );

        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private record TestData(
            Long doctorId,
            Long patient1Id,
            Long patient2Id,
            OffsetDateTime startTime
    ) {
    }
}


