
package com.caredesk.caredeskdesktop;

import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

/** Loads JavaFX views and manages navigation within the primary stage. */
public class SceneManager {

    private static Stage stage;
    private static DoctorSchedulesController activeSchedules;
    private static CameraPreviewController activeCamera;

    public static void setStage(Stage primaryStage) {
        stage = primaryStage;
    }

    /** Loads the requested view and disposes of outstanding schedule work when leaving that screen. */
    public static void show(String fxmlFile) {
        if ("users-view.fxml".equals(fxmlFile) && !Session.isAdmin()) {
            fxmlFile = Session.isLoggedIn() ? "dashboard-view.fxml" : "login-view.fxml";
        }

        try {
            FXMLLoader loader = new FXMLLoader(
                    SceneManager.class.getResource(fxmlFile)
            );

            Scene scene = themedScene(loader);

            replaceScene(scene, loader.getController());
            stage.sizeToScene();
            stage.centerOnScreen();
            stage.show();

        } catch (IOException e) {
            throw new RuntimeException(
                    "Could not load FXML: " + fxmlFile, e
            );
        }
    }
    /** Switches the primary stage to the camera view for the requested face workflow. */
    public static void showCamera(CameraMode mode) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    SceneManager.class.getResource("camera-preview-view.fxml")
            );

            Scene scene = themedScene(loader);

            CameraPreviewController controller = loader.getController();
            replaceScene(scene, controller);
            activeCamera = controller;
            controller.activate(mode);
            stage.sizeToScene();
            stage.centerOnScreen();
            stage.show();

        } catch (IOException e) {
            throw new RuntimeException(
                    "Could not load camera screen.", e
            );
        }
    }

    private static void replaceScene(Scene scene, Object controller) {
        deactivateActiveViews();
        stage.setScene(scene);
        if (controller instanceof DoctorSchedulesController schedules) {
            activeSchedules = schedules;
        }
    }

    static void deactivateActiveViews() {
        cancelScheduleRequests();
        if (activeCamera != null) {
            activeCamera.deactivate();
            activeCamera = null;
        }
    }

    static void cancelScheduleRequests() {
        if (activeSchedules != null) {
            activeSchedules.deactivate();
            activeSchedules = null;
        }
    }
    private static Scene themedScene(FXMLLoader loader) throws IOException {
        Scene scene = new Scene(loader.load());
        scene.getStylesheets().add(SceneManager.class.getResource("caredesk.css").toExternalForm());
        return scene;
    }
}
