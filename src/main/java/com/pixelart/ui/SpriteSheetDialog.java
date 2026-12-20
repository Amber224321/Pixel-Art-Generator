package com.pixelart.ui;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * スプライトシートの「分割（等分割エクスポート）」および「結合（複数画像をタイル結合）」ダイアログ。
 */
public class SpriteSheetDialog extends Stage {

    private final BufferedImage currentImage;
    private final File initialDir;

    public SpriteSheetDialog(Stage owner, BufferedImage currentImage, File initialDir) {
        this.currentImage = currentImage;
        this.initialDir = initialDir;

        initOwner(owner);
        initModality(Modality.APPLICATION_MODAL);
        setTitle("スプライトシート 分割・結合ツール");
        setMinWidth(520);
        setMinHeight(400);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
            new Tab("現在画像を分割", buildSplitTab()),
            new Tab("複数画像をシート結合", buildMergeTab())
        );

        VBox root = new VBox(tabs);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        root.getStyleClass().add("batch-dialog");

        Scene scene = new Scene(root, 540, 420);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        setScene(scene);
    }

    private VBox buildSplitTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(16));

        Label info = new Label(currentImage != null
            ? String.format("対象画像サイズ: %d × %d px", currentImage.getWidth(), currentImage.getHeight())
            : "※ メイン画面に画像が読み込まれていません");
        info.getStyleClass().add("field-label");

        Spinner<Integer> colsSpin = new Spinner<>(1, 64, 4);
        colsSpin.setEditable(true);
        Spinner<Integer> rowsSpin = new Spinner<>(1, 64, 4);
        rowsSpin.setEditable(true);

        HBox gridRow = new HBox(10, new Label("横の分割数:"), colsSpin, new Label("縦の分割数:"), rowsSpin);
        gridRow.setAlignment(Pos.CENTER_LEFT);

        Label status = new Label("");
        status.getStyleClass().add("status-meta");

        Button splitBtn = new Button("出力フォルダを選んで分割保存...");
        splitBtn.getStyleClass().add("primary-button");
        splitBtn.setDisable(currentImage == null);
        splitBtn.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("分割画像の保存先フォルダを選択");
            if (initialDir != null && initialDir.exists()) dc.setInitialDirectory(initialDir);
            File dir = dc.showDialog(this);
            if (dir == null) return;

            int cols = colsSpin.getValue();
            int rows = rowsSpin.getValue();
            int cellW = Math.max(1, currentImage.getWidth() / cols);
            int cellH = Math.max(1, currentImage.getHeight() / rows);
            int count = 0;
            try {
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        BufferedImage tile = currentImage.getSubimage(c * cellW, r * cellH, cellW, cellH);
                        ImageIO.write(tile, "png", new File(dir, String.format("sprite_%02d_%02d.png", r, c)));
                        count++;
                    }
                }
                status.setText(count + " 枚のタイル画像を保存しました (" + cellW + "×" + cellH + " px)");
            } catch (Exception ex) {
                status.setText("分割エラー: " + ex.getMessage());
            }
        });

        box.getChildren().addAll(info, gridRow, splitBtn, status);
        return box;
    }

    private VBox buildMergeTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(16));

        ObservableList<File> files = FXCollections.observableArrayList();
        ListView<File> list = new ListView<>(files);
        list.setPrefHeight(180);
        list.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(File item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getName());
            }
        });
        VBox.setVgrow(list, Priority.ALWAYS);

        Button addBtn = new Button("画像を追加...");
        addBtn.getStyleClass().add("toolbar-button");
        addBtn.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("結合する画像を選択");
            if (initialDir != null && initialDir.exists()) fc.setInitialDirectory(initialDir);
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("画像ファイル", "*.png", "*.jpg", "*.bmp", "*.gif"));
            List<File> picked = fc.showOpenMultipleDialog(this);
            if (picked != null) files.addAll(picked);
        });

        Button clearBtn = new Button("クリア");
        clearBtn.getStyleClass().add("ghost-button");
        clearBtn.setOnAction(e -> files.clear());

        Spinner<Integer> colsSpin = new Spinner<>(1, 64, 4);
        colsSpin.setEditable(true);
        HBox topRow = new HBox(8, addBtn, clearBtn, new Region(), new Label("横の列数:"), colsSpin);
        HBox.setHgrow(topRow.getChildren().get(2), Priority.ALWAYS);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label status = new Label("");
        status.getStyleClass().add("status-meta");

        Button mergeBtn = new Button("1枚のスプライトシートとして保存...");
        mergeBtn.getStyleClass().add("primary-button");
        mergeBtn.setOnAction(e -> {
            if (files.isEmpty()) { status.setText("画像を追加してください"); return; }
            FileChooser fc = new FileChooser();
            fc.setTitle("スプライトシートを保存");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG 画像 (*.png)", "*.png"));
            fc.setInitialFileName("spritesheet.png");
            if (initialDir != null && initialDir.exists()) fc.setInitialDirectory(initialDir);
            File outFile = fc.showSaveDialog(this);
            if (outFile == null) return;

            try {
                int cols = Math.max(1, colsSpin.getValue());
                int rows = (int) Math.ceil(files.size() / (double) cols);
                BufferedImage[] imgs = new BufferedImage[files.size()];
                int cellW = 1, cellH = 1;
                for (int i = 0; i < files.size(); i++) {
                    imgs[i] = ImageIO.read(files.get(i));
                    if (imgs[i] != null) {
                        cellW = Math.max(cellW, imgs[i].getWidth());
                        cellH = Math.max(cellH, imgs[i].getHeight());
                    }
                }
                BufferedImage sheet = new BufferedImage(cellW * cols, cellH * rows, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = sheet.createGraphics();
                for (int i = 0; i < imgs.length; i++) {
                    if (imgs[i] == null) continue;
                    int r = i / cols;
                    int c = i % cols;
                    g.drawImage(imgs[i], c * cellW, r * cellH, null);
                }
                g.dispose();
                ImageIO.write(sheet, "png", outFile);
                status.setText(String.format("保存しました: %s (%d×%d px)", outFile.getName(), sheet.getWidth(), sheet.getHeight()));
            } catch (Exception ex) {
                status.setText("結合エラー: " + ex.getMessage());
            }
        });

        box.getChildren().addAll(topRow, list, mergeBtn, status);
        return box;
    }
}
