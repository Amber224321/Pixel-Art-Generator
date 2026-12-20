package com.pixelart.ui;

import com.pixelart.model.PixelConfig;
import com.pixelart.processor.PixelConverter;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * 現在の変換設定を使って複数画像を一括でドット絵変換・出力するダイアログ。
 */
public class BatchConvertDialog extends Stage {

    private final ObservableList<File> inputFiles = FXCollections.observableArrayList();
    private final PixelConfig configSnapshot;
    private File outputDir;

    private final ListView<File> fileListView;
    private final TextField outputDirField;
    private final ComboBox<Integer> scaleCombo;
    private final TextField suffixField;
    private final ProgressBar progressBar;
    private final Label statusLabel;
    private final Button runBtn;

    public BatchConvertDialog(Stage owner, PixelConfig config, File initialDir) {
        this.configSnapshot = config.copy();
        this.outputDir = initialDir;

        initOwner(owner);
        initModality(Modality.APPLICATION_MODAL);
        setTitle("バッチ一括変換");
        setMinWidth(560);
        setMinHeight(460);

        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.getStyleClass().add("batch-dialog");

        Label title = new Label("現在の変換設定で複数画像をまとめて変換");
        title.getStyleClass().add("panel-title");

        // ファイル選択リスト
        HBox listHeader = new HBox(8);
        listHeader.setAlignment(Pos.CENTER_LEFT);
        Label listLbl = new Label("対象画像リスト (ドラッグ＆ドロップ可):");
        listLbl.getStyleClass().add("field-label");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button addBtn = new Button("画像を追加...");
        addBtn.getStyleClass().add("toolbar-button");
        addBtn.setOnAction(e -> addFiles());

        Button clearBtn = new Button("クリア");
        clearBtn.getStyleClass().add("ghost-button");
        clearBtn.setOnAction(e -> inputFiles.clear());

        listHeader.getChildren().addAll(listLbl, sp, addBtn, clearBtn);

        fileListView = new ListView<>(inputFiles);
        fileListView.setPrefHeight(190);
        fileListView.setPlaceholder(new Label("ここに画像ファイルをドラッグ＆ドロップ、または「画像を追加...」から選択"));
        fileListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(File item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getName() + "  (" + item.getParent() + ")");
            }
        });
        fileListView.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        fileListView.setOnDragDropped(e -> {
            if (e.getDragboard().hasFiles()) {
                addFileList(e.getDragboard().getFiles());
                e.setDropCompleted(true);
            }
            e.consume();
        });
        VBox.setVgrow(fileListView, Priority.ALWAYS);

        // 出力フォルダ & オプション
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);

        Label dirLbl = new Label("出力フォルダ:");
        dirLbl.getStyleClass().add("field-label");
        outputDirField = new TextField(outputDir != null ? outputDir.getAbsolutePath() : "");
        outputDirField.setEditable(false);
        outputDirField.setPromptText("出力先フォルダを選択してください");
        GridPane.setHgrow(outputDirField, Priority.ALWAYS);

        Button browseDirBtn = new Button("参照...");
        browseDirBtn.getStyleClass().add("toolbar-button");
        browseDirBtn.setOnAction(e -> chooseOutputDir());

        Label scaleLbl = new Label("出力倍率:");
        scaleLbl.getStyleClass().add("field-label");
        scaleCombo = new ComboBox<>();
        scaleCombo.getItems().addAll(1, 4, 8, 16, 32);
        scaleCombo.setValue(1);
        scaleCombo.setPrefWidth(120);

        Label suffixLbl = new Label("ファイル名接尾辞:");
        suffixLbl.getStyleClass().add("field-label");
        suffixField = new TextField("_pixel");
        suffixField.setPrefWidth(140);

        HBox optRow = new HBox(10, scaleCombo, suffixLbl, suffixField);
        optRow.setAlignment(Pos.CENTER_LEFT);

        grid.add(dirLbl, 0, 0);
        grid.add(outputDirField, 1, 0);
        grid.add(browseDirBtn, 2, 0);
        grid.add(scaleLbl, 0, 1);
        grid.add(optRow, 1, 1, 2, 1);

        // 進捗バー & 実行ボタン
        progressBar = new ProgressBar(0);
        progressBar.setMaxWidth(Double.MAX_VALUE);

        statusLabel = new Label("待機中");
        statusLabel.getStyleClass().add("status-meta");

        HBox footer = new HBox(10);
        footer.setAlignment(Pos.CENTER_RIGHT);

        Button closeBtn = new Button("閉じる");
        closeBtn.setOnAction(e -> close());

        runBtn = new Button("一括変換を実行");
        runBtn.setGraphic(Icons.create(Icons.BATCH, 14));
        runBtn.getStyleClass().add("primary-button");
        runBtn.setOnAction(e -> runBatch());

        footer.getChildren().addAll(statusLabel, new Region(), closeBtn, runBtn);
        HBox.setHgrow(footer.getChildren().get(1), Priority.ALWAYS);

        root.getChildren().addAll(title, listHeader, fileListView, grid, progressBar, footer);

        Scene scene = new Scene(root, 600, 480);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        setScene(scene);
    }

    private void addFiles() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("一括変換する画像を選択");
        if (outputDir != null && outputDir.exists()) {
            chooser.setInitialDirectory(outputDir);
        }
        chooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("画像ファイル", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"),
            new FileChooser.ExtensionFilter("すべてのファイル", "*.*")
        );
        List<File> files = chooser.showOpenMultipleDialog(this);
        if (files != null) {
            addFileList(files);
        }
    }

    private void addFileList(List<File> files) {
        for (File f : files) {
            if (f.isFile() && !inputFiles.contains(f)) {
                inputFiles.add(f);
                if (outputDir == null && f.getParentFile() != null) {
                    outputDir = f.getParentFile();
                    outputDirField.setText(outputDir.getAbsolutePath());
                }
            }
        }
    }

    private void chooseOutputDir() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("出力フォルダを選択");
        if (outputDir != null && outputDir.exists()) {
            chooser.setInitialDirectory(outputDir);
        }
        File dir = chooser.showDialog(this);
        if (dir != null) {
            outputDir = dir;
            outputDirField.setText(dir.getAbsolutePath());
        }
    }

    private void runBatch() {
        if (inputFiles.isEmpty()) {
            statusLabel.setText("対象画像を追加してください");
            return;
        }
        if (outputDir == null || !outputDir.exists()) {
            statusLabel.setText("有効な出力フォルダを選択してください");
            return;
        }

        List<File> targets = List.copyOf(inputFiles);
        int scale = scaleCombo.getValue() != null ? scaleCombo.getValue() : 1;
        String suffix = suffixField.getText() != null ? suffixField.getText() : "_pixel";
        File outFolder = outputDir;

        runBtn.setDisable(true);
        progressBar.setProgress(0);
        statusLabel.setText("変換を開始しています...");

        Thread worker = new Thread(() -> {
            int success = 0;
            int failed = 0;
            for (int i = 0; i < targets.size(); i++) {
                File f = targets.get(i);
                int idx = i + 1;
                Platform.runLater(() -> statusLabel.setText(String.format("変換中 (%d / %d): %s", idx, targets.size(), f.getName())));

                try {
                    BufferedImage src = ImageIO.read(f);
                    if (src == null) {
                        failed++;
                        continue;
                    }
                    BufferedImage converted = PixelConverter.convert(src, configSnapshot);
                    BufferedImage outImg = scaleImage(converted, scale);

                    String baseName = f.getName();
                    int dot = baseName.lastIndexOf('.');
                    if (dot > 0) baseName = baseName.substring(0, dot);
                    String outName = baseName + suffix + (scale > 1 ? "_" + scale + "x" : "") + ".png";
                    ImageIO.write(outImg, "png", new File(outFolder, outName));
                    success++;
                } catch (Exception ex) {
                    failed++;
                }

                double progress = (double) idx / targets.size();
                Platform.runLater(() -> progressBar.setProgress(progress));
            }

            int finalSuccess = success;
            int finalFailed = failed;
            Platform.runLater(() -> {
                runBtn.setDisable(false);
                statusLabel.setText(String.format("完了! 成功: %d件 / 失敗: %d件", finalSuccess, finalFailed));
            });
        }, "batch-pixel-worker");
        worker.setDaemon(true);
        worker.start();
    }

    private BufferedImage scaleImage(BufferedImage src, int scaleFactor) {
        if (scaleFactor <= 1) return src;
        int w = src.getWidth() * scaleFactor;
        int h = src.getHeight() * scaleFactor;
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dest.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return dest;
    }
}
