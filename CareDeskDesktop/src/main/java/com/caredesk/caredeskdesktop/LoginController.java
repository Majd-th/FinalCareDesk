
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiClient;
import com.caredesk.caredeskdesktop.api.ApiException;
import com.caredesk.caredeskdesktop.api.LoginResponse;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController {

    @FXML
    private TextField emailField;

    @FXML
    private PasswordField passwordField;

    @FXML
    private Label errorLabel;

    @FXML
    private Button loginButton;

    @FXML
    private Button faceLoginButton;

    @FXML
    private void initialize() {
        faceLoginButton.disableProperty().bind(loginButton.disabledProperty());
    }

    @FXML
    private void handleLogin() {

        String email = emailField.getText().trim();
        String password = passwordField.getText();

        // Check empty fields
        if (email.isBlank() || password.isBlank()) {
            errorLabel.setText("Please enter your email and password.");
            return;
        }

        if (!FormFeedback.validEmail(email)) {
            errorLabel.setText("Enter a valid email address (up to 255 characters).");
            return;
        }
        if (!FormFeedback.fitsPasswordLimit(password)) {
            errorLabel.setText("Password must be at most 72 UTF-8 bytes.");
            return;
        }

        loginButton.setDisable(true);
        errorLabel.getStyleClass().remove("error-text");
        errorLabel.setText("Signing in...");

        // Send login request in background
        Task<LoginResponse> task = new Task<>() {
            @Override
            protected LoginResponse call() {
                return ApiClient.login(email, password);
            }
        };


        task.setOnSucceeded(event -> {

            LoginResponse response = task.getValue();

            // Store authenticated user
            Session.login(response);

            // Clear password field
            passwordField.clear();

            // Open dashboard
            SceneManager.show("dashboard-view.fxml");
        });


        // Login failed
        task.setOnFailed(event -> {

            Throwable error = task.getException();

            errorLabel.getStyleClass().add("error-text");

            if (error instanceof ApiException apiError) {

                if (apiError.getStatusCode() == 401) {
                    errorLabel.setText("Invalid email or password.");
                } else {
                    errorLabel.setText(apiError.getMessage());
                }

            } else {
                errorLabel.setText("Unexpected error occurred.");
            }

            loginButton.setDisable(false);
        });

        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }
    @FXML
    private void handleFaceLogin() {
        SceneManager.showCamera(CameraMode.LOGIN);
    }
}
