
package com.caredesk.caredeskdesktop;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

public class DashboardController {

    @FXML
    private Button usersButton;

    @FXML
    private Label userLabel;

    @FXML
    private Label welcomeLabel;

    @FXML
    private void initialize() {
        usersButton.setVisible(Session.isAdmin());
        usersButton.managedProperty().bind(usersButton.visibleProperty());

        if (!Session.isLoggedIn()) {
            return;
        }

        var user = Session.getCurrentUser();

        userLabel.setText(user.fullName());

        welcomeLabel.setText(
                "Logged in as " + user.fullName()
        );
    }

    @FXML
    private void handleUsers() {
        if (Session.isAdmin()) {
            SceneManager.show("users-view.fxml");
        }
    }

    @FXML
    private void handleDashboard() {
        SceneManager.show("dashboard-view.fxml");
    }

    @FXML
    private void handlePatients() {
        SceneManager.show("patients-view.fxml");
    }

    @FXML
    private void handleAppointments() {
        SceneManager.show("appointments-view.fxml");
        }

    @FXML
    private void handleSchedules() {
        SceneManager.show("doctor-schedules-view.fxml");
    }

    @FXML
    private void handleMedicalNotes() {
        SceneManager.show("medical-notes-view.fxml");
    }

    @FXML
    private void handleLogout() {

        Session.logout();

        SceneManager.show("login-view.fxml");
    }

    private void showNotImplemented(String section) {

        Alert alert = new Alert(Alert.AlertType.INFORMATION);

        alert.setTitle("CareDesk");
        alert.setHeaderText(section);
        alert.setContentText(
                "We will implement this screen in the next steps."
        );

        alert.showAndWait();
    }
    @FXML
    private void handleCamera() {
        SceneManager.show("camera-preview-view.fxml");
    }
    @FXML
    private void handleRegisterFace() {
        SceneManager.showCamera(CameraMode.ENROLL);
    }
}

