package com.caredesk.caredeskdesktop.api;

import com.caredesk.caredeskdesktop.Session;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Submits admin user changes using the current administrator's session. */
public final class UserManagementApi {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    private static final ObjectMapper JSON = new ObjectMapper();

    private UserManagementApi() {}

    /** Creates a staff account without replacing the administrator's session. */
    public static void create(String fullName, String email, String password, int roleId) {
        send("POST", "/users", Map.of("fullName", fullName, "email", email,
                "password", password, "roleId", roleId));
    }

    /** Updates an existing account's full name, email, and role. */
    public static void update(Long id, String fullName, String email, int roleId) {
        send("PUT", "/users/" + id, Map.of("fullName", fullName, "email", email, "roleId", roleId));
    }

    /** Sends DELETE for the selected account, which the backend deactivates. */
    public static void deactivate(Long id) {
        send("DELETE", "/users/" + id, null);
    }

    private static void send(String method, String path, Map<String, ?> payload) {
        var user = Session.getCurrentUser();
        if (user == null) {
            throw new ApiException(401, "Sign in again to continue.");
        }
        try {
            var request = HttpRequest.newBuilder(URI.create(ApiClient.BASE_URL + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + user.token())
                    .header("Content-Type", "application/json")
                    .method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload)))
                    .build();
            var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new ApiException(status, errorMessage(response.body(), status));
            }
        } catch (IOException ex) {
            throw new ApiException(0, "Could not complete the request. Refresh the list before retrying.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(0, "The request was interrupted. Refresh the list before retrying.");
        }
    }

    private static String errorMessage(String body, int status) {
        try {
            var error = JSON.readTree(body);
            if (error != null && error.path("error").isTextual()) {
                return error.path("error").asText();
            }
        } catch (IOException ignored) {
            // A proxy may return a non-JSON error response.
        }
        return "The server could not complete the request (HTTP " + status + ").";
    }
}
