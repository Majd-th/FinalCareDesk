
package com.caredesk.caredeskdesktop.api;

import com.caredesk.caredeskdesktop.Session;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** Synchronous REST client intended for JavaFX background tasks. */
public class ApiClient {

    public static final String BASE_URL =
            "http://localhost:8080/api";

    private static final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

    private static final ObjectMapper mapper =
            new ObjectMapper()
                    .registerModule(new JavaTimeModule())
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    // ================= AUTH =================

    /** Exchanges password credentials for the identity and JWT used by the desktop session. */
    public static LoginResponse login(
            String email,
            String password
    ) {
        return post(
                "/auth/login",
                new LoginRequest(email, password),
                LoginResponse.class
        );
    }

    // ================= PATIENTS =================

    public static List<PatientResponse> getPatients() {
        return get(
                "/patients",
                new TypeReference<List<PatientResponse>>() {}
        );
    }

    public static PatientResponse getPatient(Long id) {
        return get(
                "/patients/" + id,
                new TypeReference<PatientResponse>() {}
        );
    }

    public static PatientResponse createPatient(PatientRequest request) {
        return post(
                "/patients",
                request,
                PatientResponse.class
        );
    }

    public static PatientResponse updatePatient(
            Long id,
            PatientRequest request
    ) {
        return put(
                "/patients/" + id,
                request,
                PatientResponse.class
        );
    }

    public static void deletePatient(Long id) {
        delete("/patients/" + id);
    }

    // ================= APPOINTMENTS =================

    /** Loads the appointment list for callers allowed to access the unscoped REST endpoint. */
    public static List<AppointmentResponse> getAppointments() {
        return get(
                "/appointments",
                new TypeReference<List<AppointmentResponse>>() {}
        );
    }

    public static AppointmentResponse getAppointment(Long id) {
        return get(
                "/appointments/" + id,
                new TypeReference<AppointmentResponse>() {}
        );
    }

    /** Loads a doctor's appointments for the requested status, subject to backend access rules. */
    public static List<AppointmentResponse> getDoctorAppointments(
            Long doctorId,
            String status
    ) {
        return get(
                "/appointments/doctor/" + doctorId
                        + "?status=" + encode(status),
                new TypeReference<List<AppointmentResponse>>() {}
        );
    }

    /** Submits a booking and returns the server-assigned ID and version. */
    public static AppointmentResponse createAppointment(
            BookingRequest request
    ) {
        return post(
                "/appointments",
                request,
                AppointmentResponse.class
        );
    }

    /**
     * Sends a status transition with the version from the selected appointment.
     *
     * @param id appointment ID
     * @param status requested transition
     * @param version version from the loaded row
     * @return the resulting appointment and version
     * @throws ApiException if the transition fails, including a stale-version conflict
     */
    public static AppointmentResponse updateAppointmentStatus(Long id, String status, Long version) {
        return updateAppointmentStatus(BASE_URL, id, status, version);
    }

    static AppointmentResponse updateAppointmentStatus(String baseUrl, Long id, String status, Long version) {
        try {
            String payload = mapper.writeValueAsString(new AppointmentStatusRequest(status, version));
            HttpRequest request = requestBuilder(URI.create(baseUrl + "/appointments/" + id + "/status"))
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            return read(send(request), AppointmentResponse.class);
        } catch (IOException e) {
            throw new ApiException(0, "Could not prepare the appointment status request.");
        }
    }

    private record AppointmentStatusRequest(String status, Long version) {}

    public static void deleteAppointment(Long id) {
        delete("/appointments/" + id);
    }



    // ================= DOCTOR SCHEDULES =================

    /** Loads visible schedules through REST for staff schedule views. */
    public static List<DoctorScheduleResponse> getDoctorSchedules() {
        return get(
                "/doctor-schedules",
                new TypeReference<List<DoctorScheduleResponse>>() {}
        );
    }

    public static DoctorScheduleResponse getDoctorSchedule(Long id) {
        return get(
                "/doctor-schedules/" + id,
                new TypeReference<DoctorScheduleResponse>() {}
        );
    }

    public static DoctorScheduleResponse createDoctorSchedule(
            DoctorScheduleRequest request
    ) {
        return post(
                "/doctor-schedules",
                request,
                DoctorScheduleResponse.class
        );
    }

    public static DoctorScheduleResponse updateDoctorSchedule(
            Long id,
            DoctorScheduleRequest request
    ) {
        return put(
                "/doctor-schedules/" + id,
                request,
                DoctorScheduleResponse.class
        );
    }

    public static void deleteDoctorSchedule(Long id) {
        delete("/doctor-schedules/" + id);
    }

    //==================Medical NOtes ===============
    public static void deleteMedicalNotes(Long id) {
        delete("/medical-notes/" + id);
    }

    public static List<MedicalNotesResponse> getAllMedicalNotes() {
        return get(
                "/medical-notes",new TypeReference<List<MedicalNotesResponse>>() {}
        );
    }
    public static MedicalNotesResponse getMedicalNotes(Long id) {
        return get("/medical-notes/" + id, new TypeReference<MedicalNotesResponse>() {

            }
        );
    }
    public static MedicalNotesResponse createMedicalNotes(
            Long appointmentId,
            MedicalNotesRequest request
    ) {
        return post(
                "/medical-notes/appointment/" + appointmentId,
                request,
                MedicalNotesResponse.class
        );
    }

    public static MedicalNotesResponse updateMedicalNotes(
            Long id,MedicalNotesRequest request
    )
    {
        return put("/medical-notes/" + id,request,MedicalNotesResponse.class);
    }
    // ================= GENERIC GET =================

    private static <T> T get(
            String path,
            TypeReference<T> type
    ) {
        HttpRequest request = requestBuilder(path)
                .GET()
                .build();

        return read(send(request), type);
    }

    // ================= GENERIC POST =================

    private static <T> T post(
            String path,
            Object payload,
            Class<T> type
    ) {
        try {
            HttpRequest request = requestBuilder(path)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            mapper.writeValueAsString(payload)
                    ))
                    .build();

            return read(send(request), type);

        } catch (IOException e) {
            throw new ApiException(
                    0, "Could not prepare the request."
            );
        }
    }

    // ================= GENERIC PUT =================

    private static <T> T put(
            String path,
            Object payload,
            Class<T> type
    ) {
        try {
            HttpRequest request = requestBuilder(path)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(
                            mapper.writeValueAsString(payload)
                    ))
                    .build();

            return read(send(request), type);

        } catch (IOException e) {
            throw new ApiException(
                    0, "Could not prepare the request."
            );
        }
    }

    // ================= GENERIC DELETE =================

    private static void delete(String path) {
        HttpRequest request = requestBuilder(path)
                .DELETE()
                .build();

        send(request);
    }

    // ================= JSON RESPONSE =================

    private static <T> T read(String body, Class<T> type) {
        try {
            return mapper.readValue(body, type);
        } catch (IOException e) {
            throw new ApiException(
                    0, "The server returned an unreadable response."
            );
        }
    }

    private static <T> T read(
            String body,
            TypeReference<T> type
    ) {
        try {
            return mapper.readValue(body, type);
        } catch (IOException e) {
            throw new ApiException(
                    0, "The server returned an unreadable response."
            );
        }
    }

    // ================= REQUEST BUILDER =================

    private static HttpRequest.Builder requestBuilder(String path) {
        return requestBuilder(URI.create(BASE_URL + path));
    }

    private static HttpRequest.Builder requestBuilder(URI uri) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json");

        if (Session.isLoggedIn()) {
            builder.header(
                    "Authorization",
                    "Bearer " + Session.getCurrentUser().token()
            );
        }

        return builder;
    }
    private static HttpRequest createFaceRequest(
            String path,
            byte[] imageBytes,
            boolean authenticated
    ) {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new ApiException(400, "No camera image was provided.");
        }

        String boundary = "----CareDeskBoundary" + UUID.randomUUID();

        ByteArrayOutputStream body = new ByteArrayOutputStream();

        body.writeBytes((
                "--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"file\"; filename=\"face.jpg\"\r\n" +
                        "Content-Type: image/jpeg\r\n\r\n"
        ).getBytes(StandardCharsets.UTF_8));

        body.writeBytes(imageBytes);

        body.writeBytes((
                "\r\n--" + boundary + "--\r\n"
        ).getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder builder;

        if (authenticated) {
            // Enrollment requires the current user's JWT.
            builder = requestBuilder(path);
        } else {
            // Face login is public and must not depend on an existing session.
            builder = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + path))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json");
        }

        return builder
                .header(
                        "Content-Type",
                        "multipart/form-data; boundary=" + boundary
                )
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
    }

    // ================= HTTP SEND =================

    private static String send(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            int status = response.statusCode();

            if (status >= 200 && status < 300) {
                return response.body();
            }

            throw new ApiException(
                    status,
                    extractErrorMessage(response.body(), status)
            );

        } catch (ConnectException e) {
            throw new ApiException(
                    0, "Could not connect to Spring Boot server."
            );
        } catch (IOException e) {
            throw new ApiException(
                    0, "The network request failed. Check the connection and try again."
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(0, "Request interrupted.");
        }
    }

    // ================= ERROR HANDLING =================

    private static String extractErrorMessage(
            String body,
            int status
    ) {
        try {
            JsonNode node = mapper.readTree(body);

            if (node == null) {
                return "Server error with status code: " + status;
            }

            if (node.hasNonNull("detail")) {
                return node.get("detail").asText();
            }

            if (node.hasNonNull("message")) {
                return node.get("message").asText();
            }

            if (node.hasNonNull("error")) {
                return node.get("error").asText();
            }

        } catch (IOException ignored) {
        }

        return "Server error with status code: " + status;
    }

    private static String encode(String value) {
        return URLEncoder.encode(
                value, StandardCharsets.UTF_8
        );
    }
    // ================= USERS =================

    public static List<UserResponse> getUsers() {
        return get("/users", new TypeReference<List<UserResponse>>() {});
    }

    public static List<RoleResponse> getRoles() {
        return get("/roles", new TypeReference<List<RoleResponse>>() {});
    }

    public static UserResponse registerUser(String fullName, String email, String password, int roleId) {
        LoginResponse created = post("/auth/register?roleId=" + roleId,
                java.util.Map.of("fullName", fullName, "email", email, "password", password),
                LoginResponse.class);
        return new UserResponse(created.id(), created.email(), created.fullName(), created.role());
    }

    public static List<UserResponse> getDoctors() {
        return get(
                "/users/doctors",
                new TypeReference<List<UserResponse>>() {}
        );
    }

    // ================= FACE AUTHENTICATION =================

    /** Submits a face capture without requiring an existing session and returns the login response. */
    public static LoginResponse loginWithFace(byte[] imageBytes) {
        HttpRequest request = createFaceRequest(
                "/auth/face-login",
                imageBytes,
                false
        );

        return read(send(request), LoginResponse.class);
    }

    /** Uploads a face image for the staff account in the current session. */
    public static void enrollFace(byte[] imageBytes) {
        HttpRequest request = createFaceRequest(
                "/face-enrollments",
                imageBytes,
                true
        );

        send(request);
    }
}
