package com.pixelart.ui;

import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * よく使う操作＋Pixel化ON/OFF切替にワンクリックでアクセスできるトップツールバー。
 */
public class TopToolbarView extends HBox {

    private Runnable onOpenFile;
    private IntConsumer onExportPngScaled;
    private Consumer<String> onExportFormat; // "JPG", "BMP", "ICO"
    private Runnable onPasteClipboard;
    private Runnable onCopyClipboard;
    private Runnable onOpenBatch;
    private Runnable onOpenGifExport;
    private Consumer<Boolean> onPixelateToggled;
    private Consumer<CanvasView.DisplayMode> onDisplayModeChanged;
    private Consumer<Boolean> onGridToggled;
    private Runnable onZoomIn;
    private Runnable onZoomOut;
    private Runnable onFitToScreen;
    private Consumer<Boolean> onAutoFitToggled;
    private Runnable onResetZoom;
    private Consumer<ThemeManager.Theme> onThemeChanged;

    private final ToggleButton pixelateToggleBtn;
    private final Button zoomPercentBtn;
    private final ToggleButton autoFitToggleBtn;
    private final ToggleButton gridToggleBtn;
    private final Map<CanvasView.DisplayMode, ToggleButton> modeButtons = new EnumMap<>(CanvasView.DisplayMode.class);
    private final ComboBox<ThemeManager.Theme> themeCombo;
    private boolean syncingTheme = false;
    private boolean syncingPixelate = false;
    private boolean syncingAutoFit = false;

    public TopToolbarView() {
        setSpacing(7);
        setPadding(new Insets(6, 12, 6, 12));
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("top-toolbar");

        // --- 1. ファイル & クリップボード ---
        Button openBtn = new Button("開く");
        openBtn.setGraphic(Icons.create(Icons.FOLDER_OPEN, 14));
        openBtn.getStyleClass().add("toolbar-button");
        openBtn.setMinWidth(Region.USE_PREF_SIZE);
        openBtn.setTooltip(new Tooltip("画像を開く (Ctrl+O)"));
        openBtn.setOnAction(e -> { if (onOpenFile != null) onOpenFile.run(); });

        SplitMenuButton saveBtn = new SplitMenuButton();
        saveBtn.setText("保存");
        saveBtn.setGraphic(Icons.create(Icons.DOWNLOAD, 14));
        saveBtn.getStyleClass().add("primary-split-button");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setTooltip(new Tooltip("PNG形式で保存 (Ctrl+S) / 右矢印で拡大保存・JPG・BMP・ICO"));
        saveBtn.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(1); });

        MenuItem save1x = new MenuItem("PNG 保存 (1:1 原寸)");
        save1x.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(1); });
        MenuItem save4x = new MenuItem("PNG 4倍 拡大保存 (4x)");
        save4x.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(4); });
        MenuItem save8x = new MenuItem("PNG 8倍 拡大保存 (8x)");
        save8x.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(8); });
        MenuItem save16x = new MenuItem("PNG 16倍 拡大保存 (16x)");
        save16x.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(16); });
        MenuItem save32x = new MenuItem("PNG 32倍 拡大保存 (32x)");
        save32x.setOnAction(e -> { if (onExportPngScaled != null) onExportPngScaled.accept(32); });
        MenuItem saveJpg = new MenuItem("JPEG で保存 (.jpg)");
        saveJpg.setOnAction(e -> { if (onExportFormat != null) onExportFormat.accept("JPG"); });
        MenuItem saveBmp = new MenuItem("BMP で保存 (.bmp)");
        saveBmp.setOnAction(e -> { if (onExportFormat != null) onExportFormat.accept("BMP"); });
        MenuItem saveIco = new MenuItem("Windows アイコンで保存 (.ico)");
        saveIco.setOnAction(e -> { if (onExportFormat != null) onExportFormat.accept("ICO"); });
        saveBtn.getItems().addAll(
            save1x, save4x, save8x, save16x, save32x,
            new SeparatorMenuItem(),
            saveJpg, saveBmp, saveIco
        );

        Button pasteBtn = new Button();
        pasteBtn.setGraphic(Icons.create(Icons.PASTE, 14));
        pasteBtn.getStyleClass().add("icon-button");
        pasteBtn.setTooltip(new Tooltip("クリップボードから貼付 (Ctrl+V)"));
        pasteBtn.setOnAction(e -> { if (onPasteClipboard != null) onPasteClipboard.run(); });

        Button copyBtn = new Button();
        copyBtn.setGraphic(Icons.create(Icons.COPY, 14));
        copyBtn.getStyleClass().add("icon-button");
        copyBtn.setTooltip(new Tooltip("画像をクリップボードにコピー (Ctrl+C)"));
        copyBtn.setOnAction(e -> { if (onCopyClipboard != null) onCopyClipboard.run(); });

        Button batchBtn = new Button();
        batchBtn.setGraphic(Icons.create(Icons.BATCH, 14));
        batchBtn.getStyleClass().add("icon-button");
        batchBtn.setTooltip(new Tooltip("複数画像バッチ一括変換 (Ctrl+Shift+B)"));
        batchBtn.setOnAction(e -> { if (onOpenBatch != null) onOpenBatch.run(); });

        Button gifBtn = new Button("GIF");
        gifBtn.setGraphic(Icons.create(Icons.FILM, 14));
        gifBtn.getStyleClass().add("toolbar-button");
        gifBtn.setMinWidth(Region.USE_PREF_SIZE);
        gifBtn.setTooltip(new Tooltip("GIFアニメーション書き出し・エフェクト生成 (Ctrl+Shift+G)"));
        gifBtn.setOnAction(e -> { if (onOpenGifExport != null) onOpenGifExport.run(); });

        // --- 2. Pixel化 ON/OFF ハイブリッド切替 ---
        pixelateToggleBtn = new ToggleButton("Pixel化: ON");
        pixelateToggleBtn.setGraphic(Icons.create(Icons.SPARKLES, 14));
        pixelateToggleBtn.setSelected(true);
        pixelateToggleBtn.getStyleClass().add("toolbar-toggle");
        pixelateToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        pixelateToggleBtn.setTooltip(new Tooltip("OFFにすると通常の画像編集ソフトモード（高解像度のまま編集・保存）になります"));
        pixelateToggleBtn.setOnAction(e -> {
            if (syncingPixelate) return;
            boolean on = pixelateToggleBtn.isSelected();
            pixelateToggleBtn.setText(on ? "Pixel化: ON" : "Pixel化: OFF");
            if (onPixelateToggled != null) onPixelateToggled.accept(on);
        });

        // --- 3. 表示モード切替 ---
        HBox modeGroupBox = new HBox(2);
        modeGroupBox.getStyleClass().add("segmented-control");
        modeGroupBox.setAlignment(Pos.CENTER);
        ToggleGroup modeGroup = new ToggleGroup();

        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.PIXEL, "結果", "編集・変換後の結果を表示 (Alt+1)");
        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.SPLIT, "比較", "左右スプリットで元画像と比較 (Alt+2)");
        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.ORIGINAL, "元画像", "元画像を表示 (Alt+3)");

        gridToggleBtn = new ToggleButton();
        gridToggleBtn.setGraphic(Icons.create(Icons.GRID, 14));
        gridToggleBtn.getStyleClass().add("toolbar-toggle");
        gridToggleBtn.setTooltip(new Tooltip("ピクセルグリッド表示切替 (Ctrl+G) ※400%以上で表示"));
        gridToggleBtn.setOnAction(e -> {
            if (onGridToggled != null) onGridToggled.accept(gridToggleBtn.isSelected());
        });

        // --- 4. ズーム操作 ---
        HBox zoomGroup = new HBox(2);
        zoomGroup.getStyleClass().add("zoom-group");
        zoomGroup.setAlignment(Pos.CENTER);

        Button zoomOutBtn = new Button();
        zoomOutBtn.setGraphic(Icons.create(Icons.ZOOM_OUT, 14));
        zoomOutBtn.getStyleClass().add("icon-button");
        zoomOutBtn.setTooltip(new Tooltip("縮小 (Ctrl+-)"));
        zoomOutBtn.setOnAction(e -> { if (onZoomOut != null) onZoomOut.run(); });

        zoomPercentBtn = new Button("100%");
        zoomPercentBtn.getStyleClass().add("zoom-readout-button");
        zoomPercentBtn.setMinWidth(Region.USE_PREF_SIZE);
        zoomPercentBtn.setTooltip(new Tooltip("クリックで 100% (1:1) 表示 (Ctrl+1)"));
        zoomPercentBtn.setOnAction(e -> { if (onResetZoom != null) onResetZoom.run(); });

        Button zoomInBtn = new Button();
        zoomInBtn.setGraphic(Icons.create(Icons.ZOOM_IN, 14));
        zoomInBtn.getStyleClass().add("icon-button");
        zoomInBtn.setTooltip(new Tooltip("拡大 (Ctrl++)"));
        zoomInBtn.setOnAction(e -> { if (onZoomIn != null) onZoomIn.run(); });

        Button fitBtn = new Button();
        fitBtn.setGraphic(Icons.create(Icons.FIT_SCREEN, 14));
        fitBtn.getStyleClass().add("icon-button");
        fitBtn.setTooltip(new Tooltip("画面にフィット (Ctrl+0)"));
        fitBtn.setOnAction(e -> { if (onFitToScreen != null) onFitToScreen.run(); });

        zoomGroup.getChildren().addAll(zoomOutBtn, zoomPercentBtn, zoomInBtn, fitBtn);

        autoFitToggleBtn = new ToggleButton("自動フィット");
        autoFitToggleBtn.getStyleClass().add("toolbar-toggle");
        autoFitToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        autoFitToggleBtn.setTooltip(new Tooltip("ONにすると、ウィンドウ変更や変換のたびに常に画面全体へ自動フィットします"));
        autoFitToggleBtn.setOnAction(e -> {
            if (syncingAutoFit) return;
            if (onAutoFitToggled != null) onAutoFitToggled.accept(autoFitToggleBtn.isSelected());
        });

        HBox zoomBox = new HBox(6, zoomGroup, autoFitToggleBtn);
        zoomBox.setAlignment(Pos.CENTER);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        themeCombo = new ComboBox<>();
        themeCombo.getItems().addAll(ThemeManager.Theme.values());
        themeCombo.setValue(ThemeManager.Theme.MODERN_DARK);
        themeCombo.getStyleClass().add("theme-combo");
        themeCombo.setPrefWidth(190);
        themeCombo.setVisibleRowCount(ThemeManager.Theme.values().length + 2);
        themeCombo.setTooltip(new Tooltip("UIテーマを切替"));
        themeCombo.setOnAction(e -> {
            if (syncingTheme) return;
            if (onThemeChanged != null && themeCombo.getValue() != null) {
                onThemeChanged.accept(themeCombo.getValue());
            }
        });

        getChildren().addAll(
            openBtn, saveBtn, pasteBtn, copyBtn, batchBtn, gifBtn,
            createDivider(),
            pixelateToggleBtn, modeGroupBox, gridToggleBtn,
            createDivider(),
            zoomBox,
            spacer,
            themeCombo
        );
    }

    private void addModeButton(HBox container, ToggleGroup group, CanvasView.DisplayMode mode, String text, String tooltip) {
        ToggleButton btn = new ToggleButton(text);
        btn.setToggleGroup(group);
        btn.getStyleClass().add("segment-button");
        btn.setTooltip(new Tooltip(tooltip));
        btn.setSelected(mode == CanvasView.DisplayMode.PIXEL);
        btn.setOnAction(e -> {
            if (!btn.isSelected()) { btn.setSelected(true); return; }
            if (onDisplayModeChanged != null) onDisplayModeChanged.accept(mode);
        });
        modeButtons.put(mode, btn);
        container.getChildren().add(btn);
    }

    private Separator createDivider() {
        Separator sep = new Separator(Orientation.VERTICAL);
        sep.getStyleClass().add("toolbar-separator");
        return sep;
    }

    public void setPixelateSelected(boolean enabled) {
        syncingPixelate = true;
        pixelateToggleBtn.setSelected(enabled);
        pixelateToggleBtn.setText(enabled ? "Pixel化: ON" : "Pixel化: OFF");
        syncingPixelate = false;
    }

    public void setZoomScale(double scale) { zoomPercentBtn.setText(Math.round(scale * 100) + "%"); }
    public void setSelectedDisplayMode(CanvasView.DisplayMode mode) {
        ToggleButton btn = modeButtons.get(mode);
        if (btn != null) btn.setSelected(true);
    }
    public void setGridSelected(boolean selected) { gridToggleBtn.setSelected(selected); }
    public void setAutoFitSelected(boolean selected) {
        syncingAutoFit = true;
        autoFitToggleBtn.setSelected(selected);
        syncingAutoFit = false;
    }
    public void setSelectedTheme(ThemeManager.Theme theme) {
        syncingTheme = true;
        themeCombo.setValue(theme);
        syncingTheme = false;
    }

    public void setOnOpenFile(Runnable r) { this.onOpenFile = r; }
    public void setOnExportPngScaled(IntConsumer c) { this.onExportPngScaled = c; }
    public void setOnExportFormat(Consumer<String> c) { this.onExportFormat = c; }
    public void setOnPasteClipboard(Runnable r) { this.onPasteClipboard = r; }
    public void setOnCopyClipboard(Runnable r) { this.onCopyClipboard = r; }
    public void setOnOpenBatch(Runnable r) { this.onOpenBatch = r; }
    public void setOnOpenGifExport(Runnable r) { this.onOpenGifExport = r; }
    public void setOnPixelateToggled(Consumer<Boolean> c) { this.onPixelateToggled = c; }
    public void setOnDisplayModeChanged(Consumer<CanvasView.DisplayMode> c) { this.onDisplayModeChanged = c; }
    public void setOnGridToggled(Consumer<Boolean> c) { this.onGridToggled = c; }
    public void setOnZoomIn(Runnable r) { this.onZoomIn = r; }
    public void setOnZoomOut(Runnable r) { this.onZoomOut = r; }
    public void setOnFitToScreen(Runnable r) { this.onFitToScreen = r; }
    public void setOnAutoFitToggled(Consumer<Boolean> c) { this.onAutoFitToggled = c; }
    public void setOnResetZoom(Runnable r) { this.onResetZoom = r; }
    public void setOnThemeChanged(Consumer<ThemeManager.Theme> c) { this.onThemeChanged = c; }
}
