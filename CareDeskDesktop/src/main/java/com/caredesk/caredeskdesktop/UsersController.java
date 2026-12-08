package com.caredesk.caredeskdesktop;

import com.caredesk.caredeskdesktop.api.ApiClient;
import com.caredesk.caredeskdesktop.api.ApiException;
import com.caredesk.caredeskdesktop.api.RoleResponse;
import com.caredesk.caredeskdesktop.api.UserResponse;
import com.caredesk.caredeskdesktop.api.UserManagementApi;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class UsersController {
    private static final List<String> ROLES = List.of("ADMIN", "DOCTOR", "RECEPTIONIST");
    private final Map<String, Integer> roleIds = new LinkedHashMap<>();

    @FXML private TableView<UserResponse> usersTable;
    @FXML private TableColumn<UserResponse, String> nameColumn, emailColumn, roleColumn, activeColumn;
    @FXML private Button backButton, refreshButton, addButton, editButton, deleteButton, saveButton;
    @FXML private GridPane form;
    @FXML private TextField fullNameField, emailField;
    @FXML private PasswordField passwordField;
    @FXML private ComboBox<String> roleField;
    @FXML private Label statusLabel;
    @FXML private Label passwordLabel;
    private UserResponse editing;

    @FXML
    private void initialize() {
        nameColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().fullName()));
        emailColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().email()));
        roleColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().role()));
        activeColumn.setCellValueFactory(row ->
                new ReadOnlyStringWrapper(row.getValue().active() ? "Active" : "Deleted"));
        var selection = usersTable.getSelectionModel().selectedItemProperty();
        editButton.disableProperty().bind(addButton.disabledProperty().or(addButton.visibleProperty().not())
                .or(selection.isNull()));
        deleteButton.disableProperty().bind(editButton.disabledProperty().or(
                javafx.beans.binding.Bindings.createBooleanBinding(() -> {
                    UserResponse user = selection.get();
                    return user == null || !user.active() || isCurrentUser(user);
                }, selection)));
        passwordField.managedProperty().bind(passwordField.visibleProperty());
        passwordLabel.managedProperty().bind(passwordLabel.visibleProperty());
        addButton.setVisible(Session.isAdmin());
        addButton.managedProperty().bind(addButton.visibleProperty());
        form.managedProperty().bind(form.visibleProperty());
        handleRefresh();
    }

    @FXML private void handleBack() {
        SceneManager.show(Session.isLoggedIn() ? "dashboard-view.fxml" : "login-view.fxml");
    }

    @FXML private void handleRefresh() {
        run("Loading users…", ApiClient::getUsers, users -> {
            usersTable.getItems().setAll(users);
            statusLabel.setText(users.isEmpty() ? "No staff accounts found." : users.size() + " staff accounts.");
        });
    }

    @FXML private void handleAdd() {
        openForm(null);
    }

    @FXML private void handleEdit() {
        UserResponse user = usersTable.getSelectionModel().getSelectedItem();
        if (user != null) {
            openForm(user);
        }
    }

    private void openForm(UserResponse user) {
        run("Loading roles…", ApiClient::getRoles, roles -> {
            roleIds.clear();
            for (String name : ROLES) {
                roles.stream().filter(role -> name.equals(role.name())).findFirst()
                        .or(() -> roles.stream().filter(role -> ("ROLE_" + name).equals(role.name())).findFirst())
                        .map(RoleResponse::id).ifPresent(id -> roleIds.put(name, id));
            }
            roleField.getItems().setAll(roleIds.keySet());
            editing = user;
            fullNameField.setText(user == null ? "" : user.fullName());
            emailField.setText(user == null ? "" : user.email());
            passwordField.clear();
            passwordField.setVisible(user == null);
            passwordLabel.setVisible(user == null);
            roleField.setDisable(isCurrentUser(user));
            roleField.setValue(user == null ? null : user.role().replaceFirst("^ROLE_", ""));
            saveButton.setText(user == null ? "Create user" : "Save changes");
            form.setVisible(!roleIds.isEmpty());
            statusLabel.setText(roleIds.isEmpty() ? "No supported staff roles are configured."
                    : roleIds.size() < ROLES.size() ? "Some staff roles are missing on the server." : "");
        });
    }

    @FXML private void handleCancel() {
        editing = null;
        fullNameField.clear();
        emailField.clear();
        passwordField.clear();
        roleField.getSelectionModel().clearSelection();
        form.setVisible(false);
        statusLabel.setText("");
    }

    @FXML private void handleCreate() {
        UserResponse target = editing;
        String fullName = fullNameField.getText().trim();
        String email = emailField.getText().trim();
        String password = passwordField.getText();
        Integer roleId = roleIds.get(roleField.getValue());
        if (fullName.isBlank() || email.isBlank() || roleId == null) {
            statusLabel.setText("Enter a full name and email, and select a role.");
            return;
        }
        if (fullName.length() > 255) {
            statusLabel.setText("Full name must be at most 255 characters.");
            return;
        }
        if (!FormFeedback.validEmail(email)) {
            statusLabel.setText("Enter a valid email address.");
            return;
        }
        if (target == null && (password.isBlank() || password.length() < 12
                || !FormFeedback.fitsPasswordLimit(password))) {
            statusLabel.setText("Enter a password of at least 12 characters and at most 72 UTF-8 bytes.");
            return;
        }
        passwordField.clear();
        run("Saving user...", () -> {
            if (target == null) {
                UserManagementApi.create(fullName, email, password, roleId);
            } else {
                UserManagementApi.update(target.userId(), fullName, email, roleId);
            }
            return null;
        }, ignored -> refreshAfterChange());
    }

    @FXML private void handleDelete() {
        UserResponse user = usersTable.getSelectionModel().getSelectedItem();
        if (user == null || !user.active() || isCurrentUser(user)) {
            return;
        }
        ButtonType delete = new ButtonType("Delete User", ButtonBar.ButtonData.OK_DONE);
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete " + user.email() + "? They will lose access. Linked records will be kept.",
                ButtonType.CANCEL, delete);
        confirm.setHeaderText("Delete staff account");
        confirm.initOwner(usersTable.getScene().getWindow());
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) == delete) {
            run("Deleting account...", () -> {
                UserManagementApi.deactivate(user.userId());
                return null;
            }, ignored -> refreshAfterChange());
        }
    }

    private boolean isCurrentUser(UserResponse user) {
        return user != null && Session.isLoggedIn()
                && java.util.Objects.equals(user.userId(), Session.getCurrentUser().id());
    }

    private void refreshAfterChange() {
        handleCancel();
        handleRefresh();
    }

    private <T> void run(String message, Supplier<T> request, Consumer<T> success) {
        if (!Session.isAdmin()) {
            statusLabel.setText("Administrator access is required.");
            return;
        }
        statusLabel.setText(message);
        setBusy(true);
        Task<T> task = new Task<>() {
            @Override protected T call() {
                return request.get();
            }
        };
        task.setOnSucceeded(event -> {
            setBusy(false);
            success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            setBusy(false);
            if (task.getException() instanceof ApiException api) {
                switch (api.getStatusCode()) {
                    case 401 -> {
                        Session.logout();
                        handleCancel();
                        usersTable.getItems().clear();
                        disableManagement();
                        backButton.setText("Return to login");
                        statusLabel.setText("Your session expired. Sign in again to continue.");
                    }
                    case 403 -> {
                        handleCancel();
                        usersTable.getItems().clear();
                        disableManagement();
                        statusLabel.setText("Administrator access is required.");
                    }
                    case 404 -> statusLabel.setText("The requested resource is unavailable. If creating a user, reopen Add User to reload roles.");
                    default -> statusLabel.setText(api.getMessage());
                }
            } else {
                statusLabel.setText("The request could not be completed. Refresh the list before retrying.");
            }
        });
        Thread worker = new Thread(task, "caredesk-user-management");
        worker.setDaemon(true);
        worker.start();
    }

    private void disableManagement() {
        addButton.setVisible(false);
        refreshButton.setDisable(true);
    }

    private void setBusy(boolean busy) {
        backButton.setDisable(busy);
        refreshButton.setDisable(busy);
        addButton.setDisable(busy);
        form.setDisable(busy);
    }
}
