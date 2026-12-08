package com.caredesk.caredeskdesktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ApiClientTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendsPatchWithVersionAndReadsUpdatedAppointment() throws Exception {
        var captured = new AtomicReference<CapturedRequest>();
        String baseUrl = startServer(200, """
                {"id":42,"status":"COMPLETED","version":8}
                """, captured);

        AppointmentResponse updated = ApiClient.updateAppointmentStatus(baseUrl, 42L, "COMPLETED", 7L);

        CapturedRequest request = captured.get();
        assertEquals("PATCH", request.method());
        assertEquals("/api/appointments/42/status", request.path());
        assertEquals("application/json", request.contentType());
        assertEquals(new ObjectMapper().readTree("""
                {"status":"COMPLETED","version":7}
                """), request.body());
        assertEquals(42L, updated.id());
        assertEquals("COMPLETED", updated.status());
        assertEquals(8L, updated.version());
    }

    @Test
    void exposesStaleVersionConflictAndServerMessage() throws Exception {
        var captured = new AtomicReference<CapturedRequest>();
        String baseUrl = startServer(409, """
                {"error":"Appointment was updated. Refresh before trying again."}
                """, captured);

        ApiException error = assertThrows(ApiException.class,
                () -> ApiClient.updateAppointmentStatus(baseUrl, 42L, "COMPLETED", 7L));

        assertEquals(409, error.getStatusCode());
        assertEquals("Appointment was updated. Refresh before trying again.", error.getMessage());
        assertEquals(7, captured.get().body().path("version").intValue());
    }

    private String startServer(int status, String response, AtomicReference<CapturedRequest> captured)
            throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/appointments/42/status", exchange -> {
            try (exchange) {
                captured.set(new CapturedRequest(
                        exchange.getRequestMethod(),
                        exchange.getRequestURI().toString(),
                        exchange.getRequestHeaders().getFirst("Content-Type"),
                        new ObjectMapper().readTree(exchange.getRequestBody())));
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api";
    }

    private record CapturedRequest(String method, String path, String contentType, JsonNode body) {}
}
