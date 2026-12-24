package com.pixelart.ui;

import com.pixelart.model.GuideConfig;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import java.io.File;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * 上部統合リボンUI（全11タブ）：
 * ファイル / 編集 / 選択 / 切り抜き / 変形・整列 / エフェクト / カラー / ガイド / 表示 / テーマ / ヘルプ。
 * 下段バーの一番左には「移動」ボタンを常時固定表示します。
 */
public class RibbonBarView extends VBox {

    public enum RibbonTab {
        FILE("ファイル", Icons.FILE),
        EDIT("編集", Icons.SLIDERS),
        SELECT("選択", Icons.SELECT_RECT),
        CROP("切り抜き", Icons.CROP),
        TRANSFORM("変形・整列", Icons.MOVE_LAYER),
        EFFECT("エフェクト", Icons.SPARKLES),
        COLOR("カラー", Icons.COLOR_DROP),
        GUIDE("ガイド", Icons.RULER),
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

    // 常時固定「移動」＆ツールトグル
    private final ToggleButton panBtn;
    private final ToggleButton rectSelectBtn;
    private final ToggleButton lassoSelectBtn;
    private final ToggleButton wandSelectBtn;
    private final ToggleButton colorSelectBtn;
    private final ToggleButton cropToolBtn;
    private final ToggleButton moveLayerBtn;

    // 状態同期コントロール
    private final MenuButton recentFilesMenu;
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

    // ガイド設定参照
    private final GuideConfig guideConfig;

    private boolean syncingTool = false;
    private boolean syncingColor = false;
    private boolean syncingPixelate = false;
    private boolean syncingAutoFit = false;
    private boolean syncingTheme = false;

    // コールバック群
    private Runnable onOpenFile;
    private Consumer<File> onOpenRecentFile;
    private IntConsumer onExportPngScaled;
    private Consumer<String> onExportFormat;
    private Runnable onExportSequencePng;
    private Runnable onExportFramedPng;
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
    private Consumer<Boolean> onExtractSelectionToLayer; // true=cut, false=copy
    private Runnable onDeleteSelection;
    private Runnable onInvertSelection;
    private Runnable onClearSelection;

    private DoubleConsumer onCropAspectChanged;
    private Consumer<Boolean> onCropSnapChanged;
    private Runnable onApplyCrop;
    private Runnable onCancelCrop;

    private BiConsumer<Integer, Integer> onNudgeLayer;
    private Consumer<String> onAlignLayer;
    private Consumer<Boolean> onRotateLayer90;
    private Consumer<Boolean> onFlipLayer;

    private Consumer<String> onApplyEffect;
    private TriColorConsumer onReplaceColor;
    private Runnable onExtractPalette;
    private BiConsumer<Color, Color> onApplyGradientMap;

    private Runnable onGuideConfigChanged;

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

    @FunctionalInterface
    public interface TriColorConsumer {
        void accept(Color target, Color replacement, int tolerance);
    }

    public RibbonBarView(GuideConfig guideConfig) {
        this.guideConfig = guideConfig;
        getStyleClass().add("ribbon-bar");

        // === 上段：タブ行 ===
        HBox tabRow = new HBox(2);
        tabRow.setPadding(new Insets(4, 8, 0, 8));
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

        recentFilesMenu = new MenuButton("最近");
        recentFilesMenu.setGraphic(Icons.create(Icons.CLOCK, 13));
        recentFilesMenu.getStyleClass().add("toolbar-button");
        recentFilesMenu.setMinWidth(Region.USE_PREF_SIZE);
        recentFilesMenu.setTooltip(new Tooltip("最近使ったファイルを開く"));
        updateRecentFiles(List.of());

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

        rectSelectBtn = createToolToggle("矩形", Icons.SELECT_RECT, RetouchToolbarView.ToolMode.SELECT_RECT, "矩形選択 (M)");
        lassoSelectBtn = createToolToggle("なげなわ", Icons.LASSO, RetouchToolbarView.ToolMode.LASSO_SELECT, "フリーハンドなげなわ選択");
        wandSelectBtn = createToolToggle("自動選択", Icons.MAGIC_WAND, RetouchToolbarView.ToolMode.MAGIC_WAND, "マジックワンド自動選択 (W)");
        colorSelectBtn = createToolToggle("色域", Icons.COLOR_DROP, RetouchToolbarView.ToolMode.COLOR_SELECT, "画面全体の近似色を一括選択");
        cropToolBtn = createToolToggle("切り抜き", Icons.CROP, RetouchToolbarView.ToolMode.CROP, "クロップ / 切り抜き (C)");
        moveLayerBtn = createToolToggle("レイヤー移動", Icons.MOVE_LAYER, RetouchToolbarView.ToolMode.MOVE_LAYER, "選択レイヤーをドラッグで移動 (L)");

        cropActiveLayerOnlyCheck = new CheckBox("選択レイヤーのみ");
        cropActiveLayerOnlyCheck.setTooltip(new Tooltip("ONにすると他のレイヤーやキャンバスサイズは変えず、選択中のレイヤーだけ切り抜きます"));

        ToggleGroup cropModeGroup = new ToggleGroup();
        cropSnapBtn = new ToggleButton("ドット吸着");
        cropSnapBtn.setToggleGroup(cropModeGroup);
        cropSnapBtn.setSelected(true);
        cropSnapBtn.getStyleClass().add("segment-button");
        cropSnapBtn.setMinWidth(Region.USE_PREF_SIZE);
        cropSnapBtn.setOnAction(e -> { cropSnapBtn.setSelected(true); if (onCropSnapChanged != null) onCropSnapChanged.accept(true); });

        cropFreeNonPixelBtn = new ToggleButton("自由 (非Pixel)");
        cropFreeNonPixelBtn.setToggleGroup(cropModeGroup);
        cropFreeNonPixelBtn.getStyleClass().add("segment-button");
        cropFreeNonPixelBtn.setMinWidth(Region.USE_PREF_SIZE);
        cropFreeNonPixelBtn.setOnAction(e -> { cropFreeNonPixelBtn.setSelected(true); if (onCropSnapChanged != null) onCropSnapChanged.accept(false); });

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
        autoFitToggleBtn.setOnAction(e -> {
            if (syncingAutoFit) return;
            if (onAutoFitToggled != null) onAutoFitToggled.accept(autoFitToggleBtn.isSelected());
        });

        // 各タブを構築
        tabPanes.put(RibbonTab.FILE, wrapHorizontalScroll(buildFilePane()));
        tabPanes.put(RibbonTab.EDIT, wrapHorizontalScroll(buildEditPane()));
        tabPanes.put(RibbonTab.SELECT, wrapHorizontalScroll(buildSelectPane()));
        tabPanes.put(RibbonTab.CROP, wrapHorizontalScroll(buildCropPane()));
        tabPanes.put(RibbonTab.TRANSFORM, wrapHorizontalScroll(buildTransformPane()));
        tabPanes.put(RibbonTab.EFFECT, wrapHorizontalScroll(buildEffectPane()));
        tabPanes.put(RibbonTab.COLOR, wrapHorizontalScroll(buildColorPane()));
        tabPanes.put(RibbonTab.GUIDE, wrapHorizontalScroll(buildGuidePane()));
        tabPanes.put(RibbonTab.VIEW, wrapHorizontalScroll(buildViewPane()));
        tabPanes.put(RibbonTab.THEME, wrapHorizontalScroll(buildThemePane()));
        tabPanes.put(RibbonTab.HELP, wrapHorizontalScroll(buildHelpPane()));

        StackPane dynamicContainer = new StackPane();
        dynamicContainer.setAlignment(Pos.CENTER_LEFT);
        dynamicContainer.setMinWidth(0);
        HBox.setHgrow(dynamicContainer, Priority.ALWAYS);
        dynamicContainer.getChildren().addAll(tabPanes.values());

        HBox contentRow = new HBox(8, panBtn, createDivider(), dynamicContainer);
        contentRow.setPadding(new Insets(5, 10, 5, 10));
        contentRow.setAlignment(Pos.CENTER_LEFT);
        contentRow.getStyleClass().addAll("top-toolbar", "ribbon-content-bar");

        getChildren().addAll(tabRow, contentRow);

        tabButtons.get(RibbonTab.FILE).setSelected(true);
        switchTab(RibbonTab.FILE);
    }

    private ScrollPane wrapHorizontalScroll(Node content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToHeight(true);
        sp.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        sp.getStyleClass().add("ribbon-theme-scroll");
        return sp;
    }

    private HBox buildFilePane() {
        Button openBtn = createIconTextBtn("開く", Icons.FOLDER_OPEN, "画像 / GIFを開く (Ctrl+O)");
        openBtn.setOnAction(e -> { if (onOpenFile != null) onOpenFile.run(); });

        SplitMenuButton saveBtn = new SplitMenuButton();
        saveBtn.setText("保存");
        saveBtn.setGraphic(Icons.create(Icons.DOWNLOAD, 14));
        saveBtn.getStyleClass().add("primary-split-button");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setTooltip(new Tooltip("PNG保存 (Ctrl+S) / 右矢印で拡大保存・JPG・BMP・ICO・連番PNG・フレーム付PNG"));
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
        MenuItem saveIco = new MenuItem("Windows アイコン (.ico)");
        saveIco.setOnAction(e -> { if (onExportFormat != null) onExportFormat.accept("ICO"); });
        MenuItem saveSeq = new MenuItem("全レイヤーを連番PNG一括書き出し...");
        saveSeq.setOnAction(e -> { if (onExportSequencePng != null) onExportSequencePng.run(); });
        MenuItem saveFramed = new MenuItem("SNS向けフレーム・余白付きPNG保存...");
        saveFramed.setOnAction(e -> { if (onExportFramedPng != null) onExportFramedPng.run(); });
        saveBtn.getItems().addAll(
            save1x, save4x, save8x, save16x, save32x,
            new SeparatorMenuItem(), saveJpg, saveBmp, saveIco,
            new SeparatorMenuItem(), saveSeq, saveFramed
        );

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

        HBox box = new HBox(6, openBtn, recentFilesMenu, saveBtn, createDivider(), openProjBtn, saveProjBtn, createDivider(), batchBtn, spriteBtn, gifBtn);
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
        tolSlider.setPrefWidth(72);
        Label tolVal = new Label("25%");
        tolVal.getStyleClass().add("field-label");
        tolVal.setMinWidth(32);
        tolSlider.valueProperty().addListener((o, ov, nv) -> {
            int iv = (int) Math.round(nv.doubleValue());
            tolVal.setText(iv + "%");
            if (onWandToleranceChanged != null) onWandToleranceChanged.accept(iv);
        });

        Button dupLayerBtn = createIconTextBtn("レイヤー複製", Icons.COPY, "選択範囲を新規レイヤーへ複製");
        dupLayerBtn.setOnAction(e -> { if (onExtractSelectionToLayer != null) onExtractSelectionToLayer.accept(false); });

        Button cutLayerBtn = createIconTextBtn("レイヤー切取", Icons.SCISSORS, "選択範囲を切り取って新規レイヤーへ移動");
        cutLayerBtn.setOnAction(e -> { if (onExtractSelectionToLayer != null) onExtractSelectionToLayer.accept(true); });

        Button delSelBtn = createIconTextBtn("透過削除", Icons.TRASH, "選択範囲を透過削除 (Delete)");
        delSelBtn.getStyleClass().setAll("primary-button");
        delSelBtn.setStyle("-fx-padding: 0 10; -fx-min-height: 30; -fx-pref-height: 30;");
        delSelBtn.setOnAction(e -> { if (onDeleteSelection != null) onDeleteSelection.run(); });

        Button invSelBtn = createIconTextBtn("反転", Icons.INVERT, "選択範囲を反転");
        invSelBtn.setOnAction(e -> { if (onInvertSelection != null) onInvertSelection.run(); });

        Button clrSelBtn = createIconTextBtn("解除", Icons.CLOSE, "選択範囲を解除 (Esc)");
        clrSelBtn.setOnAction(e -> { if (onClearSelection != null) onClearSelection.run(); });

        HBox box = new HBox(5, rectSelectBtn, lassoSelectBtn, wandSelectBtn, colorSelectBtn, createDivider(), tolLbl, tolSlider, tolVal, createDivider(), dupLayerBtn, cutLayerBtn, delSelBtn, invSelBtn, clrSelBtn);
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

    private HBox buildTransformPane() {
        Button nLeft = createSmallTextBtn("◀", "選択レイヤーを左へ移動", () -> { if (onNudgeLayer != null) onNudgeLayer.accept(-1, 0); });
        Button nUp = createSmallTextBtn("▲", "選択レイヤーを上へ移動", () -> { if (onNudgeLayer != null) onNudgeLayer.accept(0, -1); });
        Button nDown = createSmallTextBtn("▼", "選択レイヤーを下へ移動", () -> { if (onNudgeLayer != null) onNudgeLayer.accept(0, 1); });
        Button nRight = createSmallTextBtn("▶", "選択レイヤーを右へ移動", () -> { if (onNudgeLayer != null) onNudgeLayer.accept(1, 0); });

        Button alLeft = createSmallTextBtn("左端", "左端に揃える", () -> { if (onAlignLayer != null) onAlignLayer.accept("LEFT"); });
        Button alCenterH = createIconTextBtn("左右中央", Icons.ALIGN_CENTER, "水平中央に揃える");
        alCenterH.setOnAction(e -> { if (onAlignLayer != null) onAlignLayer.accept("CENTER_H"); });
        Button alRight = createSmallTextBtn("右端", "右端に揃える", () -> { if (onAlignLayer != null) onAlignLayer.accept("RIGHT"); });
        Button alTop = createSmallTextBtn("上端", "上端に揃える", () -> { if (onAlignLayer != null) onAlignLayer.accept("TOP"); });
        Button alCenterV = createSmallTextBtn("上下中央", "垂直中央に揃える", () -> { if (onAlignLayer != null) onAlignLayer.accept("CENTER_V"); });
        Button alBottom = createSmallTextBtn("下端", "下端に揃える", () -> { if (onAlignLayer != null) onAlignLayer.accept("BOTTOM"); });

        Button rotL = createIconTextBtn("左90°", Icons.ROTATE_LEFT, "選択レイヤーを左に90°回転");
        rotL.setOnAction(e -> { if (onRotateLayer90 != null) onRotateLayer90.accept(false); });
        Button rotR = createIconTextBtn("右90°", Icons.ROTATE_RIGHT, "選択レイヤーを右に90°回転");
        rotR.setOnAction(e -> { if (onRotateLayer90 != null) onRotateLayer90.accept(true); });
        Button flipH = createIconTextBtn("左右反転", Icons.FLIP_H, "選択レイヤーを左右反転");
        flipH.setOnAction(e -> { if (onFlipLayer != null) onFlipLayer.accept(true); });
        Button flipV = createIconTextBtn("上下反転", Icons.FLIP_V, "選択レイヤーを上下反転");
        flipV.setOnAction(e -> { if (onFlipLayer != null) onFlipLayer.accept(false); });

        HBox box = new HBox(5, moveLayerBtn, createDivider(), nLeft, nUp, nDown, nRight, createDivider(),
            alLeft, alCenterH, alRight, alTop, alCenterV, alBottom, createDivider(), rotL, rotR, flipH, flipV);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildEffectPane() {
        Button crtBtn = createEffectBtn("CRT走査線", "CRT", "レトロCRT風の走査線を追加");
        Button bloomBtn = createEffectBtn("ブルーム発光", "BLOOM", "明るい部分をふんわり発光");
        Button grainBtn = createEffectBtn("グレイン", "GRAIN", "フィルム風の粒子ノイズを追加");
        Button chromaBtn = createEffectBtn("色収差", "CHROMA", "RGBズレによるレトロ色収差");
        Button glowBtn = createEffectBtn("境界グロー", "GLOW", "現在の描画色で透過境界をネオン発光");
        Button paperBtn = createEffectBtn("紙質感", "PAPER", "ヴィンテージペーパー風の質感を追加");
        Button shadowBtn = createEffectBtn("ドロップシャドウ", "SHADOW", "透過パーツの後ろに立体的な影を追加");

        HBox box = new HBox(6, crtBtn, bloomBtn, grainBtn, chromaBtn, glowBtn, paperBtn, shadowBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private Button createEffectBtn(String label, String code, String tooltip) {
        Button b = createIconTextBtn(label, Icons.SPARKLES, tooltip + "（選択中レイヤーに適用）");
        b.setOnAction(e -> { if (onApplyEffect != null) onApplyEffect.accept(code); });
        return b;
    }

    private HBox buildColorPane() {
        Label fromLbl = new Label("対象色:");
        fromLbl.getStyleClass().add("field-label");
        fromLbl.setMinWidth(Region.USE_PREF_SIZE);
        ColorPicker fromPicker = new ColorPicker(Color.WHITE);
        fromPicker.getStyleClass().add("compact-color-picker");
        fromPicker.setPrefSize(40, 28);

        Label toLbl = new Label("→ 新色:");
        toLbl.getStyleClass().add("field-label");
        toLbl.setMinWidth(Region.USE_PREF_SIZE);
        ColorPicker toPicker = new ColorPicker(Color.web("#38BDF8"));
        toPicker.getStyleClass().add("compact-color-picker");
        toPicker.setPrefSize(40, 28);

        Slider tolSlider = new Slider(0, 80, 18);
        tolSlider.setPrefWidth(64);
        tolSlider.setTooltip(new Tooltip("色置換の許容度"));

        Button replaceBtn = createIconTextBtn("色置換", Icons.COLOR_DROP, "選択レイヤーの指定色を新色へ一括置換");
        replaceBtn.setOnAction(e -> {
            if (onReplaceColor != null) {
                onReplaceColor.accept(fromPicker.getValue(), toPicker.getValue(), (int) Math.round(tolSlider.getValue()));
            }
        });

        Button extractPalBtn = createIconTextBtn("パレット自動抽出", Icons.PALETTE, "現在の画像から代表色16色を抽出してカスタムパレットへ登録");
        extractPalBtn.setOnAction(e -> { if (onExtractPalette != null) onExtractPalette.run(); });

        Label gmLbl = new Label("グラデマップ:");
        gmLbl.getStyleClass().add("field-label");
        gmLbl.setMinWidth(Region.USE_PREF_SIZE);
        ColorPicker darkPicker = new ColorPicker(Color.web("#1D2B53"));
        darkPicker.getStyleClass().add("compact-color-picker");
        darkPicker.setPrefSize(36, 28);
        ColorPicker lightPicker = new ColorPicker(Color.web("#FFEC27"));
        lightPicker.getStyleClass().add("compact-color-picker");
        lightPicker.setPrefSize(36, 28);
        Button gmBtn = createIconTextBtn("適用", Icons.GRADIENT, "暗部〜明部を2色グラデーションへ変換");
        gmBtn.setOnAction(e -> {
            if (onApplyGradientMap != null) onApplyGradientMap.accept(darkPicker.getValue(), lightPicker.getValue());
        });

        HBox box = new HBox(6, fromLbl, fromPicker, toLbl, toPicker, tolSlider, replaceBtn, createDivider(), extractPalBtn, createDivider(), gmLbl, darkPicker, lightPicker, gmBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox buildGuidePane() {
        ToggleButton rulerBtn = createGuideToggle("定規", Icons.RULER, guideConfig.isShowRuler(), v -> guideConfig.setShowRuler(v), "上辺・左辺にルーラーを表示");
        ToggleButton cGridBtn = createGuideToggle("カスタムグリッド", Icons.GRID, guideConfig.isShowCustomGrid(), v -> guideConfig.setShowCustomGrid(v), "指定間隔の方眼グリッドを表示");

        ComboBox<Integer> gridSizeCombo = new ComboBox<>();
        gridSizeCombo.getItems().addAll(4, 8, 16, 24, 32, 48, 64, 128);
        gridSizeCombo.setValue(guideConfig.getCustomGridSize());
        gridSizeCombo.setPrefWidth(72);
        gridSizeCombo.setTooltip(new Tooltip("カスタムグリッド間隔 (px)"));
        gridSizeCombo.setOnAction(e -> {
            if (gridSizeCombo.getValue() != null) {
                guideConfig.setCustomGridSize(gridSizeCombo.getValue());
                if (onGuideConfigChanged != null) onGuideConfigChanged.run();
            }
        });

        ToggleButton centerBtn = createGuideToggle("中央線", Icons.ALIGN_CENTER, guideConfig.isShowCenterLines(), v -> guideConfig.setShowCenterLines(v), "キャンバス中央の十字ガイドを表示");
        ToggleButton thirdsBtn = createGuideToggle("三分割線", Icons.SPRITE, guideConfig.isShowRuleOfThirds(), v -> guideConfig.setShowRuleOfThirds(v), "構図用の三分割ガイドを表示");
        ToggleButton onionBtn = createGuideToggle("オニオンスキン", Icons.ONION, guideConfig.isShowOnionSkin(), v -> guideConfig.setShowOnionSkin(v), "直前のレイヤー/フレームを半透明で透かし表示");
        ToggleButton tileBtn = createGuideToggle("3×3タイル", Icons.TILES, guideConfig.isShowTilePreview(), v -> guideConfig.setShowTilePreview(v), "シームレス確認用の3×3タイル表示＆端回り込み描画");
        ToggleButton navBtn = createGuideToggle("ナビゲーター", Icons.NAVIGATOR, guideConfig.isShowNavigator(), v -> guideConfig.setShowNavigator(v), "右下に全体小窓プレビューを表示");

        HBox box = new HBox(6, rulerBtn, createDivider(), cGridBtn, gridSizeCombo, centerBtn, thirdsBtn, createDivider(), onionBtn, tileBtn, navBtn);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private ToggleButton createGuideToggle(String label, String iconPath, boolean initial, Consumer<Boolean> setter, String tooltip) {
        ToggleButton tb = new ToggleButton(label);
        tb.setGraphic(Icons.create(iconPath, 13));
        tb.setSelected(initial);
        tb.getStyleClass().add("toolbar-toggle");
        tb.setMinWidth(Region.USE_PREF_SIZE);
        tb.setTooltip(new Tooltip(tooltip));
        tb.setOnAction(e -> {
            setter.accept(tb.isSelected());
            if (onGuideConfigChanged != null) onGuideConfigChanged.run();
        });
        return tb;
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

    private HBox buildThemePane() {
        HBox row = new HBox(5);
        row.setAlignment(Pos.CENTER_LEFT);
        ToggleGroup tg = new ToggleGroup();
        for (ThemeManager.Theme theme : ThemeManager.Theme.values()) {
            String[] swatchColors = getThemePreviewColors(theme);
            Rectangle c1 = new Rectangle(9, 12, Color.web(swatchColors[0]));
            Rectangle c2 = new Rectangle(9, 12, Color.web(swatchColors[1]));
            c1.setStroke(Color.rgb(128, 128, 128, 0.55));
            c2.setStroke(Color.rgb(128, 128, 128, 0.55));
            HBox chip = new HBox(1, c1, c2);
            chip.setAlignment(Pos.CENTER);

            ToggleButton btn = new ToggleButton(theme.getDisplayName());
            btn.setGraphic(chip);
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
        return row;
    }

    private static String[] getThemePreviewColors(ThemeManager.Theme t) {
        return switch (t) {
            case MODERN_DARK -> new String[]{"#1E222D", "#38BDF8"};
            case MODERN_LIGHT -> new String[]{"#F4F6FA", "#2563EB"};
            case SNES_SUPER -> new String[]{"#D8D6E4", "#6B4EE6"};
            case PICO8_FANTASY -> new String[]{"#1D2B53", "#FF004D"};
            case GAME_BOY -> new String[]{"#8BAC0F", "#0F380F"};
            case NES_FAMICOM -> new String[]{"#F4EFE6", "#9A1B2E"};
            case PC98_GREEN -> new String[]{"#0B1610", "#33FF77"};
            case AMBER_CRT -> new String[]{"#161006", "#FFB000"};
            case WIN95_CLASSIC -> new String[]{"#C0C0C0", "#000080"};
            case CYBERPUNK -> new String[]{"#0D0A1A", "#FF2A85"};
        };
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

    public void updateRecentFiles(List<File> files) {
        recentFilesMenu.getItems().clear();
        if (files == null || files.isEmpty()) {
            MenuItem empty = new MenuItem("(履歴なし)");
            empty.setDisable(true);
            recentFilesMenu.getItems().add(empty);
            return;
        }
        for (File f : files) {
            MenuItem item = new MenuItem(f.getName());
            item.setOnAction(e -> { if (onOpenRecentFile != null) onOpenRecentFile.accept(f); });
            recentFilesMenu.getItems().add(item);
        }
    }

    private Button createIconTextBtn(String text, String iconPath, String tooltip) {
        Button b = new Button(text);
        b.setGraphic(Icons.create(iconPath, 14));
        b.getStyleClass().add("toolbar-button");
        b.setMinWidth(Region.USE_PREF_SIZE);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        return b;
    }

    private Button createSmallTextBtn(String text, String tooltip, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("toolbar-button");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setStyle("-fx-padding: 0 7;");
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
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
        lassoSelectBtn.setSelected(mode == RetouchToolbarView.ToolMode.LASSO_SELECT);
        wandSelectBtn.setSelected(mode == RetouchToolbarView.ToolMode.MAGIC_WAND);
        colorSelectBtn.setSelected(mode == RetouchToolbarView.ToolMode.COLOR_SELECT);
        cropToolBtn.setSelected(mode == RetouchToolbarView.ToolMode.CROP);
        moveLayerBtn.setSelected(mode == RetouchToolbarView.ToolMode.MOVE_LAYER);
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
    public void setOnOpenRecentFile(Consumer<File> c) { this.onOpenRecentFile = c; }
    public void setOnExportPngScaled(IntConsumer c) { this.onExportPngScaled = c; }
    public void setOnExportFormat(Consumer<String> c) { this.onExportFormat = c; }
    public void setOnExportSequencePng(Runnable r) { this.onExportSequencePng = r; }
    public void setOnExportFramedPng(Runnable r) { this.onExportFramedPng = r; }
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
    public void setOnExtractSelectionToLayer(Consumer<Boolean> c) { this.onExtractSelectionToLayer = c; }
    public void setOnDeleteSelection(Runnable r) { this.onDeleteSelection = r; }
    public void setOnInvertSelection(Runnable r) { this.onInvertSelection = r; }
    public void setOnClearSelection(Runnable r) { this.onClearSelection = r; }
    public void setOnCropAspectChanged(DoubleConsumer c) { this.onCropAspectChanged = c; }
    public void setOnCropSnapChanged(Consumer<Boolean> c) { this.onCropSnapChanged = c; }
    public void setOnApplyCrop(Runnable r) { this.onApplyCrop = r; }
    public void setOnCancelCrop(Runnable r) { this.onCancelCrop = r; }
    public void setOnNudgeLayer(BiConsumer<Integer, Integer> c) { this.onNudgeLayer = c; }
    public void setOnAlignLayer(Consumer<String> c) { this.onAlignLayer = c; }
    public void setOnRotateLayer90(Consumer<Boolean> c) { this.onRotateLayer90 = c; }
    public void setOnFlipLayer(Consumer<Boolean> c) { this.onFlipLayer = c; }
    public void setOnApplyEffect(Consumer<String> c) { this.onApplyEffect = c; }
    public void setOnReplaceColor(TriColorConsumer c) { this.onReplaceColor = c; }
    public void setOnExtractPalette(Runnable r) { this.onExtractPalette = r; }
    public void setOnApplyGradientMap(BiConsumer<Color, Color> c) { this.onApplyGradientMap = c; }
    public void setOnGuideConfigChanged(Runnable r) { this.onGuideConfigChanged = r; }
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
