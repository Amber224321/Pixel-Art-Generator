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

    private final Stage primaryStage;
    private final DocumentModel documentModel;
    private final ImageEditConfig editConfig;
    private final PixelConfig pixelConfig;
    private final BrushSettings penBrushSettings;
    private final BrushSettings eraserBrushSettings;
    private final LayerManager layerManager;
    private final ThemeManager themeManager;

    private File currentImageFile;
    private File lastDirectory;
    private final Preferences prefs;

    private MenuBarView menuBarView;
    private TopToolbarView topToolbarView;
    private ToolOptionsBar toolOptionsBar;
    private RetouchToolbarView retouchToolbarView;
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
        // --- 1. 上部（メニューバー + クイックツールバー）---
        menuBarView = new MenuBarView(primaryStage);
        topToolbarView = new TopToolbarView();

        menuBarView.setFileActionListener(new MenuBarView.FileActionListener() {
            @Override public void onOpenFileRequest() { openFileChooser(); }
            @Override public void onOpenProject() { openProjectFile(); }
            @Override public void onSaveProject() { saveProjectFile(); }
            @Override public void onExportOriginalSize() { exportPng(1); }
            @Override public void onExportScaledSize(int scaleFactor) { exportPng(scaleFactor); }
            @Override public void onExportFormat(String format) { exportOtherFormat(format); }
            @Override public void onOpenBatchConvert() { openBatchDialog(); }
            @Override public void onOpenSpriteSheet() { openSpriteSheetDialog(); }
            @Override public void onOpenGifExport() { openGifExportDialog(); }
        });

        menuBarView.setEditActionListener(new MenuBarView.EditActionListener() {
            @Override public void onUndo() { performUndo(); }
            @Override public void onRedo() { performRedo(); }
            @Override public void onPasteFromClipboard() { pasteImageFromClipboard(); }
            @Override public void onCopyToClipboard() { copyImageToClipboard(); }
            @Override public void onDeleteSelection() { deleteSelection(); }
            @Override public void onInvertSelection() { invertSelection(); }
            @Override public void onClearSelection() { clearSelection(); }
            @Override public void onOpenResizeDialog() { openResizeDialog(); }
            @Override public void onClearRetouch() { clearPixelRetouch(); }
        });

        menuBarView.setViewActionListener(new MenuBarView.ViewActionListener() {
            @Override public void onFitToScreen() { canvasView.fitToScreen(); statusBarView.setStatus("画面全体にフィットさせました"); }
            @Override public void onToggleAutoFit(boolean enabled) { setAutoFitEnabled(enabled); }
            @Override public void onResetZoom() { canvasView.resetView(); statusBarView.setStatus("ズーム倍率を 100% (1:1) にリセットしました"); }
            @Override public void onZoomIn() { canvasView.zoomIn(); }
            @Override public void onZoomOut() { canvasView.zoomOut(); }
            @Override public void onToggleGrid(boolean show) { setGridVisible(show); }
            @Override public void onChangeDisplayMode(CanvasView.DisplayMode mode) { setDisplayMode(mode); }
        });
        menuBarView.setThemeChangeListener(this::applyTheme);

        topToolbarView.setOnOpenFile(this::openFileChooser);
        topToolbarView.setOnExportPngScaled(this::exportPng);
        topToolbarView.setOnExportFormat(this::exportOtherFormat);
        topToolbarView.setOnPasteClipboard(this::pasteImageFromClipboard);
        topToolbarView.setOnCopyClipboard(this::copyImageToClipboard);
        topToolbarView.setOnOpenBatch(this::openBatchDialog);
        topToolbarView.setOnOpenGifExport(this::openGifExportDialog);
        topToolbarView.setOnPixelateToggled(this::setPixelateEnabled);
        topToolbarView.setOnDisplayModeChanged(this::setDisplayMode);
        topToolbarView.setOnGridToggled(this::setGridVisible);
        topToolbarView.setOnZoomIn(() -> canvasView.zoomIn());
        topToolbarView.setOnZoomOut(() -> canvasView.zoomOut());
        topToolbarView.setOnFitToScreen(() -> { canvasView.fitToScreen(); statusBarView.setStatus("画面全体にフィットさせました"); });
        topToolbarView.setOnAutoFitToggled(this::setAutoFitEnabled);
        topToolbarView.setOnResetZoom(() -> { canvasView.resetView(); statusBarView.setStatus("ズーム倍率を 100% (1:1) にリセットしました"); });
        topToolbarView.setOnThemeChanged(this::applyTheme);

        setTop(new VBox(menuBarView, topToolbarView));

        // --- 2. 左ツールバー ---
        retouchToolbarView = new RetouchToolbarView();
        retouchToolbarView.setOnToolChanged(this::setActiveTool);
        retouchToolbarView.setOnColorChanged(this::setDrawColor);
        retouchToolbarView.setOnUndo(this::performUndo);
        retouchToolbarView.setOnRedo(this::performRedo);
        setLeft(retouchToolbarView);

        // --- 3. 中央エリア（コンテキストツールオプションバー + キャンバス）---
        toolOptionsBar = new ToolOptionsBar();
        toolOptionsBar.setOnApplyCrop(this::applyPendingCrop);
        toolOptionsBar.setOnCancelCrop(() -> {
            canvasView.clearPendingCropRect();
            statusBarView.setStatus("クロップをキャンセルしました");
        });
        toolOptionsBar.setOnCropAspectChanged(r -> canvasView.setCropAspectRatio(r));
        toolOptionsBar.setOnDeleteSelection(this::deleteSelection);
        toolOptionsBar.setOnInvertSelection(this::invertSelection);
        toolOptionsBar.setOnClearSelection(this::clearSelection);
        toolOptionsBar.setOnWandToleranceChanged(t -> canvasView.setWandTolerance(t));

        canvasView = new CanvasView(layerManager, documentModel);
        canvasView.setBrushSettings(penBrushSettings, eraserBrushSettings);
        canvasView.setDrawColor(retouchToolbarView.getDrawColor());
        canvasView.setOnOpenFileRequest(this::openFileChooser);
        canvasView.setZoomChangeListener(scale -> {
            statusBarView.setZoom(scale);
            topToolbarView.setZoomScale(scale);
        });
        canvasView.setAutoFitChangeListener(enabled -> {
            topToolbarView.setAutoFitSelected(enabled);
            menuBarView.setAutoFitSelected(enabled);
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

        BorderPane centerContainer = new BorderPane();
        centerContainer.setTop(toolOptionsBar);
        centerContainer.setCenter(canvasView);
        setCenter(centerContainer);

        // --- 4. 右 5タブ統合インスペクター ---
        inspectorView = new InspectorView(documentModel, editConfig, pixelConfig, penBrushSettings, eraserBrushSettings);

        inspectorView.getImageEditPanel().setOnEditChanged(() -> {
            dirtyEdit = true;
            scheduleRender();
        });
        inspectorView.getImageEditPanel().setOnResizeDialogRequest(this::openResizeDialog);

        inspectorView.getPixelControlPanel().setOnConfigChangedListener(this::scheduleRender);
        inspectorView.getPixelControlPanel().setOnSwatchPickColor(this::setDrawColor);
        inspectorView.getPixelControlPanel().setOnStatusMessage(msg -> statusBarView.setStatus(msg));

        inspectorView.getPenPanel().setOnToolChanged(this::setActiveTool);
        inspectorView.getPenPanel().setOnColorChanged(this::setDrawColor);
        inspectorView.getPenPanel().setOnBrushSettingsChanged(() -> canvasView.redraw());
        inspectorView.getPenPanel().setOnBucketToleranceChanged(tol -> canvasView.setBucketTolerance(tol));
        inspectorView.getPenPanel().setOnBucketContiguousChanged(contig -> canvasView.setBucketContiguous(contig));
        inspectorView.getPenPanel().setOnShapeStrokeWidthChanged(sz -> canvasView.setBrushSize(sz));
        inspectorView.getPenPanel().setOnShapeTypeChanged(t -> canvasView.setShapeType(t));
        inspectorView.getPenPanel().setOnShapeFilledChanged(f -> canvasView.setShapeFilled(f));
        inspectorView.getPenPanel().setOnCreateTextStampRequest(() -> openTextStampDialog(null));
        inspectorView.getPenPanel().setOnSelectTextStamp(this::beginStampPlacement);
        inspectorView.getPenPanel().setOnEditTextStamp(this::openTextStampDialog);
        inspectorView.getPenPanel().setDrawColor(retouchToolbarView.getDrawColor());
        inspectorView.getPenPanel().syncSelectedTool(activeTool);

        inspectorView.getLayerPanel().setOnLayersChanged(() -> {
            dirtyComposite = true;
            dirtyEdit = true;
            syncHistoryAndUndoUI();
            scheduleRender();
        });
        inspectorView.getLayerPanel().setOnAddImageLayerRequest(this::addOverlayImageLayer);
        inspectorView.getLayerPanel().setOnOpenGifExportRequest(this::openGifExportDialog);
        inspectorView.getLayerPanel().setOnExportSingleLayerRequest(this::exportSingleLayer);

        inspectorView.getInfoPanel().setOnJumpHistory(idx -> {
            if (documentModel.jumpToHistory(idx)) {
                dirtyComposite = true;
                dirtyEdit = true;
                inspectorView.getLayerPanel().refresh();
                syncHistoryAndUndoUI();
                runRenderPipeline(false);
                statusBarView.setStatus("履歴ステップ #" + (idx + 1) + " へ移動しました");
            }
        });

        setRight(inspectorView);

        // --- 5. 下部ステータスバー ---
        statusBarView = new StatusBarView();
        setBottom(statusBarView);
    }

    private void setActiveTool(RetouchToolbarView.ToolMode mode) {
        activeTool = mode;
        retouchToolbarView.syncSelectedTool(mode);
        if (inspectorView != null) {
            if (mode != RetouchToolbarView.ToolMode.TEXT) {
                inspectorView.getPenPanel().setSelectedStamp(null);
            }
            inspectorView.getPenPanel().syncSelectedTool(mode);
        }
        canvasView.setToolMode(mode);
        toolOptionsBar.updateForTool(mode, editConfig.isPixelateEnabled());
        statusBarView.setStatus("ツール: " + mode.getLabel());
    }

    private void setDrawColor(javafx.scene.paint.Color color) {
        if (color == null) return;
        retouchToolbarView.setDrawColor(color);
        if (inspectorView != null) {
            inspectorView.getPenPanel().setDrawColor(color);
        }
        canvasView.setDrawColor(color);
    }

    private void setPixelateEnabled(boolean enabled) {
        editConfig.setPixelateEnabled(enabled);
        topToolbarView.setPixelateSelected(enabled);
        canvasView.setPixelateMode(enabled);
        toolOptionsBar.updateForTool(activeTool, enabled);
        if (enabled) {
            inspectorView.selectPixelTab();
            statusBarView.setStatus("ドット絵変換モード (Pixel化: ON)");
        } else {
            inspectorView.selectEditTab();
            statusBarView.setStatus("通常画像編集モード (Pixel化: OFF)");
        }
        runRenderPipeline(true);
    }

    private void initKeyboardShortcuts() {
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() || event.isAltDown() || event.isMetaDown()) return;
            Node focusOwner = getScene() != null ? getScene().getFocusOwner() : null;
            if (focusOwner instanceof TextInputControl) return;

            KeyCode code = event.getCode();
            switch (code) {
                case V -> { setActiveTool(RetouchToolbarView.ToolMode.PAN); event.consume(); }
                case C -> { setActiveTool(RetouchToolbarView.ToolMode.CROP); event.consume(); }
                case M -> { setActiveTool(RetouchToolbarView.ToolMode.SELECT_RECT); event.consume(); }
                case W -> { setActiveTool(RetouchToolbarView.ToolMode.MAGIC_WAND); event.consume(); }
                case B -> { setActiveTool(RetouchToolbarView.ToolMode.PEN); inspectorView.selectPenTab(); event.consume(); }
                case E -> { setActiveTool(RetouchToolbarView.ToolMode.ERASER); inspectorView.selectPenTab(); event.consume(); }
                case F -> { setActiveTool(RetouchToolbarView.ToolMode.BUCKET); inspectorView.selectPenTab(); event.consume(); }
                case I -> { setActiveTool(RetouchToolbarView.ToolMode.EYEDROPPER); inspectorView.selectPenTab(); event.consume(); }
                case U -> { setActiveTool(RetouchToolbarView.ToolMode.SHAPE); inspectorView.selectPenTab(); event.consume(); }
                case T -> { setActiveTool(RetouchToolbarView.ToolMode.TEXT); inspectorView.selectPenTab(); event.consume(); }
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
        boolean activeOnly = toolOptionsBar.isCropActiveLayerOnly();
        if (activeOnly) {
            if (!documentModel.cropActiveLayerOnly(r[0], r[1], r[2], r[3])) {
                statusBarView.setStatus("選択中のレイヤーがロックされているため切り抜きできません");
                return;
            }
        } else {
            documentModel.crop(r[0], r[1], r[2], r[3]);
        }
        canvasView.clearPendingCropRect();
        dirtyComposite = true;
        dirtyEdit = true;
        inspectorView.getLayerPanel().refresh();
        syncHistoryAndUndoUI();
        runRenderPipeline(!activeOnly);
        statusBarView.setStatus(String.format(
            activeOnly ? "選択レイヤーのみ切り抜きを実行しました (%d × %d px)" : "クロップを実行しました (%d × %d px)",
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
            retouchToolbarView.getDrawColor(),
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
            int drawW = Math.max(1, (int) Math.round(stamp.getImage().getWidth() * scaleX));
            int drawH = Math.max(1, (int) Math.round(stamp.getImage().getHeight() * scaleY));
            int alignedCenterX = pixelateOn ? (int) Math.round((dispX + 0.5) * scaleX) : docX;
            int alignedCenterY = pixelateOn ? (int) Math.round((dispY + 0.5) * scaleY) : docY;

            // 直描き・新規レイヤーともに DocumentModel のレイヤー本体へ書き込むことで、
            // 別レイヤーの表示切替や再変換でも消えないようにする
            documentModel.applyStamp(stamp.getImage(), alignedCenterX, alignedCenterY, drawW, drawH,
                stamp.getDisplayLabel(), asNewLayer, true);
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
        } else {
            // 通常テキスト（非ピクセル）は常に新規レイヤーとして上に追加
            documentModel.applyStamp(
                stamp.getImage(), docX, docY,
                stamp.getImage().getWidth(), stamp.getImage().getHeight(),
                stamp.getDisplayLabel(), true, false
            );
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
            syncHistoryAndUndoUI();
            runRenderPipeline(false);
        }

        // 貼り付け完了後、選択解除して履歴順を最新へ更新
        inspectorView.getPenPanel().setSelectedStamp(null);
        inspectorView.getPenPanel().addOrUpdateStamp(stamp);
        statusBarView.setStatus("スタンプ「" + stamp.getDisplayLabel() + "」をキャンバスに書き込みました");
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
        retouchToolbarView.updateUndoRedoState(canUndo, canRedo);
        menuBarView.updateUndoRedoState(canUndo, canRedo);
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
        dirtyComposite = true;
        dirtyEdit = true;
        inspectorView.getLayerPanel().refresh();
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
                topToolbarView.setPixelateSelected(editConfig.isPixelateEnabled());
                canvasView.setPixelateMode(editConfig.isPixelateEnabled());
                inspectorView.getImageEditPanel().syncFromConfig();
                inspectorView.getLayerPanel().refresh();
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
        topToolbarView.setSelectedDisplayMode(mode);
        menuBarView.setSelectedDisplayMode(mode);
        statusBarView.setStatus("表示モード: " + mode.getLabel());
    }

    private void setGridVisible(boolean visible) {
        canvasView.setShowGrid(visible);
        topToolbarView.setGridSelected(visible);
        menuBarView.setGridSelected(visible);
        statusBarView.setStatus(visible ? "ピクセルグリッド表示 ON (400%以上で表示)" : "ピクセルグリッド表示 OFF");
    }

    private void setAutoFitEnabled(boolean enabled) {
        canvasView.setAutoFit(enabled);
        topToolbarView.setAutoFitSelected(enabled);
        menuBarView.setAutoFitSelected(enabled);
        prefs.putBoolean(PREF_KEY_AUTO_FIT, enabled);
        statusBarView.setStatus(enabled ? "常時自動フィット: ON (画面サイズ・変換に自動追従)" : "常時自動フィット: OFF");
    }

    public void applyTheme(ThemeManager.Theme theme) {
        if (theme == null) return;
        if (getScene() != null) themeManager.applyTheme(getScene(), theme);
        topToolbarView.setSelectedTheme(theme);
        menuBarView.setSelectedTheme(theme);
        prefs.put(PREF_KEY_THEME, theme.name());
        if (statusBarView != null) statusBarView.setStatus("テーマを変更しました: " + theme.getDisplayName());
    }

    public ThemeManager.Theme getSavedTheme() {
        String saved = prefs.get(PREF_KEY_THEME, ThemeManager.Theme.MODERN_DARK.name());
        try { return ThemeManager.Theme.valueOf(saved); } catch (IllegalArgumentException e) { return ThemeManager.Theme.MODERN_DARK; }
    }

    public void syncThemeSelectors(ThemeManager.Theme theme) {
        topToolbarView.setSelectedTheme(theme);
        menuBarView.setSelectedTheme(theme);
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
                        topToolbarView.setPixelateSelected(editConfig.isPixelateEnabled());
                        canvasView.setPixelateMode(editConfig.isPixelateEnabled());
                        inspectorView.getImageEditPanel().syncFromConfig();
                        inspectorView.getLayerPanel().refresh();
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
        topToolbarView.setPixelateSelected(editConfig.isPixelateEnabled());
        canvasView.setPixelateMode(editConfig.isPixelateEnabled());
        toolOptionsBar.updateForTool(activeTool, editConfig.isPixelateEnabled());
        inspectorView.getImageEditPanel().syncFromConfig();
        inspectorView.getPixelControlPanel().syncUIFromConfig();

        // 2. 表示状態・自動フィット・リアルタイム反映・タブ位置を復元
        boolean savedAutoFit = prefs.getBoolean(PREF_KEY_AUTO_FIT, false);
        canvasView.setAutoFit(savedAutoFit);
        topToolbarView.setAutoFitSelected(savedAutoFit);
        menuBarView.setAutoFitSelected(savedAutoFit);

        boolean savedGrid = SettingsPersistence.getSavedShowGrid();
        canvasView.setShowGrid(savedGrid);
        topToolbarView.setGridSelected(savedGrid);
        menuBarView.setGridSelected(savedGrid);

        try {
            CanvasView.DisplayMode savedMode = CanvasView.DisplayMode.valueOf(SettingsPersistence.getSavedDisplayMode());
            canvasView.setDisplayMode(savedMode);
            topToolbarView.setSelectedDisplayMode(savedMode);
            menuBarView.setSelectedDisplayMode(savedMode);
        } catch (Exception ignored) {}

        inspectorView.getPixelControlPanel().setAutoApplySelected(SettingsPersistence.getSavedAutoApply());
        inspectorView.selectTabIndex(SettingsPersistence.getSavedTabIndex());

        // 3. 前回ディレクトリ・最終ファイル復元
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
                    documentModel.setSoloActiveLayer(true);

                    dirtyComposite = true;
                    dirtyEdit = true;
                    inspectorView.getLayerPanel().refresh();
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
            prefs.put(PREF_KEY_LAST_FILE, file.getAbsolutePath());
            if (file.getParentFile() != null) prefs.put(PREF_KEY_LAST_DIR, file.getParentFile().getAbsolutePath());

            documentModel.loadSingleImage(img, file.getName());
            dirtyComposite = true;
            dirtyEdit = true;
            inspectorView.getLayerPanel().refresh();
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

    /**
     * ステージ別キャッシュを活用した高速レンダリングパイプライン。
     * Stage 1: マルチレイヤー合成 (dirtyComposite時のみ)
     * Stage 2: 変形・色調補正・フィルター (dirtyEdit時のみ)
     * Stage 3: Pixel化 (Pixel化ON時のみ。OFFならStage2結果をそのまま表示)
     */
    private void runRenderPipeline(boolean fitAfterRender) {
        if (!documentModel.hasDocument()) return;

        long generation = renderGeneration.incrementAndGet();
        statusBarView.setBusy(true);

        boolean needComposite = dirtyComposite || cachedCompositeDoc == null;
        boolean needEdit = needComposite || dirtyEdit || cachedEditedDoc == null;
        dirtyComposite = false;
        dirtyEdit = false;

        ImageEditConfig editSnap = editConfig.copy();
        PixelConfig pixelSnap = pixelConfig.copy();

        // マルチレイヤー合成はモデルスレッド安全のためここでスナップショット実行（1枚時はゼロコスト）
        BufferedImage preComposite = needComposite ? documentModel.compositeAllLayers() : cachedCompositeDoc;

        renderExecutor.submit(() -> {
            if (generation != renderGeneration.get()) return;

            BufferedImage comp = preComposite;
            cachedCompositeDoc = comp;

            BufferedImage edited;
            if (needEdit) {
                edited = ImageEditProcessor.process(comp, editSnap);
                cachedEditedDoc = edited;
            } else {
                edited = cachedEditedDoc;
            }

            if (generation != renderGeneration.get()) return;

            BufferedImage finalOutput;
            if (editSnap.isPixelateEnabled()) {
                finalOutput = PixelConverter.convert(edited, pixelSnap);
            } else {
                finalOutput = ImageEditProcessor.applyBasicBCS(edited, pixelSnap.getBrightness(), pixelSnap.getContrast(), pixelSnap.getSaturation());
            }

            Platform.runLater(() -> {
                if (generation != renderGeneration.get()) return;
                layerManager.setSourceImage(comp);
                layerManager.setPixelatedImage(finalOutput);
                canvasView.invalidateImageCache();
                syncHistoryAndUndoUI();

                statusBarView.setImageDimensions(comp.getWidth(), comp.getHeight(), finalOutput.getWidth(), finalOutput.getHeight());
                statusBarView.setBusy(false);
                statusBarView.setStatus(editSnap.isPixelateEnabled()
                    ? String.format("ドット絵変換完了 (%d × %d px)", finalOutput.getWidth(), finalOutput.getHeight())
                    : String.format("画像編集プレビュー (%d × %d px)", finalOutput.getWidth(), finalOutput.getHeight()));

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
