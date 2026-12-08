
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiClient;
import com.caredesk.caredeskdesktop.api.ApiException;
import com.caredesk.caredeskdesktop.api.LoginResponse;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import org.openpnp.capture.OpenPnpCapture;
import org.openpnp.capture.CaptureDevice;
import org.openpnp.capture.CaptureFormat;
import org.openpnp.capture.CaptureStream;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Owns camera preview and capture for the enrollment and face-login workflows. */
public class CameraPreviewController {

    @FXML
    private ImageView cameraImageView;

    @FXML
    private Label statusLabel;

    // The view lifecycle, task reference, and displayed JPEG belong to the FX thread.
    private boolean active;
    private Task<?> faceTask;
    private AtomicBoolean previewRunning;
    private byte[] displayedFrameJpeg;

    private CameraMode mode = CameraMode.LOGIN;

    /** Configures and starts this camera view after it becomes the current scene. */
    void activate(CameraMode mode) {
        this.mode = mode;
        active = true;
        startCamera();
    }

    /** Invalidates queued callbacks before cancelling the request and stopping the preview. */
    void deactivate() {
        active = false;
        Task<?> pending = faceTask;
        faceTask = null;
        if (pending != null) {
            pending.cancel(true);
        }
        stopCamera();
    }

    private void startCamera() {
        if (!active || previewRunning != null) {
            return;
        }
        AtomicBoolean running = new AtomicBoolean(true);
        previewRunning = running;

        statusLabel.setText("Starting camera...");

        Thread cameraThread = new Thread(() -> {
            OpenPnpCapture capture = null;
            CaptureStream stream = null;

            try {
                capture = new OpenPnpCapture();

                List<CaptureDevice> devices = capture.getDevices();

                if (devices.isEmpty()) {
                    throw new IllegalStateException("No camera was detected.");
                }

                CaptureDevice camera = devices.get(0);

                if (camera.getFormats().isEmpty()) {
                    throw new IllegalStateException(
                            "The selected camera has no supported formats."
                    );
                }

                CaptureFormat format = camera.getFormats().get(0);
                stream = camera.openStream(format);

                Platform.runLater(() -> {
                    if (active && previewRunning == running) {
                        statusLabel.setText("Camera ready: " + camera.getName());
                    }
                });

                while (running.get()) {
                    BufferedImage frame = stream.capture();

                    if (frame == null) {
                        continue;
                    }

                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    if (!ImageIO.write(frame, "jpg", output)) {
                        throw new IllegalStateException("JPEG encoder unavailable");
                    }
                    byte[] jpeg = output.toByteArray();
                    Image fxImage = new Image(new ByteArrayInputStream(jpeg));

                    Platform.runLater(() -> {
                        if (active && previewRunning == running && running.get()) {
                            displayedFrameJpeg = jpeg;
                            cameraImageView.setImage(fxImage);
                        }
                    });

                    Thread.sleep(100);
                }

            } catch (Exception e) {
                if (running.get()) {
                    Platform.runLater(() -> {
                        if (active && previewRunning == running) {
                            stopCamera();
                            statusLabel.setText("Camera unavailable.");
                            showError("Could not use the camera. Check that it is connected and available.");
                        }
                    });
                }

            } finally {
                running.set(false);

                if (stream != null) {
                    stream.close();
                }

                if (capture != null) {
                    capture.close();
                }
            }

        }, "CareDesk-Camera-Thread");

        cameraThread.setDaemon(true);
        cameraThread.start();
    }

    @FXML
    private void handleCapture() {
        if (!active || faceTask != null) {
            return;
        }

        byte[] imageBytes = displayedFrameJpeg;
        if (imageBytes == null) {
            statusLabel.setText("Camera is not ready yet.");
            return;
        }

        stopCamera();
        statusLabel.setText(mode == CameraMode.LOGIN ? "Verifying your face..." : "Registering your face...");
        if (mode == CameraMode.LOGIN) {
            performFaceLogin(imageBytes);
        } else {
            performFaceEnrollment(imageBytes);
        }
    }

    private void performFaceLogin(byte[] imageBytes) {

        Task<LoginResponse> task = new Task<>() {
            @Override
            protected LoginResponse call() {
                return ApiClient.loginWithFace(imageBytes);
            }
        };

        startTask(task, "CareDesk-Face-Login", response -> {
            Session.login(response);
            showInformation("Face login successful", "Welcome to CareDesk.");
            if (active) {
                SceneManager.show("dashboard-view.fxml");
            }
        });
    }

    private void performFaceEnrollment(byte[] imageBytes) {

        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                ApiClient.enrollFace(imageBytes);
                return null;
            }
        };

        startTask(task, "CareDesk-Face-Enrollment", ignored -> {
            showInformation("Face registered", "Your face has been registered successfully.");
            if (active) {
                SceneManager.show("dashboard-view.fxml");
            }
        });
    }

    private <T> void startTask(Task<T> task, String threadName, Consumer<T> onSuccess) {
        faceTask = task;
        task.setOnSucceeded(event -> {
            if (finishTask(task)) {
                onSuccess.accept(task.getValue());
            }
        });
        task.setOnFailed(event -> {
            if (finishTask(task)) {
                handleRequestFailure(task.getException());
                startCamera();
            }
        });
        task.setOnCancelled(event -> finishTask(task));

        Thread thread = new Thread(task, threadName);
        thread.setDaemon(true);
        thread.start();
    }

    private boolean finishTask(Task<?> task) {
        if (!active || faceTask != task) {
            return false;
        }
        faceTask = null;
        return true;
    }

    private void handleRequestFailure(Throwable error) {

        if (error instanceof ApiException apiError) {

            if (apiError.getStatusCode() == 401) {
                showError(
                        mode == CameraMode.LOGIN
                                ? "Face not recognized. Please try again or use your password."
                                : "Your session has expired. Please log in again."
                );
                return;
            }

            if (apiError.getStatusCode() == 409) {
                showError("A face is already registered for this account.");
                return;
            }

            showError(apiError.getMessage());

        } else {
            showError("An unexpected error occurred.");
        }
    }

    @FXML
    private void handleBack() {
        deactivate();

        if (mode == CameraMode.LOGIN) {
            SceneManager.show("login-view.fxml");
        } else {
            SceneManager.show("dashboard-view.fxml");
        }
    }

    private void stopCamera() {
        displayedFrameJpeg = null;
        if (previewRunning != null) {
            previewRunning.set(false);
            previewRunning = null;
        }
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("CareDesk");
        alert.setHeaderText("Operation failed");
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showInformation(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("CareDesk");
        alert.setHeaderText(title);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
