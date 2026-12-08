package net.talaatharb.chess.ui;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class ChessAiApplication extends Application {
    private MainView view;

    @Override
    public void start(Stage stage) {
        view = new MainView();
        stage.setTitle("Chess AI Explorer");
        stage.setScene(new Scene(view, 1400, 900));
        stage.setMinWidth(1000);
        stage.setMinHeight(700);
        stage.setMaximized(true);
        stage.show();
    }

    @Override
    public void stop() {
        if (view != null) {
            view.close();
        }
    }
}
