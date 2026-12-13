package org.example.minibuild.fx;

import java.nio.file.Files;
import java.nio.file.Path;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.example.minibuild.bootstrap.BuildServices;

public final class MiniBuildApp extends Application {
    @Override
    public void start(Stage stage) {
        var workspace = new Workspace(BuildServices.create());
        var scene = new Scene(workspace, 1080, 740);
        scene.getStylesheets().add(Theme.STYLESHEET);
        stage.setTitle("MiniBuild");
        stage.setMinWidth(850);
        stage.setMinHeight(580);
        stage.setScene(scene);
        stage.show();
        if (Files.isRegularFile(Path.of(Workspace.SAMPLE))) {
            workspace.openSample();
        }
    }
}
