
package com.caredesk.caredesk.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import com.caredesk.caredesk.exception.InvalidRequestException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

/** Adapts multipart enrollment and recognition requests to the configured CompreFace service. */
@Component
public class CompreFaceClient {

    private static final int MAX_ERROR_DETAIL_LENGTH = 1000;

    private static final Logger log =
            LoggerFactory.getLogger(CompreFaceClient.class);
    public record RecognitionResult(
            int detectedFaces,
            String subject,
            double similarity
    ) {}

    private final RestClient restClient;
    private final String apiKey;

    public CompreFaceClient(
            @Value("${app.compreface.base-url}") String baseUrl,
            @Value("${app.compreface.api-key}") String apiKey
    ) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .build();

        this.apiKey = apiKey;
    }

    /** Stores an image example under the supplied CompreFace subject identifier. */
    public void enroll(String subject, MultipartFile image) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "CompreFace API key is not configured."
            );
        }

        try {
            ByteArrayResource imageResource =
                    new ByteArrayResource(image.getBytes()) {
                        @Override
                        public String getFilename() {
                            return "face.jpg";
                        }
                    };

            MultiValueMap<String, Object> body =
                    new LinkedMultiValueMap<>();

            body.add("file", imageResource);

            String uri = UriComponentsBuilder
                    .fromPath("/api/v1/recognition/faces")
                    .queryParam("subject", subject)
                    .build()
                    .encode()
                    .toUriString();

            restClient.post()
                    .uri(uri)
                    .header("x-api-key", apiKey)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            String upstreamBody = sanitize(ex.getResponseBodyAsString());
            String detail = "CompreFace returned HTTP " + ex.getStatusCode().value()
                    + (upstreamBody.isBlank() ? "." : ": " + upstreamBody);
            log.error("CompreFace enrollment failed: {}", detail, ex);

            throw new CompreFaceException(detail, ex);

        } catch (ResourceAccessException ex) {
            Throwable cause = rootCause(ex);
            String causeMessage = sanitize(cause.getMessage());
            String detail = "Could not connect to CompreFace"
                    + (causeMessage.isBlank() ? "." : ": " + causeMessage);
            log.error("CompreFace enrollment failed: {}", detail, ex);

            throw new CompreFaceException(detail, ex);

        } catch (ResponseStatusException ex) {
            throw ex;

        } catch (Exception ex) {
            String detail = "Could not enroll the face with CompreFace: "
                    + sanitize(ex.getMessage());
            log.error("CompreFace enrollment failed", ex);

            throw new CompreFaceException(detail, ex);
        }
    }

    /** Returns the detected face count and best subject match from a recognition upload. */
    public RecognitionResult recognize(MultipartFile image) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "CompreFace API key is not configured."
            );
        }

        if (image == null || image.isEmpty()) {
            throw new InvalidRequestException("Please upload a face image.");
        }

        try {
            ByteArrayResource imageResource =
                    new ByteArrayResource(image.getBytes()) {
                        @Override
                        public String getFilename() {
                            return "face.jpg";
                        }
                    };

            MultiValueMap<String, Object> body =
                    new LinkedMultiValueMap<>();

            body.add("file", imageResource);

            Map<?, ?> response = restClient.post()
                    .uri("/api/v1/recognition/recognize")
                    .header("x-api-key", apiKey)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(Map.class);

            if (response == null || !(response.get("result") instanceof List<?> results)) {
                throw new IllegalStateException(
                        "Invalid recognition response from CompreFace."
                );
            }

            List<Map<?, ?>> faces = new ArrayList<>();

            for (Object item : results) {
                if (item instanceof Map<?, ?> face) {
                    faces.add(face);
                }
            }

            if (faces.size() != 1) {
                return new RecognitionResult(faces.size(), null, 0.0);
            }

            Object subjectsObject = faces.get(0).get("subjects");

            if (!(subjectsObject instanceof List<?> subjects)) {
                return new RecognitionResult(1, null, 0.0);
            }

            String bestSubject = null;
            double bestSimilarity = 0.0;

            for (Object item : subjects) {
                if (!(item instanceof Map<?, ?> subjectData)) {
                    continue;
                }

                Object subjectName = subjectData.get("subject");
                Object similarityValue = subjectData.get("similarity");

                if (!(subjectName instanceof String name)
                        || !(similarityValue instanceof Number similarity)) {
                    continue;
                }

                if (similarity.doubleValue() > bestSimilarity) {
                    bestSimilarity = similarity.doubleValue();
                    bestSubject = name;
                }
            }

            return new RecognitionResult(
                    1,
                    bestSubject,
                    bestSimilarity
            );

        } catch (RestClientResponseException ex) {
            String detail = "CompreFace recognition returned HTTP "
                    + ex.getStatusCode().value() + ": "
                    + sanitize(ex.getResponseBodyAsString());

            log.error("CompreFace recognition failed: {}", detail, ex);
            throw new CompreFaceException(detail, ex);

        } catch (ResourceAccessException ex) {
            Throwable cause = rootCause(ex);
            String detail = "Could not connect to CompreFace: "
                    + sanitize(cause.getMessage());

            log.error("CompreFace recognition failed: {}", detail, ex);
            throw new CompreFaceException(detail, ex);

        } catch (ResponseStatusException ex) {
            throw ex;

        } catch (Exception ex) {
            String detail = "Could not recognize the face with CompreFace: "
                    + sanitize(ex.getMessage());

            log.error("CompreFace recognition failed", ex);
            throw new CompreFaceException(detail, ex);
        }
    }

    private static Throwable rootCause(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    private static String sanitize(String detail) {
        if (detail == null) {
            return "";
        }

        String singleLine = detail.replaceAll("[\\r\\n\\t]+", " ").trim();
        return singleLine.length() <= MAX_ERROR_DETAIL_LENGTH
                ? singleLine
                : singleLine.substring(0, MAX_ERROR_DETAIL_LENGTH) + "...";
    }
}
