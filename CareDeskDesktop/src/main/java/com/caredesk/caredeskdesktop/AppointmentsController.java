
package com.caredesk.caredeskdesktop;
import javafx.util.StringConverter;
import com.caredesk.caredeskdesktop.api.*;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.geometry.Insets;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Coordinates appointment list, booking, and versioned status changes on the JavaFX screen. */
public class AppointmentsController {

    @FXML private TableView<AppointmentResponse> appointmentsTable;

    @FXML private TableColumn<AppointmentResponse, Long> idColumn;
    @FXML private TableColumn<AppointmentResponse, String> patientColumn;
    @FXML private TableColumn<AppointmentResponse, String> doctorColumn;
    @FXML private TableColumn<AppointmentResponse, String> timeColumn;
    @FXML private TableColumn<AppointmentResponse, Integer> durationColumn;
    @FXML private TableColumn<AppointmentResponse, String> statusColumn;

    @FXML private Label statusLabel;
    @FXML private Button refreshButton;
    @FXML private Button bookButton;
    @FXML private Button detailsButton;
    @FXML private Button statusButton;
    @FXML private Button deleteButton;
    @FXML private Button filterButton;

    @FXML private TextField doctorFilterField;
    @FXML private TextField statusFilterField;

    private boolean busy;

    private static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm XXX");
    private record BookingOptions(
            List<PatientResponse> patients,
            List<DoctorDirectoryEntry> doctors
    ) {}
    @FXML
    private void initialize() {

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().id()));

        patientColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().patientName()));

        doctorColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().doctorName()));

        timeColumn.setCellValueFactory(data -> {
            OffsetDateTime time = data.getValue().appointmentTime();
            return new SimpleStringProperty(
                    time == null ? "" : time.format(DISPLAY_FORMAT)
            );
        });

        durationColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().durationMinutes()));

        statusColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().status()));

        appointmentsTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldValue, newValue) ->
                        updateButtons());

        updateButtons();
        loadAppointments();
    }

    private boolean canManage() {
        String role = Session.getCurrentUser().role();
        return "ADMIN".equals(role) || "ROLE_ADMIN".equals(role)
                || "RECEPTIONIST".equals(role) || "ROLE_RECEPTIONIST".equals(role);
    }

    private boolean canUpdateStatus() {
        String role = Session.getCurrentUser().role();
        return "ADMIN".equals(role) || "ROLE_ADMIN".equals(role)
                || "RECEPTIONIST".equals(role) || "ROLE_RECEPTIONIST".equals(role)
                || "DOCTOR".equals(role) || "ROLE_DOCTOR".equals(role);
    }

    private void updateButtons() {
        boolean selected =
                appointmentsTable.getSelectionModel().getSelectedItem() != null;

        refreshButton.setDisable(busy);
        bookButton.setDisable(busy || !canManage());
        detailsButton.setDisable(busy || !selected);
        statusButton.setDisable(busy || !canUpdateStatus() || !selected);
        deleteButton.setDisable(busy || !canManage() || !selected);
        filterButton.setDisable(busy);
    }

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

    private void loadAppointments() {
        statusLabel.setText("Loading appointments...");

        runTask(StaffWorkflowApi::getAppointmentsForCurrentRole, appointments -> {
            appointmentsTable.getItems().setAll(appointments);
            statusLabel.setText(
                    appointments.isEmpty() ? "No appointments found." : appointments.size() + " appointment(s) loaded."
            );
        });
    }

    @FXML
    private void handleRefresh() {
        loadAppointments();
    }

    @FXML
    private void handleFilter() {

        String doctorName =
                doctorFilterField.getText().trim();

        String status =
                statusFilterField.getText().trim();

        statusLabel.setText("Filtering appointments...");

        runTask(
                StaffWorkflowApi::getAppointmentsForCurrentRole,
                appointments -> {

                    List<AppointmentResponse> filtered =
                            appointments.stream()
                                    .filter(appointment ->
                                            doctorName.isBlank()
                                                    || (
                                                    appointment.doctorName() != null
                                                            && appointment.doctorName()
                                                            .toLowerCase()
                                                            .contains(doctorName.toLowerCase())
                                            )
                                    )

                                    .filter(appointment ->
                                            status.isBlank()
                                                    || (
                                                    appointment.status() != null
                                                            && appointment.status()
                                                            .toLowerCase()
                                                            .startsWith(status.toLowerCase())
                                            )



                                    )
                                    .toList();

                    appointmentsTable.getItems().setAll(filtered);

                    statusLabel.setText(
                            filtered.size() + " matching appointment(s)."
                    );
                }
        );
    }

    @FXML
    private void handleBook() {
        statusLabel.setText("Loading patients and doctors...");

        runTask(
                () -> new BookingOptions(
                        DoctorGrpcClient.listPatients(),
                        StaffWorkflowApi.getDoctors()
                ),
                this::showBookingDialog
        );
    }

    private void showBookingDialog(BookingOptions options) {

        if (options.patients().isEmpty() || options.doctors().isEmpty()) {
            statusLabel.setText("Booking requires an available patient and doctor.");
            showError("Cannot book an appointment: no patients or doctors are available.");
            return;
        }

        Dialog<BookingRequest> dialog = new Dialog<>();
        dialog.setTitle("Book Appointment");
        dialog.setHeaderText("Create a new appointment");

        ButtonType saveType =
                new ButtonType("Book", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane().getButtonTypes().addAll(
                saveType, ButtonType.CANCEL
        );

        ComboBox<PatientResponse> patientBox = new ComboBox<>();
        patientBox.getItems().setAll(options.patients());
        patientBox.setPromptText("Select patient");
        patientBox.setMaxWidth(Double.MAX_VALUE);

        patientBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(PatientResponse patient) {
                return patient == null ? "" :
                        patient.fullName() + " (ID: " + patient.patientId() + ")";
            }

            @Override
            public PatientResponse fromString(String value) {
                return null;
            }
        });

        ComboBox<DoctorDirectoryEntry> doctorBox = new ComboBox<>();
        doctorBox.getItems().setAll(options.doctors());
        doctorBox.setPromptText("Select doctor");
        doctorBox.setMaxWidth(Double.MAX_VALUE);

        doctorBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(DoctorDirectoryEntry doctor) {
                return doctor == null ? "" :
                        doctor.fullName() + " (ID: " + doctor.userId() + ")";
            }

            @Override
            public DoctorDirectoryEntry fromString(String value) {
                return null;
            }
        });

        DatePicker datePicker =
                new DatePicker(LocalDate.now().plusDays(1));

        TextField timeField = new TextField("10:00");
        TextField durationField = new TextField("30");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(15));

        grid.addRow(0, new Label("Patient:"), patientBox);
        grid.addRow(1, new Label("Doctor:"), doctorBox);
        grid.addRow(2, new Label("Date:"), datePicker);
        grid.addRow(3, new Label("Time (HH:mm):"), timeField);
        grid.addRow(4, new Label("Duration (minutes):"), durationField);

        dialog.getDialogPane().setContent(grid);

        Button saveButton =
                (Button) dialog.getDialogPane().lookupButton(saveType);

        saveButton.addEventFilter(
                javafx.event.ActionEvent.ACTION, event -> {
                    try {
                        if (patientBox.getValue() == null ||
                                doctorBox.getValue() == null) {
                            throw new IllegalArgumentException();
                        }

                        if (FormFeedback.commitDate(datePicker) == null) {
                            throw new IllegalArgumentException();
                        }

                        LocalTime.parse(timeField.getText().trim());

                        int duration =
                                Integer.parseInt(durationField.getText().trim());

                        if (duration < 1) {
                            throw new IllegalArgumentException();
                        }

                    } catch (RuntimeException e) {
                        showError(
                                "Select a patient and doctor, and enter a valid "
                                        + "date, time (HH:mm), and positive duration."
                        );
                        event.consume();
                    }
                }
        );

        dialog.setResultConverter(button -> {
            if (button != saveType) {
                return null;
            }

            LocalDate date = datePicker.getValue();
            LocalTime time = LocalTime.parse(timeField.getText().trim());

            OffsetDateTime appointmentTime =
                    date.atTime(time)
                            .atZone(ZoneId.systemDefault())
                            .toOffsetDateTime();

            return new BookingRequest(
                    patientBox.getValue().patientId(),
                    doctorBox.getValue().userId(),
                    appointmentTime,
                    Integer.parseInt(durationField.getText().trim())
            );
        });

        dialog.showAndWait().ifPresent(request -> {
            statusLabel.setText("Booking appointment...");
            runTask(() -> DoctorGrpcClient.bookAppointment(request), created -> loadAppointments());
        });
    }

    @FXML
    private void handleDetails() {
        AppointmentResponse selected =
                appointmentsTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        runTask(
                () -> DoctorGrpcClient.getAppointment(selected.id()),
                appointment -> {
                    Alert alert = new Alert(Alert.AlertType.INFORMATION);
                    alert.setTitle("Appointment Details");
                    alert.setHeaderText("Appointment #" + appointment.id());
                    alert.setContentText(
                            "Patient: " + appointment.patientName()
                                    + " (ID " + appointment.patientId() + ")\n"
                                    + "Doctor: " + appointment.doctorName()
                                    + " (ID " + appointment.doctorId() + ")\n"
                                    + "Time: " + appointment.appointmentTime()
                                    + "\nDuration: " + appointment.durationMinutes()
                                    + " minutes\nStatus: " + appointment.status()
                    );
                    alert.showAndWait();
                }
        );
    }

    @FXML
    private void handleUpdateStatus() {
        AppointmentResponse selected =
                appointmentsTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Update Appointment Status");
        dialog.setHeaderText("Appointment #" + selected.id());
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        ComboBox<String> statusBox = new ComboBox<>();
        statusBox.getItems().setAll("SCHEDULED", "COMPLETED", "CANCELLED");
        statusBox.setEditable(false);
        statusBox.setPromptText("Select status");
        if (statusBox.getItems().contains(selected.status())) {
            statusBox.getSelectionModel().select(selected.status());
        }

        Label newStatusLabel = new Label("New status:");
        newStatusLabel.setLabelFor(statusBox);
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setPadding(new Insets(15));
        grid.addRow(0, newStatusLabel, statusBox);
        dialog.getDialogPane().setContent(grid);

        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty()
                .bind(statusBox.valueProperty().isNull());
        dialog.setResultConverter(button -> {
            String status = statusBox.getValue();
            return button == ButtonType.OK && statusBox.getItems().contains(status) ? status : null;
        });

        dialog.showAndWait().ifPresent(status -> {
            statusLabel.setText("Updating appointment status...");
            runTask(() -> DoctorGrpcClient.updateAppointmentStatus(selected.id(), status, selected.version()),
                    updated -> loadAppointments());
        });
    }

    @FXML
    private void handleDelete() {
        AppointmentResponse selected =
                appointmentsTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        Alert confirmation =
                new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.setTitle("Delete Appointment");
        confirmation.setHeaderText(
                "Delete appointment #" + selected.id() + "?"
        );
        confirmation.setContentText(
                "This operation may cancel or remove the booking."
        );

        Optional<ButtonType> answer = confirmation.showAndWait();

        if (answer.isPresent() && answer.get() == ButtonType.OK) {
            runTask(
                    () -> {
                        ApiClient.deleteAppointment(selected.id());
                        return null;
                    },
                    ignored -> loadAppointments()
            );
        }
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Invalid Input");
        alert.setHeaderText("Please check your information");
        alert.setContentText(message);
        alert.showAndWait();
    }

    @FXML
    private void handleBack() {
        SceneManager.show("dashboard-view.fxml");
    }
}
