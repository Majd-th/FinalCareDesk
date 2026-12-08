package com.caredesk.caredeskdesktop.api;

import com.caredesk.caredeskdesktop.Session;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/** Routes staff workflow reads to the gRPC doctor directory and role-appropriate REST appointment endpoints. */
public final class StaffWorkflowApi {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    private StaffWorkflowApi() {}

    /** Lists active doctors using the staff directory response. */
    public static List<DoctorDirectoryEntry> getDoctors() {
        return DoctorGrpcClient.listDoctorDirectory();
    }

    /** Uses the signed-in doctor's own appointment endpoint, or the staff appointment list for other roles. */
    public static List<AppointmentResponse> getAppointmentsForCurrentRole() {
        var user = Session.getCurrentUser();
        if (user != null && ("DOCTOR".equalsIgnoreCase(user.role())
                || "ROLE_DOCTOR".equalsIgnoreCase(user.role()))) {
            return get("/appointments/me", new TypeReference<>() {});
        }
        return ApiClient.getAppointments();
    }

    private static <T> T get(String path, TypeReference<T> type) {
        var user = Session.getCurrentUser();
        if (!Session.isLoggedIn() || user == null) {
            throw new ApiException(401, "Sign in again to continue.");
        }
        var request = HttpRequest.newBuilder(URI.create(ApiClient.BASE_URL + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + user.token())
                .GET().build();
        try {
            var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ApiException(response.statusCode(),
                        "Could not load staff workflow data (HTTP " + response.statusCode() + ").");
            }
            return JSON.readValue(response.body(), type);
        } catch (IOException ex) {
            throw new ApiException(0, "Could not load staff workflow data.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(0, "The request was interrupted.");
        }
    }
}
