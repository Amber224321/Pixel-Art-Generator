package com.pixelart.ui;

import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * 上部統合リボンUI：
 * 上段タブ（ファイル / 編集 / 選択 / 切り抜き / 表示 / テーマ / ヘルプ）をクリックすると、
 * 下段のバー内容が切り替わります。下段バーの一番左には「移動」ボタンを常時固定表示します。
 */
public class RibbonBarView extends VBox {

    public enum RibbonTab {
        FILE("ファイル", Icons.FILE),
        EDIT("編集", Icons.SLIDERS),
        SELECT("選択", Icons.SELECT_RECT),
        CROP("切り抜き", Icons.CROP),
        VIEW("表示", Icons.EYE),
        THEME("テーマ", Icons.PALETTE),
        HELP("ヘルプ", Icons.HELP);

        private final String label;
        private final String icon;
        RibbonTab(String label, String icon) { this.label = label; this.icon = icon; }
    }

    private final Map<RibbonTab, ToggleButton> tabButtons = new EnumMap<>(RibbonTab.class);
    private final Map<RibbonTab, Node> tabPanes = new EnumMap<>(RibbonTab.class);
    private final ToggleGroup ribbonTabGroup = new ToggleGroup();

    // 常時固定「移動」ボタン＆ツールボタン群
    private final ToggleButton panBtn;
    private final ToggleButton rectSelectBtn;
    private final ToggleButton wandSelectBtn;
    private final ToggleButton cropToolBtn;

    // 状態同期対象コントロール
    private final Button undoBtn;
    private final Button redoBtn;
    private final ColorPicker colorPicker;
    private final ToggleButton layerPixelateToggleBtn;
    private final CheckBox cropActiveLayerOnlyCheck;
    private final ToggleButton cropSnapBtn;
    private final ToggleButton cropFreeNonPixelBtn;
    private final Map<CanvasView.DisplayMode, ToggleButton> modeButtons = new EnumMap<>(CanvasView.DisplayMode.class);
    private final ToggleButton gridToggleBtn;
    private final Button zoomPercentBtn;
    private final ToggleButton autoFitToggleBtn;
    private final Map<ThemeManager.Theme, ToggleButton> themeButtons = new EnumMap<>(ThemeManager.Theme.class);

    private boolean syncingTool = false;
    private boolean syncingColor = false;
    private boolean syncingPixelate = false;
    private boolean syncingAutoFit = false;
    private boolean syncingTheme = false;

    // コールバック群
    private Runnable onOpenFile;
    private IntConsumer onExportPngScaled;
    private Consumer<String> onExportFormat;
    private Runnable onOpenProject;
    private Runnable onSaveProject;
    private Runnable onOpenBatch;
    private Runnable onOpenSpriteSheet;
    private Runnable onOpenGifExport;

    private Runnable onUndo;
    private Runnable onRedo;
    private Runnable onPasteClipboard;
    private Runnable onCopyClipboard;
    private Consumer<Color> onColorChanged;
    private Consumer<Boolean> onLayerPixelateToggled;

    private Consumer<RetouchToolbarView.ToolMode> onToolSelected;
    private IntConsumer onWandToleranceChanged;
    private Runnable onDeleteSelection;
    private Runnable onInvertSelection;
    private Runnable onClearSelection;

    private DoubleConsumer onCropAspectChanged;
    private Consumer<Boolean> onCropSnapChanged;
    private Runnable onApplyCrop;
    private Runnable onCancelCrop;

    private Consumer<CanvasView.DisplayMode> onDisplayModeChanged;
    private Consumer<Boolean> onGridToggled;
    private Runnable onZoomIn;
    private Runnable onZoomOut;
    private Runnable onFitToScreen;
    private Consumer<Boolean> onAutoFitToggled;
    private Runnable onResetZoom;

    private Consumer<ThemeManager.Theme> onThemeChanged;
    private Runnable onShowShortcuts;
    private Runnable onShowAbout;

    public RibbonBarView() {
        getStyleClass().add("ribbon-bar");

        // === 上段：タブ行 ===
        HBox tabRow = new HBox(2);
        tabRow.setPadding(new Insets(4, 10, 0, 10));
        tabRow.setAlignment(Pos.CENTER_LEFT);
        tabRow.getStyleClass().add("ribbon-tab-bar");

        for (RibbonTab tab : RibbonTab.values()) {
            ToggleButton tb = new ToggleButton(tab.label);
            tb.setGraphic(Icons.create(tab.icon, 13));
            tb.setToggleGroup(ribbonTabGroup);
            tb.getStyleClass().add("ribbon-tab-btn");
            tb.setMinWidth(Region.USE_PREF_SIZE);
            tb.setOnAction(e -> {
                tb.setSelected(true);
                switchTab(tab);
            });
            tabButtons.put(tab, tb);
            tabRow.getChildren().add(tb);
        }

        // === 下段：左端常時固定「移動」＋ 切替リボン領域 ===
        panBtn = new ToggleButton("移動");
        panBtn.setGraphic(Icons.create(Icons.HAND, 14));
        panBtn.getStyleClass().add("toolbar-toggle");
        panBtn.setMinWidth(Region.USE_PREF_SIZE);
        panBtn.setSelected(true);
        panBtn.setTooltip(new Tooltip("移動 / パン (V)\n※他のツール時も中・右ドラッグで移動可"));
        panBtn.setOnAction(e -> {
            if (syncingTool) return;
            panBtn.setSelected(true);
            if (onToolSelected != null) onToolSelected.accept(RetouchToolbarView.ToolMode.PAN);
        });

        // 各種コントロール生成
        undoBtn = createIconTextBtn("戻す", Icons.UNDO, "元に戻す (Ctrl+Z)");
        undoBtn.setDisable(true);
        undoBtn.setOnAction(e -> { if (onUndo != null) onUndo.run(); });

        redoBtn = createIconTextBtn("やり直す", Icons.REDO, "やり直す (Ctrl+Y)");
        redoBtn.setDisable(true);
        redoBtn.setOnAction(e -> { if (onRedo != null) onRedo.run(); });

        colorPicker = new ColorPicker(Color.web("#111118"));
        colorPicker.getStyleClass().add("compact-color-picker");
        colorPicker.setPrefSize(42, 30);
        colorPicker.setTooltip(new Tooltip("描画色を選択"));
        colorPicker.setOnAction(e -> {
            if (!syncingColor && onColorChanged != null) onColorChanged.accept(colorPicker.getValue());
        });

        layerPixelateToggleBtn = new ToggleButton("Pixel化: ON");
        layerPixelateToggleBtn.setGraphic(Icons.create(Icons.SPARKLES, 14));
        layerPixelateToggleBtn.setSelected(true);
        layerPixelateToggleBtn.getStyleClass().add("toolbar-toggle");
        layerPixelateToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        layerPixelateToggleBtn.setTooltip(new Tooltip("現在選択中のレイヤーのピクセル化 ON/OFF を切り替えます"));
        layerPixelateToggleBtn.setOnAction(e -> {
            if (syncingPixelate) return;
            boolean on = layerPixelateToggleBtn.isSelected();
            layerPixelateToggleBtn.setText(on ? "Pixel化: ON" : "Pixel化: OFF");
            if (onLayerPixelateToggled != null) onLayerPixelateToggled.accept(on);
        });

        rectSelectBtn = createToolToggle("矩形選択", Icons.SELECT_RECT, RetouchToolbarView.ToolMode.SELECT_RECT, "矩形選択 (M)");
        wandSelectBtn = createToolToggle("自動選択", Icons.MAGIC_WAND, RetouchToolbarView.ToolMode.MAGIC_WAND, "マジックワンド自動選択 (W)");
        cropToolBtn = createToolToggle("切り抜き", Icons.CROP, RetouchToolbarView.ToolMode.CROP, "クロップ / 切り抜き (C)");

        cropActiveLayerOnlyCheck = new CheckBox("選択レイヤーのみ");
        cropActiveLayerOnlyCheck.setTooltip(new Tooltip("ONにすると他のレイヤーやキャンバスサイズは変えず、選択中のレイヤーだけ切り抜きます"));

        ToggleGroup cropModeGroup = new ToggleGroup();
        cropSnapBtn = new ToggleButton("ドット吸着");
        cropSnapBtn.setToggleGroup(cropModeGroup);
        cropSnapBtn.setSelected(true);
        cropSnapBtn.getStyleClass().add("segment-button");
        cropSnapBtn.setMinWidth(Region.USE_PREF_SIZE);
        cropSnapBtn.setTooltip(new Tooltip("現在のピクセルサイズに合わせて範囲をスナップします"));
        cropSnapBtn.setOnAction(e -> {
            cropSnapBtn.setSelected(true);
            if (onCropSnapChanged != null) onCropSnapChanged.accept(true);
        });

        cropFreeNonPixelBtn = new ToggleButton("自由 (非Pixel)");
        cropFreeNonPixelBtn.setToggleGroup(cropModeGroup);
        cropFreeNonPixelBtn.getStyleClass().add("segment-button");
        cropFreeNonPixelBtn.setMinWidth(Region.USE_PREF_SIZE);
        cropFreeNonPixelBtn.setTooltip(new Tooltip("ピクセル境界に関係なく自由範囲で切り抜き、切り抜いたレイヤーを非ピクセル（生画像）にします"));
        cropFreeNonPixelBtn.setOnAction(e -> {
            cropFreeNonPixelBtn.setSelected(true);
            if (onCropSnapChanged != null) onCropSnapChanged.accept(false);
        });

        gridToggleBtn = new ToggleButton("グリッド");
        gridToggleBtn.setGraphic(Icons.create(Icons.GRID, 14));
        gridToggleBtn.getStyleClass().add("toolbar-toggle");
        gridToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        gridToggleBtn.setTooltip(new Tooltip("ピクセルグリッド表示切替 (Ctrl+G) ※400%以上で表示"));
        gridToggleBtn.setOnAction(e -> { if (onGridToggled != null) onGridToggled.accept(gridToggleBtn.isSelected()); });

        zoomPercentBtn = new Button("100%");
        zoomPercentBtn.getStyleClass().add("zoom-readout-button");
        zoomPercentBtn.setMinWidth(Region.USE_PREF_SIZE);
        zoomPercentBtn.setTooltip(new Tooltip("クリックで 100% (1:1) 表示 (Ctrl+1)"));
        zoomPercentBtn.setOnAction(e -> { if (onResetZoom != null) onResetZoom.run(); });

        autoFitToggleBtn = new ToggleButton("自動フィット");
        autoFitToggleBtn.setGraphic(Icons.create(Icons.FIT_SCREEN, 13));
        autoFitToggleBtn.getStyleClass().add("toolbar-toggle");
        autoFitToggleBtn.setMinWidth(Region.USE_PREF_SIZE);
        autoFitToggleBtn.setTooltip(new Tooltip("ONにすると、ウィンドウ変更や変換のたびに常に画面全体へ自動フィットします"));
        autoFitToggleBtn.setOnAction(e -> {
            if (syncingAutoFit) return;
            if (onAutoFitToggled != null) onAutoFitToggled.accept(autoFitToggleBtn.isSelected());
        });

        // 各タブの中身を構築
        tabPanes.put(RibbonTab.FILE, buildFilePane());
        tabPanes.put(RibbonTab.EDIT, buildEditPane());
        tabPanes.put(RibbonTab.SELECT, buildSelectPane());
        tabPanes.put(RibbonTab.CROP, buildCropPane());
        tabPanes.put(RibbonTab.VIEW, buildViewPane());
        tabPanes.put(RibbonTab.THEME, buildThemePane());
        tabPanes.put(RibbonTab.HELP, buildHelpPane());

        StackPane dynamicContainer = new StackPane();
        dynamicContainer.setAlignment(Pos.CENTER_LEFT);
        dynamicContainer.setMinWidth(0);
        HBox.setHgrow(dynamicContainer, Priority.ALWAYS);
        dynamicContainer.getChildren().addAll(tabPanes.values());

        HBox contentRow = new HBox(8, panBtn, createDivider(), dynamicContainer);
        contentRow.setPadding(new Insets(6, 12, 6, 12));
        contentRow.setAlignment(Pos.CENTER_LEFT);
        contentRow.getStyleClass().addAll("top-toolbar", "ribbon-content-bar");

        getChildren().addAll(tabRow, contentRow);

        tabButtons.get(RibbonTab.FILE).setSelected(true);
        switchTab(RibbonTab.FILE);
    }

    private HBox buildFilePane() {
        Button openBtn = createIconTextBtn("開く", Icons.FOLDER_OPEN, "画像 / GIFを開く (Ctrl+O)");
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
        saveBtn.getItems().addAll(save1x, save4x, save8x, save16x, save32x, new SeparatorMenuItem(), saveJpg, saveBmp, saveIco);

        Button openProjBtn = createIconTextBtn("読込(.pag)", Icons.FILE, "プロジェクトファイル (.pag) を開く");
        openProjBtn.setOnAction(e -> { if (onOpenProject != null) onOpenProject.run(); });

        Button saveProjBtn = createIconTextBtn("保存(.pag)", Icons.SAVE, "プロジェクトファイル (.pag) を保存 (Ctrl+Shift+P)");
        saveProjBtn.setOnAction(e -> { if (onSaveProject != null) onSaveProject.run(); });

        Button batchBtn = createIconTextBtn("一括変換", Icons.BATCH, "複数画像バッチ一括変換 (Ctrl+Shift+B)");
        batchBtn.setOnAction(e -> { if (onOpenBatch != null) onOpenBatch.run(); });

        Button spriteBtn = createIconTextBtn("スプライト", Icons.SPRITE, "スプライトシート分割・結合");
        spriteBtn.setOnAction(e -> { if (onOpenSpriteSheet != null) onOpenSpriteSheet.run(); });

        Button gifBtn = createIconTextBtn("GIF作成", Icons.FILM, "GIFアニメーション書き出し・エフェクト生成 (Ctrl+Shift+G)");
        gifBtn.setOnAction(e -> { if (onOpenGifExport != null) onOpenGifExport.run(); });

        HBox box = new HBox(6, openBtn, saveBtn, createDivider(), openProjBtn, saveProjBtn, createDivider(), batchBtn, spriteBtn, gifBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildEditPane() {
        Button pasteBtn = createIconTextBtn("貼付", Icons.PASTE, "クリップボードから貼付 (Ctrl+V)");
        pasteBtn.setOnAction(e -> { if (onPasteClipboard != null) onPasteClipboard.run(); });

        Button copyBtn = createIconTextBtn("コピー", Icons.COPY, "画像をクリップボードにコピー (Ctrl+C)");
        copyBtn.setOnAction(e -> { if (onCopyClipboard != null) onCopyClipboard.run(); });

        Label colorLbl = new Label("描画色:");
        colorLbl.getStyleClass().add("field-label");
        colorLbl.setMinWidth(Region.USE_PREF_SIZE);

        HBox box = new HBox(6, undoBtn, redoBtn, createDivider(), pasteBtn, copyBtn, createDivider(), colorLbl, colorPicker, createDivider(), layerPixelateToggleBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildSelectPane() {
        Label tolLbl = new Label("許容度:");
        tolLbl.getStyleClass().add("field-label");
        tolLbl.setMinWidth(Region.USE_PREF_SIZE);
        Slider tolSlider = new Slider(0, 100, 25);
        tolSlider.setPrefWidth(82);
        Label tolVal = new Label("25%");
        tolVal.getStyleClass().add("field-label");
        tolVal.setMinWidth(32);
        tolSlider.valueProperty().addListener((o, ov, nv) -> {
            int iv = (int) Math.round(nv.doubleValue());
            tolVal.setText(iv + "%");
            if (onWandToleranceChanged != null) onWandToleranceChanged.accept(iv);
        });

        Button delSelBtn = createIconTextBtn("透過削除", Icons.TRASH, "選択範囲を透過削除 (Delete)");
        delSelBtn.getStyleClass().setAll("primary-button");
        delSelBtn.setStyle("-fx-padding: 0 10; -fx-min-height: 30; -fx-pref-height: 30;");
        delSelBtn.setOnAction(e -> { if (onDeleteSelection != null) onDeleteSelection.run(); });

        Button invSelBtn = createIconTextBtn("反転", Icons.INVERT, "選択範囲を反転");
        invSelBtn.setOnAction(e -> { if (onInvertSelection != null) onInvertSelection.run(); });

        Button clrSelBtn = createIconTextBtn("解除", Icons.CLOSE, "選択範囲を解除 (Esc)");
        clrSelBtn.setOnAction(e -> { if (onClearSelection != null) onClearSelection.run(); });

        HBox box = new HBox(6, rectSelectBtn, wandSelectBtn, createDivider(), tolLbl, tolSlider, tolVal, createDivider(), delSelBtn, invSelBtn, clrSelBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildCropPane() {
        Label ratioLbl = new Label("比率:");
        ratioLbl.getStyleClass().add("field-label");
        ratioLbl.setMinWidth(Region.USE_PREF_SIZE);
        ComboBox<String> ratioCombo = new ComboBox<>();
        ratioCombo.getItems().addAll("自由", "1:1 (正方形)", "16:9", "4:3", "3:4");
        ratioCombo.setValue("自由");
        ratioCombo.setOnAction(e -> {
            if (onCropAspectChanged == null) return;
            double r = switch (ratioCombo.getValue()) {
                case "1:1 (正方形)" -> 1.0;
                case "16:9" -> 16.0 / 9.0;
                case "4:3" -> 4.0 / 3.0;
                case "3:4" -> 3.0 / 4.0;
                default -> 0.0;
            };
            onCropAspectChanged.accept(r);
        });

        HBox cropModeSeg = new HBox(2, cropSnapBtn, cropFreeNonPixelBtn);
        cropModeSeg.getStyleClass().add("segmented-control");
        cropModeSeg.setAlignment(Pos.CENTER);

        Button applyBtn = createIconTextBtn("確定", Icons.CHECK, "切り抜きを確定 (Enter)");
        applyBtn.getStyleClass().setAll("primary-button");
        applyBtn.setStyle("-fx-padding: 0 12; -fx-min-height: 30; -fx-pref-height: 30;");
        applyBtn.setOnAction(e -> { if (onApplyCrop != null) onApplyCrop.run(); });

        Button cancelBtn = createIconTextBtn("キャンセル", Icons.CLOSE, "切り抜き枠をキャンセル (Esc)");
        cancelBtn.setOnAction(e -> { if (onCancelCrop != null) onCancelCrop.run(); });

        HBox box = new HBox(6, cropToolBtn, createDivider(), ratioLbl, ratioCombo, cropModeSeg, cropActiveLayerOnlyCheck, createDivider(), applyBtn, cancelBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildViewPane() {
        HBox modeGroupBox = new HBox(2);
        modeGroupBox.getStyleClass().add("segmented-control");
        modeGroupBox.setAlignment(Pos.CENTER);
        ToggleGroup modeGroup = new ToggleGroup();
        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.PIXEL, "結果", "編集・変換後の結果を表示 (Alt+1)");
        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.SPLIT, "比較", "左右スプリットで元画像と比較 (Alt+2)");
        addModeButton(modeGroupBox, modeGroup, CanvasView.DisplayMode.ORIGINAL, "元画像", "元画像を表示 (Alt+3)");

        Button zoomOutBtn = new Button();
        zoomOutBtn.setGraphic(Icons.create(Icons.ZOOM_OUT, 14));
        zoomOutBtn.getStyleClass().add("icon-button");
        zoomOutBtn.setTooltip(new Tooltip("縮小 (Ctrl+-)"));
        zoomOutBtn.setOnAction(e -> { if (onZoomOut != null) onZoomOut.run(); });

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

        HBox zoomGroup = new HBox(2, zoomOutBtn, zoomPercentBtn, zoomInBtn, fitBtn);
        zoomGroup.getStyleClass().add("zoom-group");
        zoomGroup.setAlignment(Pos.CENTER);

        HBox box = new HBox(6, modeGroupBox, gridToggleBtn, createDivider(), zoomGroup, autoFitToggleBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private ScrollPane buildThemePane() {
        HBox row = new HBox(5);
        row.setAlignment(Pos.CENTER_LEFT);
        ToggleGroup tg = new ToggleGroup();
        for (ThemeManager.Theme theme : ThemeManager.Theme.values()) {
            ToggleButton btn = new ToggleButton(theme.getDisplayName());
            btn.setToggleGroup(tg);
            btn.getStyleClass().add("toolbar-toggle");
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.setOnAction(e -> {
                if (syncingTheme) return;
                btn.setSelected(true);
                if (onThemeChanged != null) onThemeChanged.accept(theme);
            });
            themeButtons.put(theme, btn);
            row.getChildren().add(btn);
        }
        themeButtons.get(ThemeManager.Theme.MODERN_DARK).setSelected(true);

        ScrollPane sp = new ScrollPane(row);
        sp.setFitToHeight(true);
        sp.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        sp.getStyleClass().add("ribbon-theme-scroll");
        return sp;
    }

    private HBox buildHelpPane() {
        Button scBtn = createIconTextBtn("ショートカット一覧", Icons.KEYBOARD, "キーボードショートカット一覧を表示");
        scBtn.setOnAction(e -> { if (onShowShortcuts != null) onShowShortcuts.run(); });

        Button aboutBtn = createIconTextBtn("バージョン情報", Icons.INFO, "Pixel Art Generator の情報を表示");
        aboutBtn.setOnAction(e -> { if (onShowAbout != null) onShowAbout.run(); });

        HBox box = new HBox(6, scBtn, aboutBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private Button createIconTextBtn(String text, String iconPath, String tooltip) {
        Button b = new Button(text);
        b.setGraphic(Icons.create(iconPath, 14));
        b.getStyleClass().add("toolbar-button");
        b.setMinWidth(Region.USE_PREF_SIZE);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        return b;
    }

    private ToggleButton createToolToggle(String text, String iconPath, RetouchToolbarView.ToolMode mode, String tooltip) {
        ToggleButton b = new ToggleButton(text);
        b.setGraphic(Icons.create(iconPath, 14));
        b.getStyleClass().add("toolbar-toggle");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> {
            if (syncingTool) return;
            b.setSelected(true);
            if (onToolSelected != null) onToolSelected.accept(mode);
        });
        return b;
    }

    private void addModeButton(HBox container, ToggleGroup group, CanvasView.DisplayMode mode, String text, String tooltip) {
        ToggleButton btn = new ToggleButton(text);
        btn.setToggleGroup(group);
        btn.getStyleClass().add("segment-button");
        btn.setMinWidth(Region.USE_PREF_SIZE);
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

    public void switchTab(RibbonTab tab) {
        for (Map.Entry<RibbonTab, Node> e : tabPanes.entrySet()) {
            boolean vis = (e.getKey() == tab);
            e.getValue().setVisible(vis);
            e.getValue().setManaged(vis);
        }
        ToggleButton tb = tabButtons.get(tab);
        if (tb != null) tb.setSelected(true);
    }

    public void syncSelectedTool(RetouchToolbarView.ToolMode mode) {
        syncingTool = true;
        panBtn.setSelected(mode == RetouchToolbarView.ToolMode.PAN);
        rectSelectBtn.setSelected(mode == RetouchToolbarView.ToolMode.SELECT_RECT);
        wandSelectBtn.setSelected(mode == RetouchToolbarView.ToolMode.MAGIC_WAND);
        cropToolBtn.setSelected(mode == RetouchToolbarView.ToolMode.CROP);
        syncingTool = false;
    }

    public void updateUndoRedoState(boolean canUndo, boolean canRedo) {
        undoBtn.setDisable(!canUndo);
        redoBtn.setDisable(!canRedo);
    }

    public void setDrawColor(Color color) {
        if (color == null) return;
        syncingColor = true;
        colorPicker.setValue(color);
        syncingColor = false;
    }

    public Color getDrawColor() { return colorPicker.getValue(); }

    public void setLayerPixelateSelected(boolean enabled) {
        syncingPixelate = true;
        layerPixelateToggleBtn.setSelected(enabled);
        layerPixelateToggleBtn.setText(enabled ? "Pixel化: ON" : "Pixel化: OFF");
        syncingPixelate = false;
    }

    public boolean isCropActiveLayerOnly() { return cropActiveLayerOnlyCheck.isSelected(); }
    public boolean isCropSnapToPixel() { return cropSnapBtn.isSelected(); }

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
        ToggleButton btn = themeButtons.get(theme);
        if (btn != null) btn.setSelected(true);
        syncingTheme = false;
    }

    // Setters
    public void setOnOpenFile(Runnable r) { this.onOpenFile = r; }
    public void setOnExportPngScaled(IntConsumer c) { this.onExportPngScaled = c; }
    public void setOnExportFormat(Consumer<String> c) { this.onExportFormat = c; }
    public void setOnOpenProject(Runnable r) { this.onOpenProject = r; }
    public void setOnSaveProject(Runnable r) { this.onSaveProject = r; }
    public void setOnOpenBatch(Runnable r) { this.onOpenBatch = r; }
    public void setOnOpenSpriteSheet(Runnable r) { this.onOpenSpriteSheet = r; }
    public void setOnOpenGifExport(Runnable r) { this.onOpenGifExport = r; }
    public void setOnUndo(Runnable r) { this.onUndo = r; }
    public void setOnRedo(Runnable r) { this.onRedo = r; }
    public void setOnPasteClipboard(Runnable r) { this.onPasteClipboard = r; }
    public void setOnCopyClipboard(Runnable r) { this.onCopyClipboard = r; }
    public void setOnColorChanged(Consumer<Color> c) { this.onColorChanged = c; }
    public void setOnLayerPixelateToggled(Consumer<Boolean> c) { this.onLayerPixelateToggled = c; }
    public void setOnToolSelected(Consumer<RetouchToolbarView.ToolMode> c) { this.onToolSelected = c; }
    public void setOnWandToleranceChanged(IntConsumer c) { this.onWandToleranceChanged = c; }
    public void setOnDeleteSelection(Runnable r) { this.onDeleteSelection = r; }
    public void setOnInvertSelection(Runnable r) { this.onInvertSelection = r; }
    public void setOnClearSelection(Runnable r) { this.onClearSelection = r; }
    public void setOnCropAspectChanged(DoubleConsumer c) { this.onCropAspectChanged = c; }
    public void setOnCropSnapChanged(Consumer<Boolean> c) { this.onCropSnapChanged = c; }
    public void setOnApplyCrop(Runnable r) { this.onApplyCrop = r; }
    public void setOnCancelCrop(Runnable r) { this.onCancelCrop = r; }
    public void setOnDisplayModeChanged(Consumer<CanvasView.DisplayMode> c) { this.onDisplayModeChanged = c; }
    public void setOnGridToggled(Consumer<Boolean> c) { this.onGridToggled = c; }
    public void setOnZoomIn(Runnable r) { this.onZoomIn = r; }
    public void setOnZoomOut(Runnable r) { this.onZoomOut = r; }
    public void setOnFitToScreen(Runnable r) { this.onFitToScreen = r; }
    public void setOnAutoFitToggled(Consumer<Boolean> c) { this.onAutoFitToggled = c; }
    public void setOnResetZoom(Runnable r) { this.onResetZoom = r; }
    public void setOnThemeChanged(Consumer<ThemeManager.Theme> c) { this.onThemeChanged = c; }
    public void setOnShowShortcuts(Runnable r) { this.onShowShortcuts = r; }
    public void setOnShowAbout(Runnable r) { this.onShowAbout = r; }
}
