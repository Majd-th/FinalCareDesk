
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiClient;
import com.caredesk.caredeskdesktop.api.DoctorGrpcClient;
import com.caredesk.caredeskdesktop.api.MedicalNotesRequest;
import com.caredesk.caredeskdesktop.api.MedicalNotesResponse;
import com.caredesk.caredeskdesktop.api.AppointmentResponse;
import com.caredesk.caredeskdesktop.api.StaffWorkflowApi;
import javafx.util.StringConverter;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class MedicalNotesController {

    // ================= FXML COMPONENTS =================

    @FXML private TableView<MedicalNotesResponse> notesTable;

    @FXML private TableColumn<MedicalNotesResponse, Long> idColumn;
    @FXML private TableColumn<MedicalNotesResponse, Long> appointmentColumn;
    @FXML private TableColumn<MedicalNotesResponse, String> diagnosisColumn;
    @FXML private TableColumn<MedicalNotesResponse, String> prescriptionColumn;
    @FXML private TableColumn<MedicalNotesResponse, String> statusColumn;

    @FXML private Button addButton;
    @FXML private Button editButton;
    @FXML private Button detailsButton;
    @FXML private Button deleteButton;
    @FXML private Button refreshButton;
    @FXML private Button filterButton;

    @FXML private TextField appointmentFilterField;
    @FXML private Label statusLabel;

    private boolean busy = false;

    // ================= INITIALIZE =================

    @FXML
    private void initialize() {

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(
                        data.getValue().noteId()
                )
        );

        appointmentColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(
                        data.getValue().appointmentId()
                )
        );

        diagnosisColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().diagnosis()
                )
        );

        prescriptionColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().prescription()
                )
        );

        statusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        data.getValue().newStatus()
                )
        );

        notesTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) ->
                        updateButtons()
                );

        updateButtons();
        loadNotes();
    }

    // ================= PERMISSIONS =================

    private boolean canManage() {

        if (!Session.isLoggedIn()) {
            return false;
        }

        String role = Session.getCurrentUser().role();

        return role != null &&
                (role.equalsIgnoreCase("ADMIN")
                        || role.equalsIgnoreCase("ROLE_ADMIN")
                        || role.equalsIgnoreCase("DOCTOR")
                        || role.equalsIgnoreCase("ROLE_DOCTOR"));
    }

    private void updateButtons() {

        boolean selected =
                notesTable.getSelectionModel().getSelectedItem() != null;

        boolean allowed = canManage();

        addButton.setDisable(busy || !allowed);
        editButton.setDisable(busy || !allowed || !selected);
        deleteButton.setDisable(busy || !allowed || !selected);
        detailsButton.setDisable(busy || !selected);

        refreshButton.setDisable(busy);
        filterButton.setDisable(busy);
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

            statusLabel.setText(FormFeedback.requestError(task.getException()));
        });

        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }

    // ================= LOAD NOTES =================

    private void loadNotes() {

        statusLabel.setText("Loading medical notes...");

        runTask(
                DoctorGrpcClient::listMedicalNotes,
                notes -> {

                    notesTable.getItems().setAll(notes);

                    statusLabel.setText(
                            notes.isEmpty() ? "No medical notes found." : notes.size() + " medical note(s) loaded."
                    );
                }
        );
    }

    // ================= REFRESH =================

    @FXML
    private void handleRefresh() {

        appointmentFilterField.clear();
        loadNotes();
    }

    // ================= FILTER =================

    @FXML
    private void handleFilter() {

        String input = appointmentFilterField.getText().trim();

        if (input.isEmpty()) {
            loadNotes();
            return;
        }

        Long appointmentId;

        try {
            appointmentId = Long.parseLong(input);

            if (appointmentId <= 0) {
                throw new NumberFormatException();
            }

        } catch (NumberFormatException e) {

            showError("Enter a valid positive appointment ID.");
            return;
        }

        statusLabel.setText("Filtering medical notes...");

        runTask(
                DoctorGrpcClient::listMedicalNotes,
                notes -> {

                    List<MedicalNotesResponse> filtered =
                            notes.stream()
                                    .filter(note ->
                                            appointmentId.equals(
                                                    note.appointmentId()
                                            )
                                    )
                                    .toList();

                    notesTable.getItems().setAll(filtered);

                    statusLabel.setText(
                            filtered.size() + " matching medical note(s)."
                    );
                }
        );
    }

    // ================= ADD =================

    @FXML
    private void handleAdd() {
        if (!canManage()) {
            showError("You do not have permission to add medical notes.");
            return;
        }

        statusLabel.setText("Loading appointments...");

        runTask(
                StaffWorkflowApi::getAppointmentsForCurrentRole,
                this::showAddNoteDialog
        );
    }

    private void showAddNoteDialog(List<AppointmentResponse> appointments) {

        if (appointments.isEmpty()) {
            showError("There are no appointments available.");
            return;
        }

        Dialog<NewMedicalNote> dialog = new Dialog<>();

        dialog.setTitle("Add Medical Note");
        dialog.setHeaderText("Select an appointment and enter medical details");

        ButtonType saveButton =
                new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane().getButtonTypes().addAll(
                saveButton,
                ButtonType.CANCEL
        );

        ComboBox<AppointmentResponse> appointmentBox = new ComboBox<>();
        appointmentBox.getItems().setAll(appointments);
        appointmentBox.setPromptText("Select appointment");
        appointmentBox.setMaxWidth(Double.MAX_VALUE);

        appointmentBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(AppointmentResponse appointment) {
                if (appointment == null) {
                    return "";
                }

                return "Appointment #" + appointment.id()
                        + " | Patient: " + appointment.patientName()
                        + " | Doctor: " + appointment.doctorName()
                        + " | " + appointment.appointmentTime();
            }

            @Override
            public AppointmentResponse fromString(String value) {
                return null;
            }
        });

        TextArea diagnosisArea = new TextArea();
        diagnosisArea.setPromptText("Diagnosis");
        diagnosisArea.setPrefRowCount(3);
        diagnosisArea.setWrapText(true);

        TextArea prescriptionArea = new TextArea();
        prescriptionArea.setPromptText("Prescription");
        prescriptionArea.setPrefRowCount(3);
        prescriptionArea.setWrapText(true);

        GridPane grid = createGrid();

        grid.add(new Label("Appointment:"), 0, 0);
        grid.add(appointmentBox, 1, 0);

        grid.add(new Label("Diagnosis:"), 0, 1);
        grid.add(diagnosisArea, 1, 1);

        grid.add(new Label("Prescription:"), 0, 2);
        grid.add(prescriptionArea, 1, 2);

        dialog.getDialogPane().setContent(grid);

        Button saveDialogButton =
                (Button) dialog.getDialogPane().lookupButton(saveButton);

        saveDialogButton.addEventFilter(
                javafx.event.ActionEvent.ACTION,
                event -> {
                    if (appointmentBox.getValue() == null) {
                        showError("Select an appointment.");
                        event.consume();
                        return;
                    }

                    if (diagnosisArea.getText().isBlank()) {
                        showError("Diagnosis cannot be blank.");
                        event.consume();
                    }
                }
        );

        dialog.setResultConverter(button -> {
            if (button != saveButton) {
                return null;
            }

            return new NewMedicalNote(
                    appointmentBox.getValue().id(),
                    diagnosisArea.getText().trim(),
                    prescriptionArea.getText().trim()
            );
        });

        dialog.showAndWait().ifPresent(result -> {

            MedicalNotesRequest request =
                    new MedicalNotesRequest(
                            result.diagnosis(),
                            result.prescription()
                    );

            statusLabel.setText("Creating medical note...");

            runTask(
                    () -> DoctorGrpcClient.createMedicalNote(
                            result.appointmentId(),
                            request
                    ),
                    created -> loadNotes()
            );
        });
    }



    // ================= EDIT =================

    @FXML
    private void handleEdit() {

        if (!canManage()) {
            showError("You do not have permission to edit medical notes.");
            return;
        }

        MedicalNotesResponse selected =
                notesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            showError("Select a medical note first.");
            return;
        }

        Dialog<MedicalNotesRequest> dialog = new Dialog<>();

        dialog.setTitle("Edit Medical Note");
        dialog.setHeaderText(
                "Editing Note ID: " + selected.noteId()
        );

        ButtonType saveButton =
                new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane().getButtonTypes().addAll(
                saveButton,
                ButtonType.CANCEL
        );

        TextArea diagnosisArea = new TextArea(
                selected.diagnosis() == null
                        ? ""
                        : selected.diagnosis()
        );

        diagnosisArea.setPrefRowCount(3);
        diagnosisArea.setWrapText(true);

        TextArea prescriptionArea = new TextArea(
                selected.prescription() == null
                        ? ""
                        : selected.prescription()
        );

        prescriptionArea.setPrefRowCount(3);
        prescriptionArea.setWrapText(true);

        GridPane grid = createGrid();

        grid.add(new Label("Diagnosis:"), 0, 0);
        grid.add(diagnosisArea, 1, 0);

        grid.add(new Label("Prescription:"), 0, 1);
        grid.add(prescriptionArea, 1, 1);

        dialog.getDialogPane().setContent(grid);

        FormFeedback.validateBeforeClosing((Button) dialog.getDialogPane().lookupButton(saveButton),
                () -> diagnosisArea.getText().isBlank() ? "Diagnosis cannot be blank." : null,
                this::showError);

        dialog.setResultConverter(button -> {

            if (button != saveButton) {
                return null;
            }

            return new MedicalNotesRequest(
                    diagnosisArea.getText().trim(),
                    prescriptionArea.getText().trim()
            );
        });

        dialog.showAndWait().ifPresent(request -> {

            statusLabel.setText("Updating medical note...");

            runTask(
                    () -> ApiClient.updateMedicalNotes(
                            selected.noteId(),
                            request
                    ),
                    updated -> loadNotes()
            );
        });
    }

    // ================= VIEW DETAILS =================

    @FXML
    private void handleDetails() {

        MedicalNotesResponse selected =
                notesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            showError("Select a medical note first.");
            return;
        }

        statusLabel.setText("Loading note details...");

        runTask(
                () -> ApiClient.getMedicalNotes(
                        selected.noteId()
                ),
                note -> {

                    Alert alert =
                            new Alert(Alert.AlertType.INFORMATION);

                    alert.setTitle("Medical Note Details");
                    alert.setHeaderText(
                            "Medical Note #" + note.noteId()
                    );

                    alert.setContentText(
                            "Appointment ID: " + note.appointmentId()
                                    + "\n\nDiagnosis:\n"
                                    + safeText(note.diagnosis())
                                    + "\n\nPrescription:\n"
                                    + safeText(note.prescription())
                                    + "\n\nNew Status: "
                                    + safeText(note.newStatus())
                    );

                    alert.showAndWait();

                    statusLabel.setText("Medical note details loaded.");
                }
        );
    }

    // ================= DELETE =================

    @FXML
    private void handleDelete() {

        if (!canManage()) {
            showError("You do not have permission to delete medical notes.");
            return;
        }

        MedicalNotesResponse selected =
                notesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            showError("Select a medical note first.");
            return;
        }

        Alert confirmation =
                new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.setTitle("Delete Medical Note");
        confirmation.setHeaderText(
                "Delete Medical Note #" + selected.noteId() + "?"
        );

        confirmation.setContentText(
                "This action cannot be undone."
        );

        if (confirmation.showAndWait()
                .filter(button -> button == ButtonType.OK)
                .isEmpty()) {
            return;
        }

        statusLabel.setText("Deleting medical note...");

        runTask(
                () -> {
                    ApiClient.deleteMedicalNotes(
                            selected.noteId()
                    );
                    return null;
                },
                ignored -> loadNotes()
        );
    }

    // ================= BACK =================

    @FXML
    private void handleBack() {
        SceneManager.show("dashboard-view.fxml");
    }

    // ================= HELPERS =================

    private GridPane createGrid() {

        GridPane grid = new GridPane();

        grid.setHgap(10);
        grid.setVgap(12);
        grid.setPadding(new Insets(20));

        return grid;
    }

    private void showError(String message) {

        Alert alert =
                new Alert(Alert.AlertType.ERROR);

        alert.setTitle("Medical Notes Error");
        alert.setHeaderText(null);
        alert.setContentText(message);

        alert.showAndWait();
    }

    private String safeText(String value) {

        return value == null || value.isBlank()
                ? "N/A"
                : value;
    }
    private record NewMedicalNote(
            Long appointmentId,
            String diagnosis,
            String prescription
    ) {}
}
