package com.pixelart.ui;

import com.pixelart.model.*;
import com.pixelart.processor.AnimatedGifReader;
import com.pixelart.processor.IcoWriter;
import com.pixelart.processor.ImageEditProcessor;
import com.pixelart.processor.PixelConverter;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.prefs.Preferences;

public class MainView extends BorderPane {

    private static final String PREF_KEY_LAST_FILE = "last_opened_file_path";
    private static final String PREF_KEY_LAST_DIR = "last_directory_path";
    private static final String PREF_KEY_THEME = "selected_theme";
    private static final String PREF_KEY_AUTO_FIT = "auto_fit_enabled";
    private static final String PREF_KEY_RECENT_FILES = "recent_files_list";

    private final Stage primaryStage;
    private final DocumentModel documentModel;
    private final ImageEditConfig editConfig;
    private final PixelConfig pixelConfig;
    private final GuideConfig guideConfig;
    private final BrushSettings penBrushSettings;
    private final BrushSettings eraserBrushSettings;
    private final LayerManager layerManager;
    private final ThemeManager themeManager;
    private final java.util.List<File> recentFiles = new java.util.ArrayList<>();

    private File currentImageFile;
    private File lastDirectory;
    private final Preferences prefs;

    private RibbonBarView ribbonBarView;
    private CanvasView canvasView;
    private InspectorView inspectorView;
    private StatusBarView statusBarView;

    private RetouchToolbarView.ToolMode activeTool = RetouchToolbarView.ToolMode.PAN;

    // ステージ別キャッシュ（不要な再計算を徹底排除して軽快動作を維持）
    private volatile BufferedImage cachedCompositeDoc;
    private volatile BufferedImage cachedEditedDoc;
    private volatile boolean dirtyComposite = true;
    private volatile boolean dirtyEdit = true;

    private final PauseTransition debounceTimer;
    private final ExecutorService renderExecutor;
    private final AtomicLong renderGeneration = new AtomicLong(0);

    public MainView(Stage primaryStage, ThemeManager themeManager) {
        this.primaryStage = primaryStage;
        this.themeManager = themeManager;
        this.documentModel = new DocumentModel();
        this.editConfig = new ImageEditConfig();
        this.pixelConfig = new PixelConfig();
        this.guideConfig = new GuideConfig();
        this.penBrushSettings = new BrushSettings();
        this.eraserBrushSettings = new BrushSettings();
        this.eraserBrushSettings.setSize(8);
        this.layerManager = new LayerManager();
        this.prefs = Preferences.userNodeForPackage(MainView.class);

        this.renderExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "studio-render-worker");
            t.setDaemon(true);
            return t;
        });

        this.debounceTimer = new PauseTransition(Duration.millis(50));
        this.debounceTimer.setOnFinished(e -> runRenderPipeline(false));

        initUI();
        initDragAndDrop();
        initKeyboardShortcuts();
        loadLastPreferences();
    }

    private void initUI() {
        // --- 1. 上部 統合リボンタブUI（左端「移動」常時固定・左ツールバー廃止） ---
        ribbonBarView = new RibbonBarView(guideConfig);
        ribbonBarView.setOnOpenFile(this::openFileChooser);
        ribbonBarView.setOnOpenRecentFile(this::loadImageFile);
        ribbonBarView.setOnExportPngScaled(this::exportPng);
        ribbonBarView.setOnExportFormat(this::exportOtherFormat);
        ribbonBarView.setOnExportSequencePng(this::exportSequencePng);
        ribbonBarView.setOnExportFramedPng(this::exportFramedPng);
        ribbonBarView.setOnOpenProject(this::openProjectFile);
        ribbonBarView.setOnSaveProject(this::saveProjectFile);
        ribbonBarView.setOnOpenBatch(this::openBatchDialog);
        ribbonBarView.setOnOpenSpriteSheet(this::openSpriteSheetDialog);
        ribbonBarView.setOnOpenGifExport(this::openGifExportDialog);

        ribbonBarView.setOnUndo(this::performUndo);
        ribbonBarView.setOnRedo(this::performRedo);
        ribbonBarView.setOnPasteClipboard(this::pasteImageFromClipboard);
        ribbonBarView.setOnCopyClipboard(this::copyImageToClipboard);
        ribbonBarView.setOnColorChanged(this::setDrawColor);
        ribbonBarView.setOnLayerPixelateToggled(this::setActiveLayerPixelateEnabled);

        ribbonBarView.setOnToolSelected(this::setActiveTool);
        ribbonBarView.setOnWandToleranceChanged(t -> canvasView.setWandTolerance(t));
        ribbonBarView.setOnExtractSelectionToLayer(cut -> {
            if (documentModel.extractSelectionToNewLayer(cut)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncActiveLayerUI();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus(cut ? "選択範囲を新規レイヤーへ切り取りました" : "選択範囲を新規レイヤーへ複製しました");
            } else {
                statusBarView.setStatus("選択範囲がありません（またはレイヤーがロック中です）");
            }
        });
        ribbonBarView.setOnDeleteSelection(this::deleteSelection);
        ribbonBarView.setOnInvertSelection(this::invertSelection);
        ribbonBarView.setOnClearSelection(this::clearSelection);

        ribbonBarView.setOnCropAspectChanged(r -> canvasView.setCropAspectRatio(r));
        ribbonBarView.setOnCropSnapChanged(snap -> canvasView.setCropSnapToPixel(snap));
        ribbonBarView.setOnApplyCrop(this::applyPendingCrop);
        ribbonBarView.setOnCancelCrop(() -> {
            canvasView.clearPendingCropRect();
            statusBarView.setStatus("切り抜きをキャンセルしました");
        });

        ribbonBarView.setOnNudgeLayer((dx, dy) -> {
            ImageLayer active = documentModel.getActiveLayer();
            int step = (active != null && active.isPixelateEnabled()) ? Math.max(1, active.getPixelConfig().getBlockSize()) : 1;
            if (documentModel.moveActiveLayer(dx * step, dy * step, true)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus(String.format("レイヤーを (%+d, %+d) 移動しました", dx * step, dy * step));
            }
        });
        ribbonBarView.setOnAlignLayer(align -> {
            if (documentModel.alignActiveLayer(align)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus("レイヤーを整列しました");
            }
        });
        ribbonBarView.setOnRotateLayer90(cw -> {
            if (documentModel.rotateActiveLayer90(cw)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus(cw ? "選択レイヤーを右90°回転しました" : "選択レイヤーを左90°回転しました");
            }
        });
        ribbonBarView.setOnFlipLayer(horiz -> {
            if (documentModel.flipActiveLayer(horiz)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus(horiz ? "選択レイヤーを左右反転しました" : "選択レイヤーを上下反転しました");
            }
        });

        ribbonBarView.setOnReplaceColor(this::replaceColorOnActiveLayer);
        ribbonBarView.setOnExtractPalette(this::extractPaletteFromCurrentImage);
        ribbonBarView.setOnApplyGradientMap(this::applyGradientMapToActiveLayer);
        ribbonBarView.setOnGuideConfigChanged(() -> canvasView.redraw());

        ribbonBarView.setOnDisplayModeChanged(this::setDisplayMode);
        ribbonBarView.setOnGridToggled(this::setGridVisible);
        ribbonBarView.setOnZoomIn(() -> canvasView.zoomIn());
        ribbonBarView.setOnZoomOut(() -> canvasView.zoomOut());
        ribbonBarView.setOnFitToScreen(() -> { canvasView.fitToScreen(); statusBarView.setStatus("画面全体にフィットさせました"); });
        ribbonBarView.setOnAutoFitToggled(this::setAutoFitEnabled);
        ribbonBarView.setOnResetZoom(() -> { canvasView.resetView(); statusBarView.setStatus("ズーム倍率を 100% (1:1) にリセットしました"); });
        ribbonBarView.setOnThemeChanged(this::applyTheme);
        ribbonBarView.setOnShowShortcuts(this::showShortcutsDialog);
        ribbonBarView.setOnShowAbout(this::showAboutDialog);

        setTop(ribbonBarView);

        // --- 2. 中央キャンバス（左バー・直上オプションバー廃止で広々表示） ---
        canvasView = new CanvasView(layerManager, documentModel);
        canvasView.setGuideConfig(guideConfig);
        canvasView.setBrushSettings(penBrushSettings, eraserBrushSettings);
        canvasView.setDrawColor(ribbonBarView.getDrawColor());
        canvasView.setOnOpenFileRequest(this::openFileChooser);
        canvasView.setZoomChangeListener(scale -> {
            statusBarView.setZoom(scale);
            ribbonBarView.setZoomScale(scale);
        });
        canvasView.setAutoFitChangeListener(enabled -> {
            ribbonBarView.setAutoFitSelected(enabled);
            prefs.putBoolean(PREF_KEY_AUTO_FIT, enabled);
            if (!enabled) {
                statusBarView.setStatus("手動で拡大/移動したため、自動フィットを OFF にしました");
            }
        });
        canvasView.setHoverPixelListener((x, y, argb) -> statusBarView.setCursorInfo(x, y, argb));
        canvasView.setOnRetouchChanged(this::syncHistoryAndUndoUI);
        canvasView.setOnDocumentMutated(() -> {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            scheduleRender();
        });
        canvasView.setOnColorPicked(color -> {
            setDrawColor(color);
            if (inspectorView != null && inspectorView.getPenPanel().isEyedropperAutoReturn()) {
                setActiveTool(RetouchToolbarView.ToolMode.PEN);
            }
            String hex = String.format("#%02X%02X%02X",
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255));
            statusBarView.setStatus("スポイトで色を取得: " + hex);
        });
        canvasView.setOnTextPlacementRequested((x, y) -> openTextStampDialog(null));
        canvasView.setOnStampPlaced(this::placeTextStamp);

        setCenter(canvasView);

        // --- 3. 右 5タブ統合インスペクター ---
        inspectorView = new InspectorView(documentModel, editConfig, pixelConfig, penBrushSettings, eraserBrushSettings);

        inspectorView.getImageEditPanel().setOnEditChanged(() -> {
            dirtyEdit = true;
            scheduleRender();
        });
        inspectorView.getImageEditPanel().setOnResizeDialogRequest(this::openResizeDialog);

        inspectorView.getPixelControlPanel().setOnConfigChangedListener(() -> {
            inspectorView.getLayerPanel().refresh();
            scheduleRender();
        });
        inspectorView.getPixelControlPanel().setOnLayerPixelateToggled(this::setActiveLayerPixelateEnabled);
        inspectorView.getPixelControlPanel().setOnApplyToAllLayers(() -> {
            ImageLayer active = documentModel.getActiveLayer();
            if (active == null) return;
            documentModel.copyPixelConfigToAllLayers(active.getPixelConfig(), active.isPixelateEnabled());
            inspectorView.getLayerPanel().refresh();
            dirtyComposite = true;
            scheduleRender();
            statusBarView.setStatus("現在のレイヤーのピクセル化設定を全レイヤーに適用しました");
        });
        inspectorView.getPixelControlPanel().setOnSwatchPickColor(this::setDrawColor);
        inspectorView.getPixelControlPanel().setOnApplyDetailedEffect(this::applyDetailedEffectToActiveLayer);
        inspectorView.getPixelControlPanel().setOnStatusMessage(msg -> statusBarView.setStatus(msg));

        inspectorView.getPenPanel().setOnToolChanged(this::setActiveTool);
        inspectorView.getPenPanel().setOnColorChanged(this::setDrawColor);
        inspectorView.getPenPanel().setOnBrushSettingsChanged(() -> canvasView.redraw());
        inspectorView.getPenPanel().setOnBucketToleranceChanged(tol -> canvasView.setBucketTolerance(tol));
        inspectorView.getPenPanel().setOnBucketContiguousChanged(contig -> canvasView.setBucketContiguous(contig));
        inspectorView.getPenPanel().setOnShapeStrokeWidthChanged(sz -> canvasView.setBrushSize(sz));
        inspectorView.getPenPanel().setOnShapeTypeChanged(t -> canvasView.setShapeType(t));
        inspectorView.getPenPanel().setOnShapeFilledChanged(f -> canvasView.setShapeFilled(f));
        inspectorView.getPenPanel().setOnShapePixelArtChanged(p -> canvasView.setShapePixelArtMode(p));
        inspectorView.getPenPanel().setOnCreateTextStampRequest(() -> openTextStampDialog(null));
        inspectorView.getPenPanel().setOnRegisterImageStampRequest(this::registerImageStampFromCurrent);
        inspectorView.getPenPanel().setOnExportStampPng(this::exportStampPng);
        inspectorView.getPenPanel().setOnSelectTextStamp(this::beginStampPlacement);
        inspectorView.getPenPanel().setOnEditTextStamp(this::openTextStampDialog);
        inspectorView.getPenPanel().setDrawColor(ribbonBarView.getDrawColor());
        inspectorView.getPenPanel().syncSelectedTool(activeTool);

        canvasView.setGradientSuppliers(
            () -> inspectorView.getPenPanel().getGradientEndColor(),
            () -> inspectorView.getPenPanel().isGradientDither()
        );

        inspectorView.getLayerPanel().setOnLayersChanged(() -> {
            dirtyComposite = true;
            dirtyEdit = true;
            syncActiveLayerUI();
            syncHistoryAndUndoUI();
            scheduleRender();
        });
        inspectorView.getLayerPanel().setOnActiveLayerChanged(this::syncActiveLayerUI);
        inspectorView.getLayerPanel().setOnAddImageLayerRequest(this::addOverlayImageLayer);
        inspectorView.getLayerPanel().setOnOpenGifExportRequest(this::openGifExportDialog);
        inspectorView.getLayerPanel().setOnExportSingleLayerRequest(this::exportSingleLayer);

        inspectorView.getInfoPanel().setOnJumpHistory(idx -> {
            if (documentModel.jumpToHistory(idx)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncActiveLayerUI();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus("履歴ステップ #" + (idx + 1) + " へ移動しました");
            }
        });

        setRight(inspectorView);

        // --- 4. 下部ステータスバー ---
        statusBarView = new StatusBarView();
        setBottom(statusBarView);
    }

    private void syncActiveLayerUI() {
        ImageLayer active = documentModel.getActiveLayer();
        boolean pixOn = (active == null) ? editConfig.isPixelateEnabled() : active.isPixelateEnabled();
        if (ribbonBarView != null) ribbonBarView.setLayerPixelateSelected(pixOn);
        if (canvasView != null) canvasView.setPixelateMode(pixOn);
        if (inspectorView != null) {
            inspectorView.getPixelControlPanel().setTargetLayer(active);
        }
    }

    private void setActiveLayerPixelateEnabled(boolean enabled) {
        ImageLayer active = documentModel.getActiveLayer();
        if (active != null) {
            active.setPixelateEnabled(enabled);
            editConfig.setPixelateEnabled(enabled);
        } else {
            editConfig.setPixelateEnabled(enabled);
        }
        syncActiveLayerUI();
        if (inspectorView != null) inspectorView.getLayerPanel().refresh();
        dirtyComposite = true;
        dirtyEdit = true;
        runRenderPipeline(false);
        statusBarView.setStatus(enabled
            ? "選択レイヤーのピクセル化を ON にしました"
            : "選択レイヤーのピクセル化を OFF（生画像）にしました");
    }

    private void setActiveTool(RetouchToolbarView.ToolMode mode) {
        activeTool = mode;
        ribbonBarView.syncSelectedTool(mode);
        if (mode == RetouchToolbarView.ToolMode.SELECT_RECT || mode == RetouchToolbarView.ToolMode.LASSO_SELECT
            || mode == RetouchToolbarView.ToolMode.MAGIC_WAND || mode == RetouchToolbarView.ToolMode.COLOR_SELECT) {
            ribbonBarView.switchTab(RibbonBarView.RibbonTab.SELECT);
        } else if (mode == RetouchToolbarView.ToolMode.CROP) {
            ribbonBarView.switchTab(RibbonBarView.RibbonTab.CROP);
        } else if (mode == RetouchToolbarView.ToolMode.MOVE_LAYER) {
            ribbonBarView.switchTab(RibbonBarView.RibbonTab.TRANSFORM);
        }
        if (inspectorView != null) {
            if (mode != RetouchToolbarView.ToolMode.TEXT) {
                inspectorView.getPenPanel().setSelectedStamp(null);
            }
            inspectorView.getPenPanel().syncSelectedTool(mode);
        }
        canvasView.setToolMode(mode);
        statusBarView.setStatus("ツール: " + mode.getLabel());
    }

    private void setDrawColor(javafx.scene.paint.Color color) {
        if (color == null) return;
        ribbonBarView.setDrawColor(color);
        if (inspectorView != null) {
            inspectorView.getPenPanel().setDrawColor(color);
        }
        canvasView.setDrawColor(color);
    }

    private void initKeyboardShortcuts() {
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            Node focusOwner = getScene() != null ? getScene().getFocusOwner() : null;
            KeyCode code = event.getCode();

            // 修飾キー付きグローバルショートカット
            if (event.isControlDown() && !event.isAltDown()) {
                if (event.isShiftDown()) {
                    switch (code) {
                        case P -> { saveProjectFile(); event.consume(); return; }
                        case B -> { openBatchDialog(); event.consume(); return; }
                        case G -> { openGifExportDialog(); event.consume(); return; }
                        default -> {}
                    }
                } else {
                    switch (code) {
                        case O -> { openFileChooser(); event.consume(); return; }
                        case S -> { exportPng(1); event.consume(); return; }
                        case Z -> { if (!(focusOwner instanceof TextInputControl)) { performUndo(); event.consume(); return; } }
                        case Y -> { if (!(focusOwner instanceof TextInputControl)) { performRedo(); event.consume(); return; } }
                        case C -> { if (!(focusOwner instanceof TextInputControl)) { copyImageToClipboard(); event.consume(); return; } }
                        case V -> { if (!(focusOwner instanceof TextInputControl)) { pasteImageFromClipboard(); event.consume(); return; } }
                        case G -> { setGridVisible(!canvasView.isShowGrid()); event.consume(); return; }
                        case DIGIT0, NUMPAD0 -> { canvasView.fitToScreen(); event.consume(); return; }
                        case DIGIT1, NUMPAD1 -> { canvasView.resetView(); event.consume(); return; }
                        case PLUS, EQUALS, ADD -> { canvasView.zoomIn(); event.consume(); return; }
                        case MINUS, SUBTRACT -> { canvasView.zoomOut(); event.consume(); return; }
                        default -> {}
                    }
                }
                return;
            }
            if (event.isAltDown() && !event.isControlDown()) {
                switch (code) {
                    case DIGIT1 -> { setDisplayMode(CanvasView.DisplayMode.PIXEL); event.consume(); return; }
                    case DIGIT2 -> { setDisplayMode(CanvasView.DisplayMode.SPLIT); event.consume(); return; }
                    case DIGIT3 -> { setDisplayMode(CanvasView.DisplayMode.ORIGINAL); event.consume(); return; }
                    default -> {}
                }
                return;
            }
            if (event.isMetaDown() || focusOwner instanceof TextInputControl) return;

            switch (code) {
                case V -> { setActiveTool(RetouchToolbarView.ToolMode.PAN); event.consume(); }
                case L -> { setActiveTool(RetouchToolbarView.ToolMode.MOVE_LAYER); event.consume(); }
                case C -> { setActiveTool(RetouchToolbarView.ToolMode.CROP); event.consume(); }
                case M -> { setActiveTool(RetouchToolbarView.ToolMode.SELECT_RECT); event.consume(); }
                case W -> { setActiveTool(RetouchToolbarView.ToolMode.MAGIC_WAND); event.consume(); }
                case B -> { setActiveTool(RetouchToolbarView.ToolMode.PEN); inspectorView.selectPenTab(); event.consume(); }
                case E -> { setActiveTool(RetouchToolbarView.ToolMode.ERASER); inspectorView.selectPenTab(); event.consume(); }
                case F -> { setActiveTool(RetouchToolbarView.ToolMode.BUCKET); inspectorView.selectPenTab(); event.consume(); }
                case G -> { setActiveTool(RetouchToolbarView.ToolMode.GRADIENT); inspectorView.selectPenTab(); event.consume(); }
                case I -> { setActiveTool(RetouchToolbarView.ToolMode.EYEDROPPER); inspectorView.selectPenTab(); event.consume(); }
                case U -> { setActiveTool(RetouchToolbarView.ToolMode.SHAPE); inspectorView.selectPenTab(); event.consume(); }
                case T -> { setActiveTool(RetouchToolbarView.ToolMode.TEXT); inspectorView.selectPenTab(); event.consume(); }
                case R -> {
                    if (canvasView.hasPendingStamp()) {
                        canvasView.rotatePendingStamp90();
                        statusBarView.setStatus("スタンプ角度: " + canvasView.getStampRotationDeg() + "°");
                        event.consume();
                    }
                }
                case OPEN_BRACKET -> {
                    if (activeTool == RetouchToolbarView.ToolMode.PEN || activeTool == RetouchToolbarView.ToolMode.ERASER) {
                        inspectorView.getPenPanel().adjustActiveBrushSize(-1);
                        event.consume();
                    }
                }
                case CLOSE_BRACKET -> {
                    if (activeTool == RetouchToolbarView.ToolMode.PEN || activeTool == RetouchToolbarView.ToolMode.ERASER) {
                        inspectorView.getPenPanel().adjustActiveBrushSize(1);
                        event.consume();
                    }
                }
                case ENTER -> {
                    if (activeTool == RetouchToolbarView.ToolMode.CROP && canvasView.getPendingCropRect() != null) {
                        applyPendingCrop();
                        event.consume();
                    }
                }
                case DELETE, BACK_SPACE -> {
                    if (documentModel.hasSelection()) {
                        deleteSelection();
                        event.consume();
                    }
                }
                case ESCAPE -> {
                    if (canvasView.hasPendingStamp()) {
                        canvasView.clearPendingStamp();
                        inspectorView.getPenPanel().setSelectedStamp(null);
                        statusBarView.setStatus("スタンプ配置をキャンセルしました");
                        event.consume();
                    } else if (canvasView.getPendingCropRect() != null) {
                        canvasView.clearPendingCropRect();
                        event.consume();
                    } else if (documentModel.hasSelection()) {
                        clearSelection();
                        event.consume();
                    }
                }
                default -> {}
            }
        });
    }

    private void applyPendingCrop() {
        int[] r = canvasView.getPendingCropRect();
        if (r == null || r[2] < 1 || r[3] < 1) return;
        boolean activeOnly = ribbonBarView.isCropActiveLayerOnly();
        boolean disablePixelate = !ribbonBarView.isCropSnapToPixel();
        if (activeOnly) {
            if (!documentModel.cropActiveLayerOnly(r[0], r[1], r[2], r[3], disablePixelate)) {
                statusBarView.setStatus("選択中のレイヤーがロックされているため切り抜きできません");
                return;
            }
        } else {
            documentModel.crop(r[0], r[1], r[2], r[3], disablePixelate);
        }
        canvasView.clearPendingCropRect();
        dirtyComposite = true;
        dirtyEdit = true;
        inspectorView.getLayerPanel().refresh();
        syncActiveLayerUI();
        syncHistoryAndUndoUI();
        runRenderPipeline(!activeOnly);
        statusBarView.setStatus(String.format(
            activeOnly
                ? (disablePixelate ? "選択レイヤーのみ自由切り抜き（非Pixel化）しました (%d × %d px)" : "選択レイヤーのみドット切り抜きしました (%d × %d px)")
                : (disablePixelate ? "全体を自由クロップ（非Pixel化）しました (%d × %d px)" : "クロップを実行しました (%d × %d px)"),
            r[2], r[3]
        ));
    }

    private void deleteSelection() {
        if (documentModel.deleteSelectedPixels()) {
            dirtyComposite = true;
            dirtyEdit = true;
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("選択範囲を透過削除しました");
        }
    }

    private void invertSelection() {
        if (!documentModel.hasSelection()) return;
        documentModel.invertSelection();
        canvasView.redraw();
        statusBarView.setStatus("選択範囲を反転しました");
    }

    private void clearSelection() {
        documentModel.clearSelection();
        canvasView.redraw();
        statusBarView.setStatus("選択範囲を解除しました");
    }

    private void openTextStampDialog(TextStamp editingTarget) {
        if (!documentModel.hasDocument()) {
            statusBarView.setStatus("先に画像を読み込んでください");
            return;
        }
        BufferedImage disp = layerManager.getCompositedImage();
        int dispH = disp != null ? disp.getHeight() : documentModel.getHeight();
        int suggestedPixSize = Math.max(10, Math.min(36, dispH / 8));
        int suggestedNormalSize = Math.max(24, Math.min(180, documentModel.getHeight() / 10));

        TextStampDialog dialog = new TextStampDialog(
            primaryStage,
            ribbonBarView.getDrawColor(),
            suggestedPixSize,
            suggestedNormalSize,
            editingTarget
        );
        dialog.showAndWait().ifPresent(created -> {
            setActiveTool(RetouchToolbarView.ToolMode.TEXT);
            inspectorView.selectPenTab();
            if (editingTarget != null) {
                editingTarget.setText(created.getText());
                editingTarget.setPixelMode(created.isPixelMode());
                editingTarget.setImage(created.getImage());
                editingTarget.setFontFamily(created.getFontFamily());
                editingTarget.setFontSize(created.getFontSize());
                editingTarget.setBold(created.isBold());
                editingTarget.setFillColor(created.getFillColor());
                editingTarget.setStrokeColor(created.getStrokeColor());
                editingTarget.setStrokeWidth(created.getStrokeWidth());
                editingTarget.setDropShadow(created.isDropShadow());
                editingTarget.setThreshold(created.getThreshold());
                editingTarget.setManuallyEdited(created.isManuallyEdited());
                inspectorView.getPenPanel().addOrUpdateStamp(editingTarget);
                statusBarView.setStatus("文字スタンプ「" + editingTarget.getDisplayLabel() + "」を更新保存しました（一覧からクリックして書き込み）");
            } else {
                inspectorView.getPenPanel().addOrUpdateStamp(created);
                statusBarView.setStatus("文字スタンプ「" + created.getDisplayLabel() + "」を保存しました（一覧からクリックして書き込み）");
            }
        });
    }

    private void beginStampPlacement(TextStamp stamp) {
        if (stamp == null) {
            canvasView.clearPendingStamp();
            inspectorView.getPenPanel().setSelectedStamp(null);
            statusBarView.setStatus("スタンプの選択を解除しました");
            return;
        }
        if (!documentModel.hasDocument()) return;
        setActiveTool(RetouchToolbarView.ToolMode.TEXT);
        canvasView.setPendingStamp(stamp);
        inspectorView.getPenPanel().setSelectedStamp(stamp);
        statusBarView.setStatus("スタンプ「" + stamp.getDisplayLabel() + "」選択中：キャンバスをクリックして書き込み（Escまたは再クリックで解除）");
    }

    private void placeTextStamp(TextStamp stamp, int dispX, int dispY, int docX, int docY) {
        if (stamp == null || stamp.getImage() == null || !documentModel.hasDocument()) return;

        BufferedImage stampImg = rotateImage90(stamp.getImage(), canvasView.getStampRotationDeg());
        double sFactor = canvasView.getStampScale();
        boolean pixelateOn = editConfig.isPixelateEnabled();

        if (stamp.isPixelMode()) {
            boolean asNewLayer = inspectorView.getPenPanel().isPixelStampAsNewLayer();
            if (!asNewLayer) {
                ImageLayer active = documentModel.getActiveLayer();
                if (active != null && active.isLocked()) {
                    statusBarView.setStatus("選択中のレイヤーがロックされているため直描きできません");
                    return;
                }
            }
            BufferedImage disp = layerManager.getCompositedImage();
            double scaleX = (pixelateOn && disp != null && disp.getWidth() > 0)
                ? (documentModel.getWidth() / (double) disp.getWidth()) : 1.0;
            double scaleY = (pixelateOn && disp != null && disp.getHeight() > 0)
                ? (documentModel.getHeight() / (double) disp.getHeight()) : 1.0;
            int drawW = Math.max(1, (int) Math.round(stampImg.getWidth() * scaleX * sFactor));
            int drawH = Math.max(1, (int) Math.round(stampImg.getHeight() * scaleY * sFactor));
            int alignedCenterX = pixelateOn ? (int) Math.round((dispX + 0.5) * scaleX) : docX;
            int alignedCenterY = pixelateOn ? (int) Math.round((dispY + 0.5) * scaleY) : docY;

            documentModel.applyStamp(stampImg, alignedCenterX, alignedCenterY, drawW, drawH,
                stamp.getDisplayLabel(), asNewLayer, true);
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncActiveLayerUI();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
        } else {
            int drawW = Math.max(1, (int) Math.round(stampImg.getWidth() * sFactor));
            int drawH = Math.max(1, (int) Math.round(stampImg.getHeight() * sFactor));
            documentModel.applyStamp(
                stampImg, docX, docY, drawW, drawH,
                stamp.getDisplayLabel(), true, false
            );
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncActiveLayerUI();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
        }

        inspectorView.getPenPanel().setSelectedStamp(null);
        inspectorView.getPenPanel().addOrUpdateStamp(stamp);
        statusBarView.setStatus("スタンプ「" + stamp.getDisplayLabel() + "」をキャンバスに書き込みました");
    }

    private static BufferedImage rotateImage90(BufferedImage src, int deg) {
        int turns = Math.floorMod(deg / 90, 4);
        if (turns == 0) return src;
        int w = src.getWidth(), h = src.getHeight();
        int nw = (turns % 2 == 1) ? h : w;
        int nh = (turns % 2 == 1) ? w : h;
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.translate(nw / 2.0, nh / 2.0);
        g.rotate(Math.toRadians(turns * 90.0));
        g.drawImage(src, -w / 2, -h / 2, null);
        g.dispose();
        return out;
    }

    private void registerImageStampFromCurrent() {
        if (!documentModel.hasDocument()) {
            statusBarView.setStatus("先に画像を読み込んでください");
            return;
        }
        BufferedImage extracted = documentModel.extractSelectionOrActiveImage();
        if (extracted == null) {
            statusBarView.setStatus("登録できる画像データがありません");
            return;
        }
        ImageLayer active = documentModel.getActiveLayer();
        boolean isPix = active != null && active.isPixelateEnabled();
        String label = (active != null ? active.getName() : "画像スタンプ");
        TextStamp stamp = new TextStamp(
            label, isPix, extracted,
            "MS Gothic", 16, true, java.awt.Color.WHITE, java.awt.Color.BLACK, 0, false, 120, true
        );
        inspectorView.getPenPanel().addOrUpdateStamp(stamp);
        statusBarView.setStatus("「" + stamp.getDisplayLabel() + "」を画像スタンプとして登録しました");
    }

    private void exportStampPng(TextStamp stamp) {
        if (stamp == null || stamp.getImage() == null) return;
        FileChooser fc = new FileChooser();
        fc.setTitle("スタンプをPNG保存");
        if (lastDirectory != null && lastDirectory.exists()) fc.setInitialDirectory(lastDirectory);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG 画像 (*.png)", "*.png"));
        fc.setInitialFileName("stamp_" + stamp.getDisplayLabel().replaceAll("[\\\\/:*?\"<>|]", "_") + ".png");
        File out = fc.showSaveDialog(primaryStage);
        if (out != null) {
            try {
                ImageIO.write(stamp.getImage(), "png", out);
                lastDirectory = out.getParentFile();
                statusBarView.setStatus("スタンプをPNG保存しました: " + out.getName());
            } catch (IOException e) {
                statusBarView.setStatus("スタンプ保存エラー: " + e.getMessage());
            }
        }
    }

    private void applyDetailedEffectToActiveLayer(ControlPanelView.EffectRequest req) {
        ImageLayer active = documentModel.getActiveLayer();
        if (active == null || active.isLocked() || req == null) {
            statusBarView.setStatus("エフェクトを適用できるレイヤーがありません（ロックを確認してください）");
            return;
        }
        BufferedImage src = active.getImage();
        java.awt.Color awtColor = (req.color != null)
            ? new java.awt.Color((float) req.color.getRed(), (float) req.color.getGreen(), (float) req.color.getBlue())
            : java.awt.Color.BLACK;

        BufferedImage result = switch (req.code) {
            case "CRT" -> com.pixelart.processor.EffectsAndColorProcessor.applyCrtScanlines(src, req.intensity, req.param1);
            case "BLOOM" -> com.pixelart.processor.EffectsAndColorProcessor.applyBloom(src, req.param1, req.intensity, req.param2);
            case "GRAIN" -> com.pixelart.processor.EffectsAndColorProcessor.applyGrain(src, (int) Math.round(req.intensity), req.param1);
            case "CHROMA" -> com.pixelart.processor.EffectsAndColorProcessor.applyChromaticAberration(src, req.param1);
            case "GLOW" -> com.pixelart.processor.EffectsAndColorProcessor.applyEdgeGlow(src, awtColor, req.param1, req.intensity);
            case "PAPER" -> com.pixelart.processor.EffectsAndColorProcessor.applyPaperTexture(src, req.intensity);
            case "SHADOW" -> com.pixelart.processor.EffectsAndColorProcessor.applyDropShadow(src, awtColor, req.param1, req.param2, req.param3, req.intensity);
            default -> null;
        };
        if (result != null && documentModel.applyToActiveLayer(result, "エフェクト: " + req.code)) {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("エフェクト (" + req.code + ") を詳細設定で適用しました");
        }
    }

    private void replaceColorOnActiveLayer(javafx.scene.paint.Color from, javafx.scene.paint.Color to, int tol) {
        ImageLayer active = documentModel.getActiveLayer();
        if (active == null || active.isLocked() || from == null || to == null) {
            statusBarView.setStatus("色置換できるレイヤーがありません");
            return;
        }
        int fRgb = ((int) Math.round(from.getRed() * 255) << 16) | ((int) Math.round(from.getGreen() * 255) << 8) | (int) Math.round(from.getBlue() * 255);
        int tRgb = ((int) Math.round(to.getRed() * 255) << 16) | ((int) Math.round(to.getGreen() * 255) << 8) | (int) Math.round(to.getBlue() * 255);
        BufferedImage out = com.pixelart.processor.EffectsAndColorProcessor.replaceColor(active.getImage(), fRgb, tRgb, tol);
        if (documentModel.applyToActiveLayer(out, "カラー置換")) {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("選択レイヤーの指定色を置換しました");
        }
    }

    private void extractPaletteFromCurrentImage() {
        BufferedImage src = layerManager.getCompositedImage();
        if (src == null) {
            statusBarView.setStatus("先に画像を読み込んでください");
            return;
        }
        java.util.List<Integer> pal = com.pixelart.processor.EffectsAndColorProcessor.extractPalette(src, 16);
        if (pal.isEmpty()) return;
        ImageLayer active = documentModel.getActiveLayer();
        if (active != null) {
            active.getPixelConfig().setCustomPaletteColors(pal);
            active.getPixelConfig().setPaletteType(PixelConfig.PaletteType.CUSTOM);
            active.invalidatePixelCache();
        }
        pixelConfig.setCustomPaletteColors(pal);
        pixelConfig.setPaletteType(PixelConfig.PaletteType.CUSTOM);
        syncActiveLayerUI();
        inspectorView.selectPixelTab();
        runRenderPipeline(false);
        statusBarView.setStatus("画像から " + pal.size() + " 色のパレットを自動抽出し、カスタムパレットへ登録しました");
    }

    private void applyGradientMapToActiveLayer(javafx.scene.paint.Color dark, javafx.scene.paint.Color light) {
        ImageLayer active = documentModel.getActiveLayer();
        if (active == null || active.isLocked() || dark == null || light == null) {
            statusBarView.setStatus("グラデーションマップを適用できるレイヤーがありません");
            return;
        }
        int dRgb = ((int) Math.round(dark.getRed() * 255) << 16) | ((int) Math.round(dark.getGreen() * 255) << 8) | (int) Math.round(dark.getBlue() * 255);
        int lRgb = ((int) Math.round(light.getRed() * 255) << 16) | ((int) Math.round(light.getGreen() * 255) << 8) | (int) Math.round(light.getBlue() * 255);
        BufferedImage out = com.pixelart.processor.EffectsAndColorProcessor.applyGradientMap(active.getImage(), dRgb, lRgb);
        if (documentModel.applyToActiveLayer(out, "グラデーションマップ")) {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("選択レイヤーにグラデーションマップを適用しました");
        }
    }

    private void exportSequencePng() {
        if (!documentModel.hasDocument()) { statusBarView.setStatus("保存エラー: 画像がありません"); return; }
        javafx.stage.DirectoryChooser dc = new javafx.stage.DirectoryChooser();
        dc.setTitle("連番PNGの出力先フォルダを選択");
        if (lastDirectory != null && lastDirectory.exists()) dc.setInitialDirectory(lastDirectory);
        File dir = dc.showDialog(primaryStage);
        if (dir == null) return;
        try {
            java.util.List<ImageLayer> layers = documentModel.getLayers();
            String base = getBaseFileName();
            for (int i = 0; i < layers.size(); i++) {
                ImageLayer l = layers.get(i);
                BufferedImage img = l.isPixelateEnabled()
                    ? PixelConverter.convert(l.getImage(), l.getPixelConfig())
                    : l.getImage();
                File out = new File(dir, String.format("%s_%03d.png", base, i + 1));
                ImageIO.write(img, "png", out);
            }
            lastDirectory = dir;
            statusBarView.setStatus(layers.size() + " 枚の連番PNGを書き出しました: " + dir.getName());
        } catch (IOException e) {
            statusBarView.setStatus("連番PNG書き出しエラー: " + e.getMessage());
        }
    }

    private void exportFramedPng() {
        BufferedImage composited = layerManager.getCompositedImage();
        if (composited == null) { statusBarView.setStatus("保存エラー: 画像がありません"); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("SNS向けフレーム付きPNG保存");
        if (lastDirectory != null && lastDirectory.exists()) fc.setInitialDirectory(lastDirectory);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG 画像 (*.png)", "*.png"));
        fc.setInitialFileName(getBaseFileName() + "_framed.png");
        File out = fc.showSaveDialog(primaryStage);
        if (out == null) return;
        try {
            int scale = Math.max(1, 1080 / Math.max(1, Math.max(composited.getWidth(), composited.getHeight())));
            int iw = composited.getWidth() * scale;
            int ih = composited.getHeight() * scale;
            int pad = Math.max(48, Math.min(iw, ih) / 10);
            BufferedImage framed = new BufferedImage(iw + pad * 2, ih + pad * 2, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = framed.createGraphics();
            g.setColor(new java.awt.Color(24, 28, 38));
            g.fillRect(0, 0, framed.getWidth(), framed.getHeight());
            g.setColor(new java.awt.Color(0, 0, 0, 110));
            g.fillRect(pad + 8, pad + 8, iw, ih);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(composited, pad, pad, iw, ih, null);
            g.setColor(new java.awt.Color(255, 255, 255, 180));
            g.drawRect(pad - 1, pad - 1, iw + 1, ih + 1);
            g.dispose();
            ImageIO.write(framed, "png", out);
            lastDirectory = out.getParentFile();
            statusBarView.setStatus("フレーム付きPNGを保存しました: " + out.getName());
        } catch (IOException e) {
            statusBarView.setStatus("保存エラー: " + e.getMessage());
        }
    }

    private void addRecentFile(File file) {
        if (file == null || !file.exists()) return;
        recentFiles.removeIf(f -> f.getAbsolutePath().equalsIgnoreCase(file.getAbsolutePath()));
        recentFiles.add(0, file);
        while (recentFiles.size() > 8) recentFiles.remove(recentFiles.size() - 1);
        ribbonBarView.updateRecentFiles(recentFiles);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < recentFiles.size(); i++) {
            if (i > 0) sb.append("|");
            sb.append(recentFiles.get(i).getAbsolutePath());
        }
        prefs.put(PREF_KEY_RECENT_FILES, sb.toString());
    }

    private void loadRecentFiles() {
        recentFiles.clear();
        String saved = prefs.get(PREF_KEY_RECENT_FILES, "");
        if (!saved.isBlank()) {
            for (String path : saved.split("\\|")) {
                File f = new File(path);
                if (f.exists() && f.isFile()) recentFiles.add(f);
            }
        }
        ribbonBarView.updateRecentFiles(recentFiles);
    }

    private void openResizeDialog() {
        if (!documentModel.hasDocument()) {
            statusBarView.setStatus("先に画像を読み込んでください");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("画像リサイズ / キャンバス拡張");
        dialog.setHeaderText(String.format("現在のサイズ: %d × %d px", documentModel.getWidth(), documentModel.getHeight()));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(10));

        ComboBox<String> modeCombo = new ComboBox<>();
        modeCombo.getItems().addAll("画像をリサイズ (拡縮)", "キャンバスサイズのみ変更 (中央基準)");
        modeCombo.setValue("画像をリサイズ (拡縮)");

        Spinner<Integer> wSpin = new Spinner<>(1, 8192, documentModel.getWidth());
        wSpin.setEditable(true);
        Spinner<Integer> hSpin = new Spinner<>(1, 8192, documentModel.getHeight());
        hSpin.setEditable(true);

        CheckBox keepAspect = new CheckBox("アスペクト比を維持");
        keepAspect.setSelected(true);
        double ratio = (double) documentModel.getWidth() / documentModel.getHeight();
        final boolean[] syncing = {false};
        wSpin.valueProperty().addListener((o, ov, nv) -> {
            if (!syncing[0] && keepAspect.isSelected() && nv != null) {
                syncing[0] = true;
                hSpin.getValueFactory().setValue(Math.max(1, (int) Math.round(nv / ratio)));
                syncing[0] = false;
            }
        });
        hSpin.valueProperty().addListener((o, ov, nv) -> {
            if (!syncing[0] && keepAspect.isSelected() && nv != null) {
                syncing[0] = true;
                wSpin.getValueFactory().setValue(Math.max(1, (int) Math.round(nv * ratio)));
                syncing[0] = false;
            }
        });

        ComboBox<String> interpCombo = new ComboBox<>();
        interpCombo.getItems().addAll("バイキュービック (滑らか)", "バイリニア (標準)", "ニアレストネイバー (ドット維持)");
        interpCombo.setValue("バイキュービック (滑らか)");

        grid.add(new Label("操作:"), 0, 0);
        grid.add(modeCombo, 1, 0);
        grid.add(new Label("幅 (px):"), 0, 1);
        grid.add(wSpin, 1, 1);
        grid.add(new Label("高さ (px):"), 0, 2);
        grid.add(hSpin, 1, 2);
        grid.add(keepAspect, 1, 3);
        grid.add(new Label("補間方式:"), 0, 4);
        grid.add(interpCombo, 1, 4);

        dialog.getDialogPane().setContent(grid);
        dialog.showAndWait().ifPresent(res -> {
            if (res == ButtonType.OK) {
                int nw = wSpin.getValue();
                int nh = hSpin.getValue();
                if (modeCombo.getSelectionModel().getSelectedIndex() == 0) {
                    Object hint = switch (interpCombo.getSelectionModel().getSelectedIndex()) {
                        case 1 -> RenderingHints.VALUE_INTERPOLATION_BILINEAR;
                        case 2 -> RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR;
                        default -> RenderingHints.VALUE_INTERPOLATION_BICUBIC;
                    };
                    documentModel.resizeImage(nw, nh, hint);
                } else {
                    documentModel.resizeCanvas(nw, nh);
                }
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(true);
                statusBarView.setStatus(String.format("サイズを変更しました: %d × %d px", nw, nh));
            }
        });
    }

    private void addOverlayImageLayer() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("重ねる画像ファイルを選択");
        if (lastDirectory != null && lastDirectory.exists()) chooser.setInitialDirectory(lastDirectory);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("画像ファイル", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"));
        File file = chooser.showOpenDialog(primaryStage);
        if (file != null) {
            try {
                BufferedImage img = ImageIO.read(file);
                if (img != null) {
                    documentModel.addImageLayer(img, file.getName());
                    dirtyComposite = true;
                    dirtyEdit = true;
                    inspectorView.getLayerPanel().refresh();
                    syncHistoryAndUndoUI();
                    runRenderPipeline(false);
                    statusBarView.setStatus("画像レイヤーを追加しました: " + file.getName());
                }
            } catch (IOException e) {
                statusBarView.setStatus("読込エラー: " + e.getMessage());
            }
        }
    }

    private void performUndo() {
        if (editConfig.isPixelateEnabled() && layerManager.canUndo()) {
            layerManager.undo();
            canvasView.invalidateImageCache();
            canvasView.redraw();
            syncHistoryAndUndoUI();
            statusBarView.setStatus("ドット絵レタッチを元に戻しました");
            return;
        }
        if (documentModel.undo()) {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("編集操作を元に戻しました");
        }
    }

    private void performRedo() {
        if (editConfig.isPixelateEnabled() && layerManager.canRedo()) {
            layerManager.redo();
            canvasView.invalidateImageCache();
            canvasView.redraw();
            syncHistoryAndUndoUI();
            statusBarView.setStatus("ドット絵レタッチをやり直しました");
            return;
        }
        if (documentModel.redo()) {
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
            statusBarView.setStatus("編集操作をやり直しました");
        }
    }

    private void clearPixelRetouch() {
        layerManager.clearRetouchLayer();
        canvasView.invalidateImageCache();
        canvasView.redraw();
        syncHistoryAndUndoUI();
        statusBarView.setStatus("手動レタッチを消去しました");
    }

    private void syncHistoryAndUndoUI() {
        boolean canUndo = layerManager.canUndo() || documentModel.canUndo();
        boolean canRedo = layerManager.canRedo() || documentModel.canRedo();
        ribbonBarView.updateUndoRedoState(canUndo, canRedo);
        inspectorView.getInfoPanel().updateHistory(documentModel);
    }

    private void pasteImageFromClipboard() {
        BufferedImage pasted = null;
        Clipboard fxClip = Clipboard.getSystemClipboard();
        if (fxClip.hasImage()) {
            Image fxImg = fxClip.getImage();
            if (fxImg != null) pasted = SwingFXUtils.fromFXImage(fxImg, null);
        }
        if (pasted == null) {
            try {
                Transferable t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
                if (t != null && t.isDataFlavorSupported(DataFlavor.imageFlavor)) {
                    java.awt.Image awtImg = (java.awt.Image) t.getTransferData(DataFlavor.imageFlavor);
                    if (awtImg instanceof BufferedImage bi) pasted = bi;
                    else if (awtImg != null && awtImg.getWidth(null) > 0 && awtImg.getHeight(null) > 0) {
                        BufferedImage bi = new BufferedImage(awtImg.getWidth(null), awtImg.getHeight(null), BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g = bi.createGraphics();
                        g.drawImage(awtImg, 0, 0, null);
                        g.dispose();
                        pasted = bi;
                    }
                }
            } catch (Exception ignored) {}
        }
        if (pasted == null) {
            statusBarView.setStatus("クリップボードに画像がありません");
            return;
        }
        this.currentImageFile = null;
        documentModel.loadSingleImage(pasted, "クリップボード");
        applyDefaultPixelConfigToAllLayers();
        dirtyComposite = true;
        dirtyEdit = true;
        inspectorView.getLayerPanel().refresh();
        syncActiveLayerUI();
        syncHistoryAndUndoUI();
        primaryStage.setTitle("Pixel Art Studio — クリップボード画像");
        statusBarView.setStatus("クリップボードから画像を読み込みました");
        runRenderPipeline(true);
    }

    private void copyImageToClipboard() {
        BufferedImage composited = layerManager.getCompositedImage();
        if (composited == null) {
            statusBarView.setStatus("コピーエラー: 先に画像を読み込んでください");
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putImage(SwingFXUtils.toFXImage(composited, null));
        Clipboard.getSystemClipboard().setContent(content);
        statusBarView.setStatus(String.format("画像 (%d×%d) をクリップボードにコピーしました", composited.getWidth(), composited.getHeight()));
    }

    private void saveProjectFile() {
        if (!documentModel.hasDocument()) {
            statusBarView.setStatus("保存エラー: ドキュメントがありません");
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("プロジェクトを保存 (.pag)");
        if (lastDirectory != null && lastDirectory.exists()) fc.setInitialDirectory(lastDirectory);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Pixel Art Studio プロジェクト (*.pag)", "*.pag"));
        fc.setInitialFileName(getBaseFileName() + ".pag");
        File out = fc.showSaveDialog(primaryStage);
        if (out != null) {
            try {
                ProjectSerializer.save(out, documentModel, editConfig, pixelConfig);
                lastDirectory = out.getParentFile();
                statusBarView.setStatus("プロジェクトを保存しました: " + out.getName());
            } catch (IOException e) {
                statusBarView.setStatus("プロジェクト保存エラー: " + e.getMessage());
            }
        }
    }

    private void openProjectFile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("プロジェクトを開く (.pag)");
        if (lastDirectory != null && lastDirectory.exists()) fc.setInitialDirectory(lastDirectory);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Pixel Art Studio プロジェクト (*.pag)", "*.pag"));
        File file = fc.showOpenDialog(primaryStage);
        if (file != null) {
            try {
                ProjectSerializer.load(file, documentModel, editConfig, pixelConfig);
                lastDirectory = file.getParentFile();
                inspectorView.getImageEditPanel().syncFromConfig();
                inspectorView.getLayerPanel().refresh();
                syncActiveLayerUI();
                dirtyComposite = true;
                dirtyEdit = true;
                syncHistoryAndUndoUI();
                primaryStage.setTitle("Pixel Art Studio — " + file.getName());
                runRenderPipeline(true);
                statusBarView.setStatus("プロジェクトを読み込みました: " + file.getName());
            } catch (IOException e) {
                statusBarView.setStatus("プロジェクト読込エラー: " + e.getMessage());
            }
        }
    }

    private void openBatchDialog() {
        BatchConvertDialog dialog = new BatchConvertDialog(primaryStage, pixelConfig, lastDirectory);
        dialog.showAndWait();
    }

    private void openSpriteSheetDialog() {
        SpriteSheetDialog dialog = new SpriteSheetDialog(primaryStage, layerManager.getCompositedImage(), lastDirectory);
        dialog.showAndWait();
    }

    private void openGifExportDialog() {
        if (!documentModel.hasDocument()) {
            statusBarView.setStatus("先に画像を読み込んでください");
            return;
        }
        GifExportDialog dialog = new GifExportDialog(
            primaryStage, documentModel, editConfig, pixelConfig, lastDirectory,
            () -> {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
            }
        );
        dialog.showAndWait();
    }

    private void setDisplayMode(CanvasView.DisplayMode mode) {
        canvasView.setDisplayMode(mode);
        ribbonBarView.setSelectedDisplayMode(mode);
        statusBarView.setStatus("表示モード: " + mode.getLabel());
    }

    private void setGridVisible(boolean visible) {
        canvasView.setShowGrid(visible);
        ribbonBarView.setGridSelected(visible);
        statusBarView.setStatus(visible ? "ピクセルグリッド表示 ON (400%以上で表示)" : "ピクセルグリッド表示 OFF");
    }

    private void setAutoFitEnabled(boolean enabled) {
        canvasView.setAutoFit(enabled);
        ribbonBarView.setAutoFitSelected(enabled);
        prefs.putBoolean(PREF_KEY_AUTO_FIT, enabled);
        statusBarView.setStatus(enabled ? "常時自動フィット: ON (画面サイズ・変換に自動追従)" : "常時自動フィット: OFF");
    }

    public void applyTheme(ThemeManager.Theme theme) {
        if (theme == null) return;
        if (getScene() != null) themeManager.applyTheme(getScene(), theme);
        ribbonBarView.setSelectedTheme(theme);
        prefs.put(PREF_KEY_THEME, theme.name());
        if (statusBarView != null) statusBarView.setStatus("テーマを変更しました: " + theme.getDisplayName());
    }

    public ThemeManager.Theme getSavedTheme() {
        String saved = prefs.get(PREF_KEY_THEME, ThemeManager.Theme.MODERN_DARK.name());
        try { return ThemeManager.Theme.valueOf(saved); } catch (IllegalArgumentException e) { return ThemeManager.Theme.MODERN_DARK; }
    }

    public void syncThemeSelectors(ThemeManager.Theme theme) {
        ribbonBarView.setSelectedTheme(theme);
    }

    private void showShortcutsDialog() {
        Alert dlg = new Alert(Alert.AlertType.INFORMATION);
        dlg.initOwner(primaryStage);
        dlg.setTitle("キーボードショートカット");
        dlg.setHeaderText("よく使うショートカット一覧");
        dlg.setContentText(
            "V : 移動 / パン\n" +
            "C : 切り抜き (クロップ)   Enter : 確定\n" +
            "M : 矩形選択   W : 自動選択   Del : 透過削除   Esc : 解除\n" +
            "B : ペン   E : 消しゴム   F : 塗りつぶし   I : スポイト\n" +
            "U : 図形   T : 文字スタンプ   [ / ] : ブラシ太さ変更\n\n" +
            "Ctrl+O : 画像を開く   Ctrl+S : PNG保存\n" +
            "Ctrl+Z / Ctrl+Y : 元に戻す / やり直す\n" +
            "Ctrl+C / Ctrl+V : コピー / 貼付\n" +
            "Ctrl+G : グリッド   Ctrl+0 : フィット   Ctrl+1 : 100%\n" +
            "Alt+1 / 2 / 3 : 結果 / 比較 / 元画像"
        );
        if (getScene() != null) dlg.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        dlg.showAndWait();
    }

    private void showAboutDialog() {
        Alert dlg = new Alert(Alert.AlertType.INFORMATION);
        dlg.initOwner(primaryStage);
        dlg.setTitle("バージョン情報");
        dlg.setHeaderText("Pixel Art Generator");
        dlg.setContentText("Java / JavaFX 製 ドット絵変換・レイヤー編集・GIF作成スタジオ\nレイヤー別ピクセル化・18種図形・テキストスタンプ対応\n高速化エンジン: " + com.pixelart.processor.NativeCore.getLoadInfo());
        if (getScene() != null) dlg.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        dlg.showAndWait();
    }

    private void initDragAndDrop() {
        setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
                canvasView.setDragActive(true);
            }
            event.consume();
        });
        setOnDragExited(event -> { canvasView.setDragActive(false); event.consume(); });
        setOnDragDropped(event -> {
            canvasView.setDragActive(false);
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles() && !db.getFiles().isEmpty()) {
                File f = db.getFiles().get(0);
                if (f.getName().toLowerCase().endsWith(".pag")) {
                    try {
                        ProjectSerializer.load(f, documentModel, editConfig, pixelConfig);
                        inspectorView.getImageEditPanel().syncFromConfig();
                        inspectorView.getLayerPanel().refresh();
                        syncActiveLayerUI();
                        dirtyComposite = true;
                        dirtyEdit = true;
                        syncHistoryAndUndoUI();
                        runRenderPipeline(true);
                        success = true;
                    } catch (IOException ignored) {}
                } else {
                    loadImageFile(f);
                    success = true;
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });
    }

    private void openFileChooser() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("画像ファイルを選択");
        if (lastDirectory != null && lastDirectory.exists()) chooser.setInitialDirectory(lastDirectory);
        chooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("画像ファイル", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"),
            new FileChooser.ExtensionFilter("すべてのファイル", "*.*")
        );
        File file = chooser.showOpenDialog(primaryStage);
        if (file != null) loadImageFile(file);
    }

    private void loadLastPreferences() {
        // 1. 前回の変換・編集設定を復元
        SettingsPersistence.loadConfigs(pixelConfig, editConfig);
        ribbonBarView.setLayerPixelateSelected(editConfig.isPixelateEnabled());
        canvasView.setPixelateMode(editConfig.isPixelateEnabled());
        inspectorView.getImageEditPanel().syncFromConfig();
        inspectorView.getPixelControlPanel().syncUIFromConfig();

        // 2. 表示状態・自動フィット・リアルタイム反映・タブ位置を復元
        boolean savedAutoFit = prefs.getBoolean(PREF_KEY_AUTO_FIT, false);
        canvasView.setAutoFit(savedAutoFit);
        ribbonBarView.setAutoFitSelected(savedAutoFit);

        boolean savedGrid = SettingsPersistence.getSavedShowGrid();
        canvasView.setShowGrid(savedGrid);
        ribbonBarView.setGridSelected(savedGrid);

        try {
            CanvasView.DisplayMode savedMode = CanvasView.DisplayMode.valueOf(SettingsPersistence.getSavedDisplayMode());
            canvasView.setDisplayMode(savedMode);
            ribbonBarView.setSelectedDisplayMode(savedMode);
        } catch (Exception ignored) {}

        inspectorView.getPixelControlPanel().setAutoApplySelected(SettingsPersistence.getSavedAutoApply());
        inspectorView.selectTabIndex(SettingsPersistence.getSavedTabIndex());

        // 3. 前回ディレクトリ・最終ファイル・最近使ったファイル復元
        loadRecentFiles();
        String lastDirPath = prefs.get(PREF_KEY_LAST_DIR, null);
        if (lastDirPath != null) {
            File dir = new File(lastDirPath);
            if (dir.exists() && dir.isDirectory()) this.lastDirectory = dir;
        }
        String lastFilePath = prefs.get(PREF_KEY_LAST_FILE, null);
        if (lastFilePath != null) {
            File lastFile = new File(lastFilePath);
            if (lastFile.exists() && lastFile.isFile()) {
                Platform.runLater(() -> loadImageFile(lastFile));
            }
        }
    }

    public void loadImageFile(File file) {
        if (file == null || !file.exists()) return;
        try {
            // アニメーションGIF判定＆全フレーム展開
            if (file.getName().toLowerCase().endsWith(".gif")) {
                AnimatedGifReader.GifData gif = AnimatedGifReader.read(file);
                if (gif.frames.size() > 1) {
                    this.currentImageFile = file;
                    this.lastDirectory = file.getParentFile();
                    prefs.put(PREF_KEY_LAST_FILE, file.getAbsolutePath());
                    if (file.getParentFile() != null) prefs.put(PREF_KEY_LAST_DIR, file.getParentFile().getAbsolutePath());

                    java.util.List<ImageLayer> gifLayers = new java.util.ArrayList<>(gif.frames.size());
                    for (int i = 0; i < gif.frames.size(); i++) {
                        AnimatedGifReader.GifFrame gf = gif.frames.get(i);
                        ImageLayer layer = new ImageLayer("Frame " + (i + 1), gf.image);
                        layer.setAnimRole(ImageLayer.AnimRole.FRAME);
                        layer.setDelayMode(ImageLayer.DelayMode.FIXED_MS);
                        layer.setDelayFixedMs(gf.delayMs);
                        gifLayers.add(layer);
                    }
                    documentModel.replaceAllLayers(gif.width, gif.height, gifLayers, 0,
                        "GIF読込 (" + gifLayers.size() + "フレーム): " + file.getName());
                    applyDefaultPixelConfigToAllLayers();
                    documentModel.setSoloActiveLayer(true);

                    dirtyComposite = true;
                    dirtyEdit = true;
                    inspectorView.getLayerPanel().refresh();
                    syncActiveLayerUI();
                    inspectorView.selectLayerTab();
                    syncHistoryAndUndoUI();
                    primaryStage.setTitle("Pixel Art Studio — " + file.getName() + " (" + gifLayers.size() + "フレーム)");
                    statusBarView.setStatus(gif.truncated
                        ? String.format("GIFを読み込みました: %s (上限%dフレームまで展開・ソロ表示ON)", file.getName(), gifLayers.size())
                        : String.format("GIFを読み込みました: %s (%dフレームを展開・ソロ表示ON)", file.getName(), gifLayers.size()));
                    runRenderPipeline(true);
                    return;
                }
            }

            BufferedImage img = ImageIO.read(file);
            if (img == null) {
                statusBarView.setStatus("エラー: サポートされていない画像フォーマットです");
                return;
            }
            this.currentImageFile = file;
            this.lastDirectory = file.getParentFile();
            addRecentFile(file);
            prefs.put(PREF_KEY_LAST_FILE, file.getAbsolutePath());
            if (file.getParentFile() != null) prefs.put(PREF_KEY_LAST_DIR, file.getParentFile().getAbsolutePath());

            documentModel.loadSingleImage(img, file.getName());
            applyDefaultPixelConfigToAllLayers();
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncActiveLayerUI();
            syncHistoryAndUndoUI();
            primaryStage.setTitle("Pixel Art Studio — " + file.getName());
            statusBarView.setStatus("画像を読み込みました: " + file.getName());
            runRenderPipeline(true);
        } catch (IOException e) {
            statusBarView.setStatus("画像読み込みエラー: " + e.getMessage());
        }
    }

    private void scheduleRender() {
        debounceTimer.playFromStart();
    }

    private void applyDefaultPixelConfigToAllLayers() {
        documentModel.copyPixelConfigToAllLayers(pixelConfig, editConfig.isPixelateEnabled());
    }

    /**
     * レイヤーごとの個別 PixelConfig キャッシュを活用した高速レンダリングパイプライン。
     */
    private void runRenderPipeline(boolean fitAfterRender) {
        if (!documentModel.hasDocument()) return;

        long generation = renderGeneration.incrementAndGet();
        statusBarView.setBusy(true);

        dirtyComposite = false;
        dirtyEdit = false;

        ImageEditConfig editSnap = editConfig.copy();
        BufferedImage rawComposite = documentModel.compositeAllLayers();

        renderExecutor.submit(() -> {
            if (generation != renderGeneration.get()) return;

            BufferedImage layered = documentModel.compositePerLayerPixelated();
            if (layered == null) return;

            if (generation != renderGeneration.get()) return;

            BufferedImage finalOutput = ImageEditProcessor.process(layered, editSnap);

            Platform.runLater(() -> {
                if (generation != renderGeneration.get()) return;
                layerManager.setSourceImage(rawComposite);
                layerManager.setPixelatedImage(finalOutput);
                canvasView.invalidateImageCache();
                syncHistoryAndUndoUI();

                statusBarView.setImageDimensions(rawComposite.getWidth(), rawComposite.getHeight(), finalOutput.getWidth(), finalOutput.getHeight());
                statusBarView.setBusy(false);
                statusBarView.setStatus(String.format("レンダリング完了 (%d × %d px)", finalOutput.getWidth(), finalOutput.getHeight()));

                inspectorView.getInfoPanel().updateHistogram(finalOutput);

                if (fitAfterRender || canvasView.isAutoFit()) {
                    canvasView.fitToScreen();
                } else {
                    canvasView.redraw();
                }
            });
        });
    }

    private String getBaseFileName() {
        if (currentImageFile == null) return "image";
        String name = currentImageFile.getName();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private void exportPng(int scaleFactor) {
        BufferedImage composited = layerManager.getCompositedImage();
        if (composited == null) { statusBarView.setStatus("保存エラー: 画像がありません"); return; }

        FileChooser chooser = new FileChooser();
        chooser.setTitle(scaleFactor == 1 ? "PNG で保存 (1:1 原寸)" : "PNG " + scaleFactor + "倍 拡大保存");
        if (lastDirectory != null && lastDirectory.exists()) chooser.setInitialDirectory(lastDirectory);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG 画像 (*.png)", "*.png"));

        String suffix = editConfig.isPixelateEnabled() ? "_pixel" : "_edited";
        chooser.setInitialFileName(getBaseFileName() + suffix + (scaleFactor > 1 ? "_" + scaleFactor + "x" : "") + ".png");

        File saveFile = chooser.showSaveDialog(primaryStage);
        if (saveFile != null) {
            try {
                lastDirectory = saveFile.getParentFile();
                if (lastDirectory != null) prefs.put(PREF_KEY_LAST_DIR, lastDirectory.getAbsolutePath());

                BufferedImage outputImg = composited;
                if (scaleFactor > 1) {
                    int sw = composited.getWidth() * scaleFactor;
                    int sh = composited.getHeight() * scaleFactor;
                    outputImg = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2d = outputImg.createGraphics();
                    g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g2d.drawImage(composited, 0, 0, sw, sh, null);
                    g2d.dispose();
                }
                ImageIO.write(outputImg, "png", saveFile);
                statusBarView.setStatus("保存しました: " + saveFile.getName());
            } catch (IOException e) {
                statusBarView.setStatus("保存エラー: " + e.getMessage());
            }
        }
    }

    private void exportSingleLayer(ImageLayer layer) {
        if (layer == null || layer.getImage() == null) return;

        BufferedImage edited = ImageEditProcessor.process(layer.getImage(), editConfig);
        BufferedImage outputImg = editConfig.isPixelateEnabled()
            ? PixelConverter.convert(edited, pixelConfig)
            : ImageEditProcessor.applyBasicBCS(edited, pixelConfig.getBrightness(), pixelConfig.getContrast(), pixelConfig.getSaturation());

        FileChooser chooser = new FileChooser();
        chooser.setTitle("レイヤーを個別書き出し (PNG): " + layer.getName());
        if (lastDirectory != null && lastDirectory.exists()) chooser.setInitialDirectory(lastDirectory);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG 画像 (*.png)", "*.png"));

        String safeLayerName = layer.getName().replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (safeLayerName.isEmpty()) safeLayerName = "layer";
        chooser.setInitialFileName(safeLayerName + ".png");

        File saveFile = chooser.showSaveDialog(primaryStage);
        if (saveFile != null) {
            try {
                lastDirectory = saveFile.getParentFile();
                if (lastDirectory != null) prefs.put(PREF_KEY_LAST_DIR, lastDirectory.getAbsolutePath());
                ImageIO.write(outputImg, "png", saveFile);
                statusBarView.setStatus(String.format("レイヤー「%s」を書き出しました: %s", layer.getName(), saveFile.getName()));
            } catch (IOException e) {
                statusBarView.setStatus("個別書き出しエラー: " + e.getMessage());
            }
        }
    }

    private void exportOtherFormat(String format) {
        BufferedImage composited = layerManager.getCompositedImage();
        if (composited == null) { statusBarView.setStatus("保存エラー: 画像がありません"); return; }

        FileChooser chooser = new FileChooser();
        if (lastDirectory != null && lastDirectory.exists()) chooser.setInitialDirectory(lastDirectory);

        String ext = format.toLowerCase();
        chooser.setTitle(format + " 形式で保存");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(format + " 画像 (*." + ext + ")", "*." + ext));
        chooser.setInitialFileName(getBaseFileName() + "." + ext);

        File saveFile = chooser.showSaveDialog(primaryStage);
        if (saveFile == null) return;

        try {
            lastDirectory = saveFile.getParentFile();
            if ("ICO".equals(format)) {
                IcoWriter.writeIco(composited, saveFile, editConfig.isPixelateEnabled());
            } else {
                // JPG / BMP はアルファ非対応なので白背景合成
                BufferedImage rgb = new BufferedImage(composited.getWidth(), composited.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
                g.drawImage(composited, 0, 0, null);
                g.dispose();

                if ("JPG".equals(format)) {
                    Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
                    if (writers.hasNext()) {
                        ImageWriter writer = writers.next();
                        ImageWriteParam param = writer.getDefaultWriteParam();
                        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                        param.setCompressionQuality(0.92f);
                        try (ImageOutputStream ios = ImageIO.createImageOutputStream(saveFile)) {
                            writer.setOutput(ios);
                            writer.write(null, new IIOImage(rgb, null, null), param);
                        }
                        writer.dispose();
                    } else {
                        ImageIO.write(rgb, "jpg", saveFile);
                    }
                } else {
                    ImageIO.write(rgb, "bmp", saveFile);
                }
            }
            statusBarView.setStatus(format + " で保存しました: " + saveFile.getName());
        } catch (IOException e) {
            statusBarView.setStatus("保存エラー: " + e.getMessage());
        }
    }

    public void saveSessionSettings() {
        SettingsPersistence.saveConfigs(pixelConfig, editConfig);
        SettingsPersistence.saveUiState(
            canvasView.isShowGrid(),
            canvasView.getDisplayMode().name(),
            inspectorView.getPixelControlPanel().isAutoApplySelected(),
            inspectorView.getSelectedTabIndex()
        );
        prefs.putBoolean(PREF_KEY_AUTO_FIT, canvasView.isAutoFit());
        if (primaryStage != null) {
            SettingsPersistence.saveWindowBounds(
                primaryStage.getX(),
                primaryStage.getY(),
                primaryStage.getWidth(),
                primaryStage.getHeight(),
                primaryStage.isMaximized()
            );
        }
    }

    public void shutdown() {
        saveSessionSettings();
        if (!renderExecutor.isShutdown()) {
            renderExecutor.shutdownNow();
        }
    }
}
