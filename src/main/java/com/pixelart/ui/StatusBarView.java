package com.pixelart.ui;

import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Separator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

public class StatusBarView extends HBox {

    private final ProgressIndicator busySpinner;
    private final Label statusLabel;
    private final Label sizeLabel;
    private final Label zoomLabel;
    private final Rectangle colorSwatch;
    private final Label cursorPosLabel;

    public StatusBarView() {
        setSpacing(10);
        setPadding(new Insets(5, 14, 5, 14));
        getStyleClass().add("status-bar");
        setAlignment(Pos.CENTER_LEFT);

        busySpinner = new ProgressIndicator();
        busySpinner.setPrefSize(14, 14);
        busySpinner.setMaxSize(14, 14);
        busySpinner.setVisible(false);
        busySpinner.setManaged(false);

        statusLabel = new Label("準備完了 — 画像をドロップまたは「開く」から読み込んでください");
        statusLabel.getStyleClass().add("status-message");

        sizeLabel = new Label("サイズ: -");
        sizeLabel.getStyleClass().add("status-meta");

        zoomLabel = new Label("100%");
        zoomLabel.getStyleClass().add("status-meta");

        colorSwatch = new Rectangle(12, 12);
        colorSwatch.setArcWidth(3);
        colorSwatch.setArcHeight(3);
        colorSwatch.setFill(Color.TRANSPARENT);
        colorSwatch.setStroke(Color.rgb(128, 128, 128, 0.5));
        colorSwatch.setVisible(false);
        colorSwatch.setManaged(false);

        cursorPosLabel = new Label("X: -, Y: -");
        cursorPosLabel.getStyleClass().add("status-meta");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(
            busySpinner,
            statusLabel,
            spacer,
            sizeLabel,
            createVerticalSeparator(),
            zoomLabel,
            createVerticalSeparator(),
            colorSwatch,
            cursorPosLabel
        );
    }

    private Separator createVerticalSeparator() {
        Separator sep = new Separator(Orientation.VERTICAL);
        sep.getStyleClass().add("status-separator");
        return sep;
    }

    public void setBusy(boolean busy) {
        busySpinner.setVisible(busy);
        busySpinner.setManaged(busy);
    }

    public void setStatus(String message) {
        statusLabel.setText(message);
    }

    public void setImageDimensions(int origW, int origH, int gridW, int gridH) {
        sizeLabel.setText(String.format("原寸 %d×%d → ドット %d×%d px", origW, origH, gridW, gridH));
    }

    public void setZoom(double scale) {
        zoomLabel.setText(String.format("ズーム %d%%", Math.round(scale * 100)));
    }

    public void setCursorInfo(int x, int y, Integer argb) {
        if (x < 0 || y < 0 || argb == null) {
            colorSwatch.setVisible(false);
            colorSwatch.setManaged(false);
            cursorPosLabel.setText("X: -, Y: -");
            return;
        }
        int a = (argb >> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;

        colorSwatch.setFill(Color.rgb(r, g, b, a / 255.0));
        colorSwatch.setVisible(true);
        colorSwatch.setManaged(true);

        String hex = String.format("#%02X%02X%02X", r, g, b);
        cursorPosLabel.setText(String.format("X: %d, Y: %d  %s", x, y, hex));
    }

    public void resetInfo() {
        sizeLabel.setText("サイズ: -");
        setCursorInfo(-1, -1, null);
    }
}
