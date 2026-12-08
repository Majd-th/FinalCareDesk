
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.*;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.geometry.Insets;

import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class PatientsController {

    @FXML private TableView<PatientResponse> patientsTable;

    @FXML private TableColumn<PatientResponse, Long> idColumn;
    @FXML private TableColumn<PatientResponse, String> nationalIdColumn;
    @FXML private TableColumn<PatientResponse, String> nameColumn;
    @FXML private TableColumn<PatientResponse, LocalDate> dobColumn;
    @FXML private TableColumn<PatientResponse, String> phoneColumn;
    @FXML private TableColumn<PatientResponse, String> allergiesColumn;
    @FXML private TableColumn<PatientResponse, String> statusColumn;

    @FXML private Label statusLabel;

    @FXML private Button refreshButton;
    @FXML private Button addButton;
    @FXML private Button editButton;
    @FXML private Button deleteButton;

    private boolean busy = false;

    // ================= INITIALIZE =================

    @FXML
    private void initialize() {

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(
                        data.getValue().patientId()
                ));

        nationalIdColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().nationalId()
                ));

        nameColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().fullName()
                ));

        dobColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(
                        data.getValue().dateOfBirth()
                ));

        phoneColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().phoneNumber()
                ));

        allergiesColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().allergies()
                ));

        statusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().status()
                ));

        patientsTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldValue, newValue) ->
                        updateButtons()
                );

        updateButtons();
        loadPatients();
    }

    // ================= ROLE PERMISSIONS =================

    private boolean canManagePatients() {

        if (!Session.isLoggedIn()) {
            return false;
        }

        String role = Session.getCurrentUser().role();

        return "ADMIN".equals(role)
                || "ROLE_ADMIN".equals(role)
                || "RECEPTIONIST".equals(role)
                || "ROLE_RECEPTIONIST".equals(role);
    }

    private void updateButtons() {

        boolean selected =
                patientsTable.getSelectionModel()
                        .getSelectedItem() != null;

        boolean canManage = canManagePatients();

        refreshButton.setDisable(busy);

        addButton.setDisable(
                busy || !canManage
        );

        editButton.setDisable(
                busy || !canManage || !selected
        );

        deleteButton.setDisable(
                busy || !canManage || !selected
        );
    }

    // ================= BACKGROUND TASK =================

    private <T> void runTask(
            Supplier<T> action,
            Consumer<T> onSuccess
    ) {

        busy = true;
        updateButtons();

        Task<T> task = new Task<>() {

            @Override
            protected T call() {
                return action.get();
            }
        };

        task.setOnSucceeded(event -> {

            busy = false;
            updateButtons();

            onSuccess.accept(task.getValue());
        });

        task.setOnFailed(event -> {

            busy = false;
            updateButtons();

            statusLabel.setText(
                    FormFeedback.requestError(task.getException())
            );
        });

        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }

    // ================= GET PATIENTS =================

    private void loadPatients() {

        statusLabel.setText("Loading patients...");

        runTask(
                DoctorGrpcClient::listPatients,
                patients -> {

                    patientsTable.getItems().setAll(patients);

                    statusLabel.setText(
                            patients.isEmpty() ? "No patients found." : patients.size() + " patient(s) loaded."
                    );
                }
        );
    }

    // ================= REFRESH =================

    @FXML
    private void handleRefresh() {
        loadPatients();
    }

    // ================= ADD PATIENT =================

    @FXML
    private void handleAdd() {

        if (!canManagePatients()) {
            return;
        }

        showPatientForm(null);
    }

    // ================= EDIT PATIENT =================

    @FXML
    private void handleEdit() {

        if (!canManagePatients()) {
            return;
        }

        PatientResponse selected =
                patientsTable.getSelectionModel()
                        .getSelectedItem();

        if (selected != null) {
            showPatientForm(selected);
        }
    }

    // ================= PATIENT FORM =================

    private void showPatientForm(PatientResponse patient) {

        boolean editing = patient != null;

        Dialog<PatientRequest> dialog = new Dialog<>();

        dialog.setTitle(
                editing ? "Edit Patient" : "Add Patient"
        );

        dialog.setHeaderText(
                editing
                        ? "Update patient information"
                        : "Register a new patient"
        );

        ButtonType saveType = new ButtonType(
                "Save",
                ButtonBar.ButtonData.OK_DONE
        );

        dialog.getDialogPane().getButtonTypes().addAll(
                saveType,
                ButtonType.CANCEL
        );

        TextField nationalId = new TextField();
        TextField fullName = new TextField();
        DatePicker dateOfBirth = new DatePicker();
        TextField phoneNumber = new TextField();
        TextField allergies = new TextField();

        // Fill fields when editing an existing patient
        if (editing) {

            nationalId.setText(patient.nationalId());
            fullName.setText(patient.fullName());
            dateOfBirth.setValue(patient.dateOfBirth());
            phoneNumber.setText(patient.phoneNumber());
            allergies.setText(patient.allergies());
        }

        GridPane grid = new GridPane();

        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(15));

        grid.addRow(
                0,
                new Label("National ID:"),
                nationalId
        );

        grid.addRow(
                1,
                new Label("Full Name:"),
                fullName
        );

        grid.addRow(
                2,
                new Label("Date of Birth:"),
                dateOfBirth
        );

        grid.addRow(
                3,
                new Label("Phone:"),
                phoneNumber
        );

        grid.addRow(
                4,
                new Label("Allergies:"),
                allergies
        );

        dialog.getDialogPane().setContent(grid);

        Button saveButton =
                (Button) dialog.getDialogPane()
                        .lookupButton(saveType);

        // ================= VALIDATION =================

        FormFeedback.validateBeforeClosing(saveButton, () -> {
            String id = nationalId.getText().trim();
            String name = fullName.getText().trim();
            LocalDate birthDate = FormFeedback.commitDate(dateOfBirth);
            if (id.isBlank() || name.isBlank() || birthDate == null || !birthDate.isBefore(LocalDate.now())) {
                return "Enter a national ID, full name, and a date of birth in the past.";
            }
            if (id.length() > 50 || name.length() > 255 || phoneNumber.getText().trim().length() > 255) {
                return "National ID allows up to 50 characters. Full name and phone number allow up to 255 each.";
            }
            return null;
        }, this::showError);

        // ================= CREATE REQUEST =================

        dialog.setResultConverter(button -> {

            if (button == saveType) {

                return new PatientRequest(
                        nationalId.getText().trim(),
                        fullName.getText().trim(),
                        dateOfBirth.getValue(),
                        phoneNumber.getText().trim(),
                        allergies.getText().trim()
                );
            }

            return null;
        });

        Optional<PatientRequest> result =
                dialog.showAndWait();

        // ================= POST OR PUT =================

        result.ifPresent(request -> {
            statusLabel.setText(editing ? "Updating patient..." : "Registering patient...");

            if (editing) {

                runTask(
                        () -> ApiClient.updatePatient(
                                patient.patientId(),
                                request
                        ),
                        updated -> loadPatients()
                );

            } else {

                runTask(
                        () -> ApiClient.createPatient(request),
                        created -> loadPatients()
                );
            }
        });
    }

    // ================= DELETE PATIENT =================

    @FXML
    private void handleDelete() {

        if (!canManagePatients()) {
            return;
        }

        PatientResponse selected =
                patientsTable.getSelectionModel()
                        .getSelectedItem();

        if (selected == null) {
            return;
        }

        Alert confirmation =
                new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.setTitle("Delete Patient");

        confirmation.setHeaderText(
                "Delete " + selected.fullName() + "?"
        );

        confirmation.setContentText(
                "Are you sure you want to delete this patient?"
        );

        Optional<ButtonType> answer =
                confirmation.showAndWait();

        if (answer.isPresent()
                && answer.get() == ButtonType.OK) {

            runTask(
                    () -> {

                        ApiClient.deletePatient(
                                selected.patientId()
                        );

                        return null;
                    },
                    ignored -> loadPatients()
            );
        }
    }

    // ================= ERROR ALERT =================

    private void showError(String message) {

        Alert alert =
                new Alert(Alert.AlertType.ERROR);

        alert.setTitle("Invalid Patient Information");
        alert.setHeaderText("Please check the information");
        alert.setContentText(message);

        alert.showAndWait();
    }

    // ================= BACK TO DASHBOARD =================

    @FXML
    private void handleBack() {
        SceneManager.show("dashboard-view.fxml");
    }
}
