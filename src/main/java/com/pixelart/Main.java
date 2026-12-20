package com.pixelart;

import com.pixelart.model.SettingsPersistence;
import com.pixelart.ui.MainView;
import com.pixelart.ui.ThemeManager;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application {

    @Override
    public void start(Stage primaryStage) {
        ThemeManager themeManager = new ThemeManager();
        MainView mainView = new MainView(primaryStage, themeManager);

        double[] bounds = SettingsPersistence.getWindowBounds();
        ThemeManager.Theme initialTheme = mainView.getSavedTheme();
        Scene scene = new Scene(mainView, bounds[2], bounds[3]);
        themeManager.applyTheme(scene, initialTheme);
        mainView.syncThemeSelectors(initialTheme);

        primaryStage.setTitle("Pixel Art Studio — 画像編集 & ドット絵スタジオ");
        primaryStage.setScene(scene);
        primaryStage.setMinWidth(960);
        primaryStage.setMinHeight(620);

        if (!Double.isNaN(bounds[0]) && !Double.isNaN(bounds[1])) {
            primaryStage.setX(bounds[0]);
            primaryStage.setY(bounds[1]);
        }
        if (SettingsPersistence.isWindowMaximized()) {
            primaryStage.setMaximized(true);
        }

        primaryStage.setOnCloseRequest(e -> mainView.shutdown());
        primaryStage.setOnHidden(e -> mainView.shutdown());
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
