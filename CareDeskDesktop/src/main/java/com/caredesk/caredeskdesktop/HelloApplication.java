
package com.caredesk.caredeskdesktop;

import atlantafx.base.theme.PrimerLight;
import com.caredesk.caredeskdesktop.api.DoctorGrpcClient;
import javafx.application.Application;
import javafx.stage.Stage;

public class HelloApplication extends Application {

    @Override
    public void start(Stage stage) {

        Application.setUserAgentStylesheet(
                new PrimerLight().getUserAgentStylesheet()
        );

        stage.setTitle("CareDesk");
        stage.setResizable(true);

        SceneManager.setStage(stage);
        SceneManager.show("login-view.fxml");
    }

    public static void main(String[] args) {
        launch();
    }

    @Override
    public void stop() {
        SceneManager.deactivateActiveViews();
        DoctorGrpcClient.shutdown();
    }
}
