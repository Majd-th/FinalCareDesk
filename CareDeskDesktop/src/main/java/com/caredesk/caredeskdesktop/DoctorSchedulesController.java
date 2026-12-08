
package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.*;
import io.grpc.Context;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.util.StringConverter;
import java.util.Map;
import java.util.stream.Collectors;
/** Coordinates role-specific schedule loading and cancellation of in-flight doctor RPCs. */
public class DoctorSchedulesController {

    @FXML private TableView<DoctorScheduleResponse> schedulesTable;

    @FXML private TableColumn<DoctorScheduleResponse, Long> idColumn;
    @FXML private TableColumn<DoctorScheduleResponse, String> doctorColumn;
    @FXML private TableColumn<DoctorScheduleResponse, String> dayColumn;
    @FXML private TableColumn<DoctorScheduleResponse, LocalTime> startColumn;
    @FXML private TableColumn<DoctorScheduleResponse, LocalTime> endColumn;

    @FXML private TextField doctorFilterField;
    @FXML private TextField dayFilterField;

    @FXML private Label statusLabel;

    @FXML private Button refreshButton;
    @FXML private Button addButton;
    @FXML private Button editButton;
    @FXML private Button detailsButton;
    @FXML private Button deleteButton;
    @FXML private Button filterButton;
    private Map<Long, String> doctorNames = Map.of();
    private boolean busy = false;
    private boolean active = true;
    private Context.CancellableContext doctorRpc;
    private Task<?> doctorTask;
    private record ScheduleData(
            List<DoctorScheduleResponse> schedules,
            List<DoctorDirectoryEntry> doctors
    ) {}
    // ================= INITIALIZE =================

    @FXML
    private void initialize() {

        idColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().id()));
        doctorColumn.setCellValueFactory(data ->
                new SimpleStringProperty(
                        doctorNames.getOrDefault(
                                data.getValue().doctorId(),
                                "Unknown doctor (ID: " + data.getValue().doctorId() + ")"
                        )
                )
        );

        dayColumn.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().dayOfWeek()));

        startColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().startTime()));

        endColumn.setCellValueFactory(data ->
                new SimpleObjectProperty<>(data.getValue().endTime()));

        schedulesTable.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldValue, newValue) ->
                        updateButtons());

        updateButtons();
        loadSchedules();
    }

    // ================= PERMISSIONS =================

    private boolean canManage() {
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
                schedulesTable.getSelectionModel().getSelectedItem() != null;

        refreshButton.setDisable(busy);
        filterButton.setDisable(busy);

        addButton.setDisable(busy || !canManage());
        editButton.setDisable(busy || !canManage() || !selected);
        deleteButton.setDisable(busy || !canManage() || !selected);

        detailsButton.setDisable(busy || !selected);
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

    private void loadSchedules() {
        statusLabel.setText("Loading doctor schedules...");

        LoginResponse doctor = signedInDoctor();
        if (doctor != null) {
            runDoctorScheduleTask(doctor, schedules -> {
                schedulesTable.getItems().setAll(schedules);
                statusLabel.setText(schedules.isEmpty() ? "No schedules found." : schedules.size() + " schedule(s) loaded.");
            });
            return;
        }

        runTask(
                () -> new ScheduleData(
                        ApiClient.getDoctorSchedules(),
                        StaffWorkflowApi.getDoctors()
                ),
                data -> {
                    doctorNames = data.doctors().stream()
                            .collect(Collectors.toMap(
                                    DoctorDirectoryEntry::userId,
                                    DoctorDirectoryEntry::fullName
                            ));

                    schedulesTable.getItems().setAll(data.schedules());

                    statusLabel.setText(
                            data.schedules().size() + " schedule(s) loaded."
                    );
                }
        );
    }
    // ================= REFRESH =================

    @FXML
    private void handleRefresh() {
        loadSchedules();
    }

    // ================= FILTER =================

    @FXML
    private void handleFilter() {

        String doctorText = doctorFilterField.getText().trim();
        String dayText = dayFilterField.getText().trim();

        statusLabel.setText("Filtering schedules...");

        Consumer<List<DoctorScheduleResponse>> showFiltered = schedules -> {

                    List<DoctorScheduleResponse> filtered =
                            schedules.stream()
                                    .filter(schedule -> {
                                        if (doctorText.isBlank()) {
                                            return true;
                                        }

                                        String name = doctorNames.get(schedule.doctorId());

                                        return name != null &&
                                                name.toLowerCase().contains(doctorText.toLowerCase());
                                    })

                                    .filter(schedule ->
                                            dayText.isBlank()
                                                    || (
                                                    schedule.dayOfWeek() != null
                                                            && schedule.dayOfWeek()
                                                            .toLowerCase()
                                                            .startsWith(
                                                                    dayText.toLowerCase()
                                                            )
                                            )
                                    )
                                    .toList();

                    schedulesTable.getItems().setAll(filtered);

                    statusLabel.setText(
                            filtered.size() + " matching schedule(s)."
                    );
                };
        LoginResponse doctor = signedInDoctor();
        if (doctor != null) {
            runDoctorScheduleTask(doctor, showFiltered);
        } else {
            runTask(ApiClient::getDoctorSchedules, showFiltered);
        }
    }

    private LoginResponse signedInDoctor() {
        LoginResponse user = Session.getCurrentUser();
        return user != null && ("DOCTOR".equalsIgnoreCase(user.role())
                || "ROLE_DOCTOR".equalsIgnoreCase(user.role())) ? user : null;
    }

    private void runDoctorScheduleTask(LoginResponse doctor, Consumer<List<DoctorScheduleResponse>> onSuccess) {
        if (!active || busy) {
            return;
        }
        if (doctor.id() == null || doctor.id() <= 0 || doctor.token() == null || doctor.token().isBlank()) {
            statusLabel.setText("Sign in as a doctor to load your schedule.");
            return;
        }
        if (doctor.id() != null) {
            doctorNames = Map.of(doctor.id(), doctor.fullName() == null ? "" : doctor.fullName());
        }
        busy = true;
        updateButtons();
        Context.CancellableContext rpc = Context.current().withCancellation();
        doctorRpc = rpc;
        Task<List<DoctorScheduleResponse>> task = new Task<>() {
            @Override
            protected List<DoctorScheduleResponse> call() throws Exception {
                try (rpc) {
                    return rpc.call(() -> DoctorGrpcClient.getDoctorSchedule(doctor.id(), doctor.token()));
                }
            }
        };
        doctorTask = task;
        task.setOnSucceeded(event -> {
            if (finishDoctorRequest(doctor, rpc)) {
                onSuccess.accept(task.getValue());
            }
        });
        task.setOnFailed(event -> {
            if (finishDoctorRequest(doctor, rpc)) {
                Throwable error = task.getException();
                statusLabel.setText(error instanceof ApiException ? error.getMessage()
                        : "Could not load your schedule.");
            }
        });
        task.setOnCancelled(event -> {
            rpc.cancel(null);
            if (finishDoctorRequest(doctor, rpc)) {
                statusLabel.setText("Schedule request cancelled.");
            }
        });
        Thread worker = new Thread(task, "caredesk-doctor-schedule-grpc");
        worker.setDaemon(true);
        worker.start();
    }

    private boolean finishDoctorRequest(LoginResponse doctor, Context.CancellableContext rpc) {
        if (doctorRpc != rpc) {
            return false;
        }
        doctorRpc = null;
        doctorTask = null;
        busy = false;
        if (!active) {
            return false;
        }
        updateButtons();
        LoginResponse current = signedInDoctor();
        return Session.isLoggedIn() && current != null
                && Objects.equals(current.id(), doctor.id())
                && Objects.equals(current.token(), doctor.token());
    }

    void deactivate() {
        active = false;
        var rpc = doctorRpc;
        var task = doctorTask;
        doctorRpc = null;
        doctorTask = null;
        if (rpc != null) {
            busy = false;
            rpc.cancel(null);
        }
        if (task != null) {
            task.cancel(true);
        }
    }
    @FXML
    private void handleAdd() {
        if (!canManage()) {
            return;
        }

        statusLabel.setText("Loading doctors...");

        runTask(
                StaffWorkflowApi::getDoctors,
                doctors -> showScheduleForm(null, doctors)
        );
    }

    @FXML
    private void handleEdit() {
        if (!canManage()) {
            return;
        }

        DoctorScheduleResponse selected =
                schedulesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        statusLabel.setText("Loading doctors...");

        runTask(
                StaffWorkflowApi::getDoctors,
                doctors -> showScheduleForm(selected, doctors)
        );
    }

    private void showScheduleForm(
            DoctorScheduleResponse schedule,
            List<DoctorDirectoryEntry> doctors
    ) {
        boolean editing = schedule != null;

        if (doctors.isEmpty()) {
            showError("No doctors are available.");
            return;
        }

        Dialog<DoctorScheduleRequest> dialog = new Dialog<>();
        dialog.setTitle(editing ? "Edit Schedule" : "Add Schedule");
        dialog.setHeaderText(
                editing ? "Update doctor availability"
                        : "Create doctor availability"
        );

        ButtonType saveType =
                new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane().getButtonTypes().addAll(
                saveType, ButtonType.CANCEL
        );

        ComboBox<DoctorDirectoryEntry> doctorBox = new ComboBox<>();
        doctorBox.getItems().setAll(doctors);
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

        ComboBox<DayOfWeek> dayBox = new ComboBox<>();
        dayBox.getItems().addAll(DayOfWeek.values());
        dayBox.setMaxWidth(Double.MAX_VALUE);

        TextField startTimeField = new TextField();
        startTimeField.setPromptText("HH:mm");

        TextField endTimeField = new TextField();
        endTimeField.setPromptText("HH:mm");

        if (editing) {
            doctors.stream()
                    .filter(doctor ->
                            doctor.userId().equals(schedule.doctorId()))
                    .findFirst()
                    .ifPresent(doctorBox::setValue);

            dayBox.setValue(DayOfWeek.valueOf(schedule.dayOfWeek()));
            startTimeField.setText(schedule.startTime().toString());
            endTimeField.setText(schedule.endTime().toString());
        }

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(15));

        grid.addRow(0, new Label("Doctor:"), doctorBox);
        grid.addRow(1, new Label("Day:"), dayBox);
        grid.addRow(2, new Label("Start Time:"), startTimeField);
        grid.addRow(3, new Label("End Time:"), endTimeField);

        dialog.getDialogPane().setContent(grid);

        Button saveButton =
                (Button) dialog.getDialogPane().lookupButton(saveType);

        saveButton.addEventFilter(
                javafx.event.ActionEvent.ACTION,
                event -> {
                    try {
                        if (doctorBox.getValue() == null ||
                                dayBox.getValue() == null) {
                            throw new IllegalArgumentException();
                        }

                        LocalTime start =
                                LocalTime.parse(startTimeField.getText().trim());

                        LocalTime end =
                                LocalTime.parse(endTimeField.getText().trim());

                        if (!end.isAfter(start)) {
                            throw new IllegalArgumentException();
                        }

                    } catch (RuntimeException e) {
                        showError(
                                "Select a doctor and day, enter valid times "
                                        + "in HH:mm format, and ensure the end "
                                        + "time is after the start time."
                        );
                        event.consume();
                    }
                }
        );

        dialog.setResultConverter(button -> {
            if (button != saveType) {
                return null;
            }

            return new DoctorScheduleRequest(
                    doctorBox.getValue().userId(),
                    dayBox.getValue(),
                    LocalTime.parse(startTimeField.getText().trim()),
                    LocalTime.parse(endTimeField.getText().trim())
            );
        });

        dialog.showAndWait().ifPresent(request -> {
            if (editing) {
                runTask(
                        () -> ApiClient.updateDoctorSchedule(
                                schedule.id(), request
                        ),
                        updated -> loadSchedules()
                );
            } else {
                runTask(
                        () -> ApiClient.createDoctorSchedule(request),
                        created -> loadSchedules()
                );
            }
        });
    }

    // ================= VIEW DETAILS =================

    @FXML
    private void handleDetails() {

        DoctorScheduleResponse selected =
                schedulesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        runTask(
                () -> ApiClient.getDoctorSchedule(selected.id()),
                schedule -> {
                    Alert alert = new Alert(Alert.AlertType.INFORMATION);
                    alert.setTitle("Schedule Details");
                    alert.setHeaderText("Schedule #" + schedule.id());
                    alert.setContentText(
                            "Doctor: " + doctorNames.getOrDefault(
                                    schedule.doctorId(),
                                    "Unknown doctor (ID: " + schedule.doctorId() + ")"
                            )
                                    + "\nDay: " + schedule.dayOfWeek()
                                    + "\nStart: " + schedule.startTime()
                                    + "\nEnd: " + schedule.endTime()
                    );
                    alert.showAndWait();
                }
        );
    }

    // ================= DELETE =================

    @FXML
    private void handleDelete() {

        if (!canManage()) {
            return;
        }

        DoctorScheduleResponse selected =
                schedulesTable.getSelectionModel().getSelectedItem();

        if (selected == null) {
            return;
        }

        Alert confirmation =
                new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.setTitle("Delete Schedule");
        confirmation.setHeaderText(
                "Delete schedule #" + selected.id() + "?"
        );
        confirmation.setContentText(
                "This will remove the selected availability schedule."
        );

        Optional<ButtonType> answer = confirmation.showAndWait();

        if (answer.isPresent() && answer.get() == ButtonType.OK) {
            runTask(
                    () -> {
                        ApiClient.deleteDoctorSchedule(selected.id());
                        return null;
                    },
                    ignored -> loadSchedules()
            );
        }
    }

    // ================= ERROR ALERT =================

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Invalid Schedule");
        alert.setHeaderText("Please check the schedule information");
        alert.setContentText(message);
        alert.showAndWait();
    }

    // ================= BACK =================

    @FXML
    private void handleBack() {
        SceneManager.show("dashboard-view.fxml");
    }
}
