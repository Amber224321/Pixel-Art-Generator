package com.pixelart.ui;

import com.pixelart.model.DocumentModel;
import com.pixelart.model.ImageLayer;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * 右インスペクター「情報」タブ：リアルタイムRGBヒストグラム & 編集履歴（ヒストリー）。
 */
public class InfoPanelView extends VBox {

    private final Canvas histCanvas;
    private final Label infoMetaLabel;
    private final ListView<String> historyListView;
    private BufferedImage lastHistImage;
    private IntConsumer onJumpHistory;
    private boolean syncingHistory = false;

    public InfoPanelView() {
        setSpacing(11);
        setPadding(new Insets(11, 13, 14, 13));
        getStyleClass().add("inspector-content");

        // --- ヒストグラムカード ---
        VBox histCard = new VBox(8);
        histCard.getStyleClass().add("control-card");

        Label histTitle = new Label("RGB / 輝度ヒストグラム");
        histTitle.getStyleClass().add("section-header");

        histCanvas = new Canvas(280, 124);
        StackPane histWrapper = new StackPane(histCanvas);
        histWrapper.setMinWidth(100);
        histWrapper.setPrefHeight(124);
        histWrapper.widthProperty().addListener((obs, ov, nv) -> {
            double targetW = Math.max(120, Math.floor(nv.doubleValue()));
            if (Math.abs(histCanvas.getWidth() - targetW) >= 1.0) {
                histCanvas.setWidth(targetW);
                updateHistogram(lastHistImage);
            }
        });

        infoMetaLabel = new Label("画像未読み込み");
        infoMetaLabel.getStyleClass().add("hint-label");

        histCard.getChildren().addAll(histTitle, histWrapper, infoMetaLabel);

        // --- 編集履歴カード ---
        VBox histListCard = new VBox(8);
        histListCard.getStyleClass().add("control-card");
        VBox.setVgrow(histListCard, Priority.ALWAYS);

        Label historyTitle = new Label("編集履歴 (クリックで任意の時点へ)");
        historyTitle.getStyleClass().add("section-header");

        historyListView = new ListView<>();
        historyListView.setPlaceholder(new Label("編集履歴がありません"));
        VBox.setVgrow(historyListView, Priority.ALWAYS);

        historyListView.getSelectionModel().selectedIndexProperty().addListener((obs, oldIdx, newIdx) -> {
            if (syncingHistory || newIdx == null || newIdx.intValue() < 0) return;
            if (onJumpHistory != null) {
                onJumpHistory.accept(newIdx.intValue());
            }
        });

        histListCard.getChildren().addAll(historyTitle, historyListView);

        getChildren().addAll(histCard, histListCard);
        drawEmptyHistogram();
    }

    /**
     * 高速サンプリング（最大40,000px）でヒストグラムを計算・描画します。
     */
    public void updateHistogram(BufferedImage img) {
        this.lastHistImage = img;
        if (img == null) {
            drawEmptyHistogram();
            infoMetaLabel.setText("画像未読み込み");
            return;
        }

        BufferedImage argb = ImageLayer.ensureIntArgb(img);
        int[] data = ((DataBufferInt) argb.getRaster().getDataBuffer()).getData();
        int total = data.length;
        int step = Math.max(1, total / 40000);

        int[] rBins = new int[256];
        int[] gBins = new int[256];
        int[] bBins = new int[256];
        int[] lBins = new int[256];
        int maxVal = 1;

        for (int i = 0; i < total; i += step) {
            int p = data[i];
            if (((p >>> 24) & 0xFF) < 10) continue;
            int r = (p >>> 16) & 0xFF;
            int g = (p >>> 8) & 0xFF;
            int b = p & 0xFF;
            int l = (int) (0.299 * r + 0.587 * g + 0.114 * b);
            if (++rBins[r] > maxVal) maxVal = rBins[r];
            if (++gBins[g] > maxVal) maxVal = gBins[g];
            if (++bBins[b] > maxVal) maxVal = bBins[b];
            if (++lBins[l] > maxVal) maxVal = lBins[l];
        }

        double w = histCanvas.getWidth();
        double h = histCanvas.getHeight();
        GraphicsContext g = histCanvas.getGraphicsContext2D();
        g.setFill(Color.rgb(12, 14, 22));
        g.fillRoundRect(0, 0, w, h, 6, 6);

        // 補助グリッド
        g.setStroke(Color.rgb(255, 255, 255, 0.08));
        g.setLineWidth(1);
        for (int i = 1; i < 4; i++) {
            double gx = w * i / 4.0;
            g.strokeLine(gx, 0, gx, h);
        }

        drawChannel(g, lBins, maxVal, w, h, Color.rgb(226, 232, 240, 0.25));
        drawChannel(g, rBins, maxVal, w, h, Color.rgb(239, 68, 68, 0.50));
        drawChannel(g, gBins, maxVal, w, h, Color.rgb(34, 197, 94, 0.45));
        drawChannel(g, bBins, maxVal, w, h, Color.rgb(59, 130, 246, 0.50));

        infoMetaLabel.setText(String.format("出力サイズ: %d × %d px", img.getWidth(), img.getHeight()));
    }

    private void drawChannel(GraphicsContext g, int[] bins, int maxVal, double w, double h, Color color) {
        g.setFill(color);
        double barW = w / 256.0;
        for (int i = 0; i < 256; i++) {
            double barH = (bins[i] / (double) maxVal) * (h - 6);
            if (barH > 0.5) {
                g.fillRect(i * barW, h - barH, Math.max(1.2, barW), barH);
            }
        }
    }

    private void drawEmptyHistogram() {
        GraphicsContext g = histCanvas.getGraphicsContext2D();
        g.setFill(Color.rgb(12, 14, 22));
        g.fillRoundRect(0, 0, histCanvas.getWidth(), histCanvas.getHeight(), 6, 6);
    }

    public void updateHistory(DocumentModel doc) {
        syncingHistory = true;
        List<String> labels = doc.getHistoryLabels();
        int current = doc.getCurrentHistoryIndex();
        historyListView.getItems().setAll(labels);
        historyListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setOpacity(1.0);
                } else {
                    int idx = getIndex();
                    setText((idx + 1) + ". " + item);
                    setOpacity(idx > current ? 0.45 : 1.0);
                }
            }
        });
        if (current >= 0 && current < labels.size()) {
            historyListView.getSelectionModel().select(current);
        }
        syncingHistory = false;
    }

    public void setOnJumpHistory(IntConsumer c) { this.onJumpHistory = c; }
}
