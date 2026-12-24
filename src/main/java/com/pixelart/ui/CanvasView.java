package com.pixelart.ui;

import com.pixelart.model.BrushSettings;
import com.pixelart.model.DocumentModel;
import com.pixelart.model.GuideConfig;
import com.pixelart.model.ImageLayer;
import com.pixelart.model.LayerManager;
import com.pixelart.model.TextStamp;
import javafx.animation.AnimationTimer;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.awt.image.BufferedImage;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class CanvasView extends StackPane {

    public enum DisplayMode {
        PIXEL("結果"),
        ORIGINAL("元画像"),
        SPLIT("分割比較");

        private final String label;
        DisplayMode(String label) { this.label = label; }
        public String getLabel() { return label; }
    }

    @FunctionalInterface
    public interface HoverPixelListener {
        void onHoverPixel(int x, int y, Integer argb);
    }

    @FunctionalInterface
    public interface CropListener {
        void onCropRectChanged(int x, int y, int w, int h);
    }

    @FunctionalInterface
    public interface StampPlaceListener {
        void onStampPlaced(TextStamp stamp, int dispX, int dispY, int docX, int docY);
    }

    private final Canvas canvas;
    private final LayerManager layerManager;
    private final DocumentModel documentModel;
    private final VBox emptyStateBox;
    private GuideConfig guideConfig = new GuideConfig();
    private double antsPhase = 0.0;
    private long lastAntsNanos = 0L;
    private final AnimationTimer antsTimer;

    private double scale = 1.0;
    private double translateX = 0.0;
    private double translateY = 0.0;

    private boolean showGrid = false;
    private boolean autoFit = false;
    private boolean pixelateMode = true;
    private DisplayMode displayMode = DisplayMode.PIXEL;
    private RetouchToolbarView.ToolMode toolMode = RetouchToolbarView.ToolMode.PAN;
    private Color drawColor = Color.web("#111118");

    // ツールオプション
    private BrushSettings penBrushSettings = new BrushSettings();
    private BrushSettings eraserBrushSettings = new BrushSettings();
    private int brushSize = 4; // 図形線幅用
    private int wandTolerance = 25;
    private int bucketTolerance = 0;
    private boolean bucketContiguous = true;
    private double cropAspectRatio = 0.0; // 0 = 自由
    private boolean cropSnapToPixel = true;
    private String shapeType = "RECT";
    private boolean shapeFilled = false;
    private boolean shapePixelArtMode = true;
    private TextStamp pendingStamp = null;
    private double stampScale = 1.0;
    private int stampRotationDeg = 0;

    // グラデーション設定参照用サプライヤ
    private java.util.function.Supplier<Color> gradientEndColorSupplier = () -> Color.web("#38BDF8");
    private java.util.function.BooleanSupplier gradientDitherSupplier = () -> true;

    // インタラクション状態
    private double splitRatio = 0.5;
    private boolean draggingSplit = false;
    private boolean panning = false;
    private boolean drawingPixelRetouch = false;
    private boolean drawingDocBrush = false;
    private boolean draggingCrop = false;
    private int cropDragHandle = -1; // -1=新規, 0=TL, 1=TR, 2=BL, 3=BR
    private boolean draggingSelect = false;
    private boolean draggingLasso = false;
    private final java.util.List<int[]> lassoPoints = new java.util.ArrayList<>();
    private boolean draggingShape = false;
    private boolean draggingGradient = false;
    private boolean draggingMoveLayer = false;
    private int moveLayerLastX, moveLayerLastY;
    private boolean moveLayerMoved = false;
    private double lastMouseX = -1, lastMouseY = -1;

    private int lastDrawPx = -1;
    private int lastDrawPy = -1;
    private int hoverPx = -1;
    private int hoverPy = -1;

    // ドラッグ枠（ドキュメント座標）
    private int dragOriginDocX, dragOriginDocY;
    private int dragCurrDocX, dragCurrDocY;
    private int[] pendingCropRect; // [x, y, w, h] in doc coords

    private double dragStartX, dragStartY;
    private double startTranslateX, startTranslateY;

    private BufferedImage cachedCompositedRef;
    private Image cachedCompositedFx;
    private BufferedImage cachedSourceRef;
    private Image cachedSourceFx;

    private Consumer<Double> zoomChangeListener;
    private Consumer<Boolean> autoFitChangeListener;
    private HoverPixelListener hoverPixelListener;
    private Runnable onOpenFileRequest;
    private Runnable onRetouchChanged;
    private Runnable onDocumentMutated;
    private Consumer<Color> onColorPicked;
    private BiConsumer<Integer, Integer> onTextPlacementRequested;
    private StampPlaceListener onStampPlaced;
    private Runnable onStampCancelled;
    private CropListener onCropChanged;

    public CanvasView(LayerManager layerManager, DocumentModel documentModel) {
        this.layerManager = layerManager;
        this.documentModel = documentModel;
        this.canvas = new Canvas(800, 600);

        getStyleClass().add("canvas-container");
        setAlignment(Pos.CENTER);
        setMinSize(200, 200);

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        emptyStateBox = createEmptyStateBox();
        getChildren().addAll(canvas, emptyStateBox);

        widthProperty().addListener((obs, oldW, newW) -> {
            canvas.setWidth(Math.max(1, newW.doubleValue()));
            if (autoFit) {
                fitToScreen();
            } else {
                redraw();
            }
        });
        heightProperty().addListener((obs, oldH, newH) -> {
            canvas.setHeight(Math.max(1, newH.doubleValue()));
            if (autoFit) {
                fitToScreen();
            } else {
                redraw();
            }
        });

        canvas.setOnScroll(this::handleScroll);
        canvas.setOnMousePressed(this::handleMousePressed);
        canvas.setOnMouseDragged(this::handleMouseDragged);
        canvas.setOnMouseReleased(this::handleMouseReleased);
        canvas.setOnMouseMoved(this::handleMouseMoved);
        canvas.setOnMouseExited(e -> {
            hoverPx = -1;
            hoverPy = -1;
            lastMouseX = -1;
            lastMouseY = -1;
            if (toolMode != RetouchToolbarView.ToolMode.PAN || guideConfig.isShowRuler()) redraw();
            if (hoverPixelListener != null) hoverPixelListener.onHoverPixel(-1, -1, null);
        });

        antsTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!documentModel.hasSelection()) return;
                if (now - lastAntsNanos >= 120_000_000L) {
                    lastAntsNanos = now;
                    antsPhase = (antsPhase + 2.0) % 10.0;
                    redraw();
                }
            }
        };
        antsTimer.start();

        redraw();
    }

    private VBox createEmptyStateBox() {
        VBox box = new VBox(14);
        box.setAlignment(Pos.CENTER);
        box.setMaxSize(460, 300);
        box.getStyleClass().add("drop-zone");

        StackPane iconCircle = new StackPane(Icons.create(Icons.IMAGE_UPLOAD, 36));
        iconCircle.getStyleClass().add("drop-zone-icon");

        Label title = new Label("画像をここにドラッグ＆ドロップ");
        title.getStyleClass().add("drop-zone-title");

        Label subtitle = new Label("画像編集＆ドット絵変換  ・  Ctrl+V でクリップボードから貼付");
        subtitle.getStyleClass().add("drop-zone-subtitle");

        Button openBtn = new Button("ファイルを選択して開く");
        openBtn.setGraphic(Icons.create(Icons.FOLDER_OPEN, 15));
        openBtn.getStyleClass().add("primary-button");
        openBtn.setOnAction(e -> {
            if (onOpenFileRequest != null) onOpenFileRequest.run();
        });

        box.getChildren().addAll(iconCircle, title, subtitle, openBtn);
        return box;
    }

    public void setDragActive(boolean active) {
        if (active) {
            if (!emptyStateBox.getStyleClass().contains("drop-zone-active")) emptyStateBox.getStyleClass().add("drop-zone-active");
            if (!getStyleClass().contains("canvas-drag-active")) getStyleClass().add("canvas-drag-active");
        } else {
            emptyStateBox.getStyleClass().remove("drop-zone-active");
            getStyleClass().remove("canvas-drag-active");
        }
    }

    public void invalidateImageCache() {
        cachedCompositedRef = null;
        cachedCompositedFx = null;
        cachedSourceRef = null;
        cachedSourceFx = null;
    }

    private Image getCompositedFxImage(BufferedImage composited) {
        if (composited == null) return null;
        if (composited != cachedCompositedRef || cachedCompositedFx == null) {
            cachedCompositedRef = composited;
            cachedCompositedFx = SwingFXUtils.toFXImage(composited, null);
        }
        return cachedCompositedFx;
    }

    private Image getSourceFxImage(BufferedImage source) {
        if (source == null) return null;
        if (source != cachedSourceRef || cachedSourceFx == null) {
            cachedSourceRef = source;
            cachedSourceFx = SwingFXUtils.toFXImage(source, null);
        }
        return cachedSourceFx;
    }

    public void redraw() {
        double cw = canvas.getWidth();
        double ch = canvas.getHeight();
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, cw, ch);

        BufferedImage composited = layerManager.getCompositedImage();
        BufferedImage source = layerManager.getLayer1Source();

        boolean hasImage = (composited != null || source != null);
        emptyStateBox.setVisible(!hasImage);
        emptyStateBox.setManaged(!hasImage);
        if (!hasImage) return;

        int imgW = composited != null ? composited.getWidth() : source.getWidth();
        int imgH = composited != null ? composited.getHeight() : source.getHeight();

        double drawW = imgW * scale;
        double drawH = imgH * scale;
        double drawX = (cw - drawW) / 2.0 + translateX;
        double drawY = (ch - drawH) / 2.0 + translateY;

        g.save();
        g.setFill(Color.rgb(0, 0, 0, 0.32));
        g.fillRect(drawX + 6, drawY + 6, drawW, drawH);

        g.beginPath();
        g.rect(drawX, drawY, drawW, drawH);
        g.clip();

        drawCheckerboard(g, drawX, drawY, drawW, drawH);

        Image pixelFx = getCompositedFxImage(composited);
        Image sourceFx = getSourceFxImage(source);

        // 3x3 シームレスタイルプレビュー（キャンバス外側に周囲8枚を描画）
        if (guideConfig.isShowTilePreview() && pixelFx != null && displayMode != DisplayMode.ORIGINAL) {
            g.restore(); // 一旦クリップ解除して周囲8タイルを描画
            g.save();
            g.setGlobalAlpha(0.55);
            g.setImageSmoothing(!pixelateMode);
            for (int ty = -1; ty <= 1; ty++) {
                for (int tx = -1; tx <= 1; tx++) {
                    if (tx == 0 && ty == 0) continue;
                    g.drawImage(pixelFx, drawX + tx * drawW, drawY + ty * drawH, drawW, drawH);
                }
            }
            g.restore();
            g.save();
            g.beginPath();
            g.rect(drawX, drawY, drawW, drawH);
            g.clip();
            drawCheckerboard(g, drawX, drawY, drawW, drawH);
        }

        // オニオンスキン（直前レイヤーを半透明で下に透かし表示）
        if (guideConfig.isShowOnionSkin() && documentModel.getLayers().size() > 1) {
            int prevIdx = documentModel.getActiveLayerIndex() - 1;
            if (prevIdx >= 0 && prevIdx < documentModel.getLayers().size()) {
                BufferedImage prevImg = documentModel.getLayers().get(prevIdx).getImage();
                if (prevImg != null) {
                    g.save();
                    g.setGlobalAlpha(0.28);
                    g.setImageSmoothing(!pixelateMode);
                    g.drawImage(SwingFXUtils.toFXImage(prevImg, null), drawX, drawY, drawW, drawH);
                    g.restore();
                }
            }
        }

        if (displayMode == DisplayMode.ORIGINAL && sourceFx != null) {
            g.setImageSmoothing(true);
            g.drawImage(sourceFx, drawX, drawY, drawW, drawH);
        } else if (displayMode == DisplayMode.SPLIT && sourceFx != null && pixelFx != null) {
            double splitX = drawX + drawW * splitRatio;
            g.save();
            g.beginPath();
            g.rect(drawX, drawY, Math.max(0, splitX - drawX), drawH);
            g.clip();
            g.setImageSmoothing(true);
            g.drawImage(sourceFx, drawX, drawY, drawW, drawH);
            g.restore();

            g.save();
            g.beginPath();
            g.rect(splitX, drawY, Math.max(0, (drawX + drawW) - splitX), drawH);
            g.clip();
            g.setImageSmoothing(!pixelateMode);
            g.drawImage(pixelFx, drawX, drawY, drawW, drawH);
            g.restore();
        } else if (pixelFx != null) {
            g.setImageSmoothing(!pixelateMode);
            g.drawImage(pixelFx, drawX, drawY, drawW, drawH);
        }

        // ピクセルグリッド
        if (showGrid && displayMode != DisplayMode.ORIGINAL && scale >= 4.0) {
            drawPixelGrid(g, drawX, drawY, drawW, drawH, imgW, imgH);
        }

        // ガイド（カスタムグリッド・中央線・三分割線）
        drawGuideOverlays(g, drawX, drawY, drawW, drawH);

        // 選択範囲オーバーレイ
        if (documentModel.hasSelection()) {
            drawSelectionOverlay(g, drawX, drawY, drawW, drawH);
        }

        // 矩形選択ドラッグ中プレビュー
        if (draggingSelect) {
            drawDocRectOverlay(g, drawX, drawY, drawW, drawH, dragOriginDocX, dragOriginDocY, dragCurrDocX, dragCurrDocY, Color.CYAN, true);
        }

        // なげなわドラッグ中プレビュー
        if (draggingLasso && lassoPoints.size() >= 2) {
            drawLassoPreview(g, drawX, drawY, drawW, drawH);
        }

        // グラデーションドラッグ中プレビュー
        if (draggingGradient) {
            drawGradientPreview(g, drawX, drawY, drawW, drawH);
        }

        // 図形ドラッグ中プレビュー
        if (draggingShape) {
            drawShapePreview(g, drawX, drawY, drawW, drawH);
        }

        // クロップオーバーレイ
        if (pendingCropRect != null && pendingCropRect[2] > 0 && pendingCropRect[3] > 0) {
            drawCropOverlay(g, drawX, drawY, drawW, drawH, pendingCropRect);
        }

        // 対称描画ガイド線（ペン・消しゴム選択時）
        if ((toolMode == RetouchToolbarView.ToolMode.PEN || toolMode == RetouchToolbarView.ToolMode.ERASER)
            && getActiveBrushSettings().getSymmetry() != BrushSettings.SymmetryMode.NONE
            && displayMode != DisplayMode.ORIGINAL) {
            drawSymmetryGuides(g, drawX, drawY, drawW, drawH);
        }

        // ブラシ / 1ドットハイライト（ペン・消しゴム・塗りつぶし・スポイト）
        if (pendingStamp == null
            && (toolMode == RetouchToolbarView.ToolMode.PEN || toolMode == RetouchToolbarView.ToolMode.ERASER
                || toolMode == RetouchToolbarView.ToolMode.BUCKET || toolMode == RetouchToolbarView.ToolMode.EYEDROPPER)
            && displayMode != DisplayMode.ORIGINAL
            && hoverPx >= 0 && hoverPx < imgW && hoverPy >= 0 && hoverPy < imgH) {
            drawBrushCursorPreview(g, drawX, drawY, drawW, drawH, imgW, imgH);
        }

        // テキストスタンプ配置プレビュー（カーソル追従）
        if (pendingStamp != null && pendingStamp.getFxImage() != null
            && displayMode != DisplayMode.ORIGINAL
            && hoverPx >= 0 && hoverPx < imgW && hoverPy >= 0 && hoverPy < imgH) {
            drawStampPreview(g, drawX, drawY, drawW, drawH);
        }

        g.restore();

        g.setStroke(Color.rgb(255, 255, 255, 0.22));
        g.setLineWidth(1.0);
        g.strokeRect(drawX - 0.5, drawY - 0.5, drawW + 1.0, drawH + 1.0);

        if (displayMode == DisplayMode.SPLIT && sourceFx != null && pixelFx != null) {
            drawSplitOverlay(g, drawX, drawY, drawW, drawH);
        } else if (displayMode == DisplayMode.ORIGINAL && sourceFx != null) {
            drawCornerBadge(g, Math.max(14, drawX + 10), Math.max(14, drawY + 10), "元画像");
        }

        // 定規（ルーラー）
        if (guideConfig.isShowRuler()) {
            drawRulers(g, drawX, drawY, drawW, drawH);
        }

        // 小窓ナビゲーター（右下）
        if (guideConfig.isShowNavigator() && pixelFx != null) {
            drawNavigator(g, pixelFx, drawX, drawY, drawW, drawH);
        }
    }

    private void drawGuideOverlays(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        int docW = Math.max(1, documentModel.getWidth());
        int docH = Math.max(1, documentModel.getHeight());
        if (guideConfig.isShowCustomGrid()) {
            int step = Math.max(2, guideConfig.getCustomGridSize());
            double sx = (step / (double) docW) * drawW;
            double sy = (step / (double) docH) * drawH;
            if (sx >= 4.0 && sy >= 4.0) {
                g.setStroke(Color.rgb(56, 189, 248, 0.32));
                g.setLineWidth(1.0);
                for (double x = drawX + sx; x < drawX + drawW; x += sx) g.strokeLine(x, drawY, x, drawY + drawH);
                for (double y = drawY + sy; y < drawY + drawH; y += sy) g.strokeLine(drawX, y, drawX + drawW, y);
            }
        }
        if (guideConfig.isShowCenterLines()) {
            g.setStroke(Color.rgb(244, 63, 94, 0.65));
            g.setLineWidth(1.2);
            g.setLineDashes(6, 4);
            g.strokeLine(drawX + drawW / 2.0, drawY, drawX + drawW / 2.0, drawY + drawH);
            g.strokeLine(drawX, drawY + drawH / 2.0, drawX + drawW, drawY + drawH / 2.0);
            g.setLineDashes(null);
        }
        if (guideConfig.isShowRuleOfThirds()) {
            g.setStroke(Color.rgb(250, 204, 21, 0.55));
            g.setLineWidth(1.0);
            g.setLineDashes(4, 4);
            for (int i = 1; i <= 2; i++) {
                double rx = drawX + drawW * i / 3.0;
                double ry = drawY + drawH * i / 3.0;
                g.strokeLine(rx, drawY, rx, drawY + drawH);
                g.strokeLine(drawX, ry, drawX + drawW, ry);
            }
            g.setLineDashes(null);
        }
    }

    private void drawRulers(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        double cw = canvas.getWidth(), ch = canvas.getHeight();
        double rSize = 20;
        g.save();
        g.setFill(Color.rgb(24, 28, 38, 0.88));
        g.fillRect(0, 0, cw, rSize);
        g.fillRect(0, 0, rSize, ch);
        g.setStroke(Color.rgb(148, 163, 184, 0.55));
        g.setLineWidth(1.0);
        g.strokeLine(0, rSize, cw, rSize);
        g.strokeLine(rSize, 0, rSize, ch);

        int docW = Math.max(1, documentModel.getWidth());
        int docH = Math.max(1, documentModel.getHeight());
        double pxPerDoc = drawW / docW;
        int tickStep = pxPerDoc >= 8 ? 10 : (pxPerDoc >= 2 ? 50 : (pxPerDoc >= 0.5 ? 100 : 250));

        g.setFill(Color.rgb(226, 232, 240, 0.9));
        g.setFont(Font.font("Segoe UI", 9.5));
        for (int x = 0; x <= docW; x += tickStep) {
            double sx = drawX + x * pxPerDoc;
            if (sx < rSize || sx > cw) continue;
            g.strokeLine(sx, rSize - 6, sx, rSize);
            g.fillText(String.valueOf(x), sx + 2, 11);
        }
        double pyPerDoc = drawH / docH;
        for (int y = 0; y <= docH; y += tickStep) {
            double sy = drawY + y * pyPerDoc;
            if (sy < rSize || sy > ch) continue;
            g.strokeLine(rSize - 6, sy, rSize, sy);
        }
        if (lastMouseX >= rSize) {
            g.setStroke(Color.web("#F43F5E"));
            g.strokeLine(lastMouseX, 0, lastMouseX, rSize);
        }
        if (lastMouseY >= rSize) {
            g.setStroke(Color.web("#F43F5E"));
            g.strokeLine(0, lastMouseY, rSize, lastMouseY);
        }
        g.restore();
    }

    private void drawNavigator(GraphicsContext g, Image img, double drawX, double drawY, double drawW, double drawH) {
        double cw = canvas.getWidth(), ch = canvas.getHeight();
        double maxNav = 136;
        double ratio = Math.min(maxNav / img.getWidth(), maxNav / img.getHeight());
        double nw = Math.max(36, img.getWidth() * ratio);
        double nh = Math.max(36, img.getHeight() * ratio);
        double nx = cw - nw - 14;
        double ny = ch - nh - 14;

        g.save();
        g.setFill(Color.rgb(15, 18, 26, 0.86));
        g.fillRoundRect(nx - 5, ny - 5, nw + 10, nh + 10, 6, 6);
        g.setStroke(Color.rgb(148, 163, 184, 0.6));
        g.setLineWidth(1.0);
        g.strokeRoundRect(nx - 5, ny - 5, nw + 10, nh + 10, 6, 6);
        g.setImageSmoothing(false);
        g.drawImage(img, nx, ny, nw, nh);

        // 現在の表示ビューポート枠
        double vx0 = Math.max(0, (0 - drawX) / drawW);
        double vy0 = Math.max(0, (0 - drawY) / drawH);
        double vx1 = Math.min(1, (cw - drawX) / drawW);
        double vy1 = Math.min(1, (ch - drawY) / drawH);
        g.setStroke(Color.web("#F43F5E"));
        g.setLineWidth(1.6);
        g.strokeRect(nx + vx0 * nw, ny + vy0 * nh, Math.max(4, (vx1 - vx0) * nw), Math.max(4, (vy1 - vy0) * nh));
        g.restore();
    }

    private void drawLassoPreview(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        int n = lassoPoints.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = drawX + (lassoPoints.get(i)[0] / (double) dw) * drawW;
            ys[i] = drawY + (lassoPoints.get(i)[1] / (double) dh) * drawH;
        }
        g.save();
        g.setFill(Color.rgb(56, 189, 248, 0.18));
        g.fillPolygon(xs, ys, n);
        g.setStroke(Color.WHITE);
        g.setLineWidth(1.6);
        g.setLineDashes(5, 3);
        g.strokePolyline(xs, ys, n);
        g.setLineDashes(null);
        g.restore();
    }

    private void drawGradientPreview(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        double sx0 = drawX + (dragOriginDocX / (double) dw) * drawW;
        double sy0 = drawY + (dragOriginDocY / (double) dh) * drawH;
        double sx1 = drawX + (dragCurrDocX / (double) dw) * drawW;
        double sy1 = drawY + (dragCurrDocY / (double) dh) * drawH;
        g.save();
        g.setStroke(Color.BLACK);
        g.setLineWidth(3.0);
        g.strokeLine(sx0, sy0, sx1, sy1);
        g.setStroke(Color.WHITE);
        g.setLineWidth(1.5);
        g.strokeLine(sx0, sy0, sx1, sy1);
        g.setFill(drawColor);
        g.fillOval(sx0 - 5, sy0 - 5, 10, 10);
        g.setFill(gradientEndColorSupplier.get());
        g.fillOval(sx1 - 5, sy1 - 5, 10, 10);
        g.restore();
    }

    private void drawStampPreview(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        Image fx = pendingStamp.getFxImage();
        if (fx == null) return;
        double cx = drawX + (hoverPx + 0.5) * scale;
        double cy = drawY + (hoverPy + 0.5) * scale;

        double pw, ph;
        if (pendingStamp.isPixelMode()) {
            pw = fx.getWidth() * scale * stampScale;
            ph = fx.getHeight() * scale * stampScale;
        } else {
            double docToView = documentModel.hasDocument() ? (drawW / documentModel.getWidth()) : scale;
            pw = fx.getWidth() * docToView * stampScale;
            ph = fx.getHeight() * docToView * stampScale;
        }

        g.save();
        g.translate(cx, cy);
        g.rotate(stampRotationDeg);
        g.setGlobalAlpha(0.78);
        g.setImageSmoothing(!pendingStamp.isPixelMode());
        g.drawImage(fx, -pw / 2.0, -ph / 2.0, pw, ph);
        g.setGlobalAlpha(1.0);
        g.setStroke(Color.web("#38BDF8"));
        g.setLineWidth(1.4);
        g.setLineDashes(5, 3);
        g.strokeRect(-pw / 2.0, -ph / 2.0, pw, ph);
        g.setLineDashes(null);
        g.restore();
    }

    private BrushSettings getActiveBrushSettings() {
        return toolMode == RetouchToolbarView.ToolMode.ERASER ? eraserBrushSettings : penBrushSettings;
    }

    private void drawSymmetryGuides(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        BrushSettings.SymmetryMode sym = getActiveBrushSettings().getSymmetry();
        g.save();
        g.setStroke(Color.rgb(56, 189, 248, 0.72));
        g.setLineWidth(1.2);
        g.setLineDashes(6, 4);
        if (sym == BrushSettings.SymmetryMode.HORIZONTAL || sym == BrushSettings.SymmetryMode.QUAD) {
            double mx = drawX + drawW / 2.0;
            g.strokeLine(mx, drawY, mx, drawY + drawH);
        }
        if (sym == BrushSettings.SymmetryMode.VERTICAL || sym == BrushSettings.SymmetryMode.QUAD) {
            double my = drawY + drawH / 2.0;
            g.strokeLine(drawX, my, drawX + drawW, my);
        }
        g.setLineDashes(null);
        g.restore();
    }

    private void drawBrushCursorPreview(GraphicsContext g, double drawX, double drawY, double drawW, double drawH, int imgW, int imgH) {
        boolean isBrushTool = (toolMode == RetouchToolbarView.ToolMode.PEN || toolMode == RetouchToolbarView.ToolMode.ERASER);
        BrushSettings activeBrush = getActiveBrushSettings();
        int sz = isBrushTool ? activeBrush.getSize() : 1;

        double cx = drawX + (hoverPx + 0.5) * scale;
        double cy = drawY + (hoverPy + 0.5) * scale;

        if (sz <= 1) {
            double hx = drawX + hoverPx * scale;
            double hy = drawY + hoverPy * scale;
            g.setStroke(Color.BLACK);
            g.setLineWidth(2.0);
            g.strokeRect(hx + 0.5, hy + 0.5, Math.max(1, scale - 1), Math.max(1, scale - 1));
            g.setStroke(Color.WHITE);
            g.setLineWidth(1.0);
            g.strokeRect(hx + 1.5, hy + 1.5, Math.max(1, scale - 3), Math.max(1, scale - 3));
            return;
        }

        double diam = sz * scale;
        double rx = cx - diam / 2.0;
        double ry = cy - diam / 2.0;
        boolean square = (activeBrush.getBrushType() == BrushSettings.BrushType.SQUARE);

        g.setStroke(Color.rgb(0, 0, 0, 0.75));
        g.setLineWidth(2.2);
        if (square) g.strokeRect(rx, ry, diam, diam);
        else g.strokeOval(rx, ry, diam, diam);

        g.setStroke(Color.WHITE);
        g.setLineWidth(1.1);
        if (square) g.strokeRect(rx, ry, diam, diam);
        else g.strokeOval(rx, ry, diam, diam);
    }

    private void drawSelectionOverlay(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        boolean[][] mask = documentModel.getSelectionMask();
        int dw = documentModel.getWidth();
        int dh = documentModel.getHeight();
        if (mask == null || dw <= 0 || dh <= 0) return;

        // 負荷を抑えるため描画解像度に合わせてステップ間引き描画
        int step = Math.max(1, (int) Math.ceil(Math.max(dw / 220.0, dh / 220.0)));
        double cellW = (drawW / dw) * step;
        double cellH = (drawH / dh) * step;

        int minX = dw, minY = dh, maxX = -1, maxY = -1;
        g.setFill(Color.rgb(56, 189, 248, 0.22));
        for (int y = 0; y < dh; y += step) {
            for (int x = 0; x < dw; x += step) {
                if (mask[y][x]) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                    g.fillRect(drawX + (x / (double) dw) * drawW, drawY + (y / (double) dh) * drawH, Math.max(1, cellW), Math.max(1, cellH));
                }
            }
        }
        if (maxX >= minX && maxY >= minY) {
            double bx = drawX + (minX / (double) dw) * drawW;
            double by = drawY + (minY / (double) dh) * drawH;
            double bw = Math.max(cellW, ((maxX - minX + step) / (double) dw) * drawW);
            double bh = Math.max(cellH, ((maxY - minY + step) / (double) dh) * drawH);
            g.save();
            g.setLineWidth(1.5);
            g.setStroke(Color.BLACK);
            g.setLineDashes(5, 5);
            g.setLineDashOffset(antsPhase);
            g.strokeRect(bx, by, bw, bh);
            g.setStroke(Color.WHITE);
            g.setLineDashOffset(antsPhase + 5.0);
            g.strokeRect(bx, by, bw, bh);
            g.setLineDashes(null);
            g.restore();
        }
    }

    private void drawCropOverlay(GraphicsContext g, double drawX, double drawY, double drawW, double drawH, int[] rect) {
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        double rx = drawX + (rect[0] / (double) dw) * drawW;
        double ry = drawY + (rect[1] / (double) dh) * drawH;
        double rw = (rect[2] / (double) dw) * drawW;
        double rh = (rect[3] / (double) dh) * drawH;

        // 枠外を暗くする
        g.setFill(Color.rgb(0, 0, 0, 0.55));
        g.fillRect(drawX, drawY, drawW, Math.max(0, ry - drawY));
        g.fillRect(drawX, ry + rh, drawW, Math.max(0, (drawY + drawH) - (ry + rh)));
        g.fillRect(drawX, ry, Math.max(0, rx - drawX), rh);
        g.fillRect(rx + rw, ry, Math.max(0, (drawX + drawW) - (rx + rw)), rh);

        // 三分割ガイド線
        g.setStroke(Color.rgb(255, 255, 255, 0.35));
        g.setLineWidth(1.0);
        g.strokeLine(rx + rw / 3.0, ry, rx + rw / 3.0, ry + rh);
        g.strokeLine(rx + 2 * rw / 3.0, ry, rx + 2 * rw / 3.0, ry + rh);
        g.strokeLine(rx, ry + rh / 3.0, rx + rw, ry + rh / 3.0);
        g.strokeLine(rx, ry + 2 * rh / 3.0, rx + rw, ry + 2 * rh / 3.0);

        // 外枠
        g.setStroke(Color.WHITE);
        g.setLineWidth(2.0);
        g.strokeRect(rx, ry, rw, rh);

        // 四隅ハンドル（ドラッグで微調整可能）
        double hs = 8.0;
        double[][] corners = {{rx, ry}, {rx + rw, ry}, {rx, ry + rh}, {rx + rw, ry + rh}};
        for (double[] c : corners) {
            g.setFill(Color.WHITE);
            g.fillRect(c[0] - hs / 2.0, c[1] - hs / 2.0, hs, hs);
            g.setStroke(Color.web("#0F172A"));
            g.setLineWidth(1.5);
            g.strokeRect(c[0] - hs / 2.0, c[1] - hs / 2.0, hs, hs);
        }

        String cropBadge = cropSnapToPixel
            ? String.format("ドット吸着 %d × %d px", rect[2], rect[3])
            : String.format("自由・非Pixel %d × %d px", rect[2], rect[3]);
        drawCornerBadge(g, rx + 6, Math.max(drawY + 6, ry - 26), cropBadge);
    }

    private void drawDocRectOverlay(GraphicsContext g, double drawX, double drawY, double drawW, double drawH,
                                    int x0, int y0, int x1, int y1, Color strokeColor, boolean dashed) {
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        double rx = drawX + (Math.min(x0, x1) / (double) dw) * drawW;
        double ry = drawY + (Math.min(y0, y1) / (double) dh) * drawH;
        double rw = (Math.abs(x1 - x0) / (double) dw) * drawW;
        double rh = (Math.abs(y1 - y0) / (double) dh) * drawH;

        g.setFill(Color.rgb(56, 189, 248, 0.18));
        g.fillRect(rx, ry, rw, rh);
        g.setStroke(strokeColor);
        g.setLineWidth(1.5);
        if (dashed) g.setLineDashes(6, 4);
        g.strokeRect(rx, ry, rw, rh);
        g.setLineDashes(null);
    }

    private void drawShapePreview(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        double sx0 = drawX + (dragOriginDocX / (double) dw) * drawW;
        double sy0 = drawY + (dragOriginDocY / (double) dh) * drawH;
        double sx1 = drawX + (dragCurrDocX / (double) dw) * drawW;
        double sy1 = drawY + (dragCurrDocY / (double) dh) * drawH;

        com.pixelart.processor.ShapeRenderer.drawFx(
            g, shapeType, sx0, sy0, sx1, sy1,
            drawColor, Math.max(1.5, brushSize * (drawW / dw)), shapeFilled
        );
    }

    private void drawCheckerboard(GraphicsContext g, double x, double y, double w, double h) {
        // Pixel化ON時はドット絵のピクセル境界(scale)に市松のマス目を完全整列させる
        double tile;
        if (pixelateMode && scale > 0.05) {
            int pixelStep = (scale >= 8.0) ? 1 : Math.max(1, (int) Math.ceil(8.0 / scale));
            tile = scale * pixelStep;
        } else {
            tile = 10.0;
        }

        double startX = Math.max(0, x), startY = Math.max(0, y);
        double endX = Math.min(canvas.getWidth(), x + w), endY = Math.min(canvas.getHeight(), y + h);

        g.setFill(Color.rgb(200, 204, 212));
        g.fillRect(startX, startY, endX - startX, endY - startY);

        g.setFill(Color.rgb(162, 168, 178));
        int colStart = (int) Math.floor((startX - x) / tile);
        int colEnd = (int) Math.ceil((endX - x) / tile);
        int rowStart = (int) Math.floor((startY - y) / tile);
        int rowEnd = (int) Math.ceil((endY - y) / tile);

        for (int row = rowStart; row < rowEnd; row++) {
            for (int col = colStart; col < colEnd; col++) {
                if (((row + col) & 1) == 1) {
                    g.fillRect(x + col * tile, y + row * tile, tile, tile);
                }
            }
        }
    }

    private void drawPixelGrid(GraphicsContext g, double drawX, double drawY, double drawW, double drawH, int imgW, int imgH) {
        double alpha = Math.min(0.45, (scale - 3.0) / 16.0);
        g.setStroke(Color.rgb(0, 0, 0, alpha));
        g.setLineWidth(1.0);

        double startX = Math.max(0, drawX), endX = Math.min(canvas.getWidth(), drawX + drawW);
        double startY = Math.max(0, drawY), endY = Math.min(canvas.getHeight(), drawY + drawH);

        int firstCol = Math.max(1, (int) Math.floor((startX - drawX) / scale));
        int lastCol = Math.min(imgW - 1, (int) Math.ceil((endX - drawX) / scale));
        int firstRow = Math.max(1, (int) Math.floor((startY - drawY) / scale));
        int lastRow = Math.min(imgH - 1, (int) Math.ceil((endY - drawY) / scale));

        for (int c = firstCol; c <= lastCol; c++) {
            double gx = Math.floor(drawX + c * scale) + 0.5;
            g.strokeLine(gx, startY, gx, endY);
        }
        for (int r = firstRow; r <= lastRow; r++) {
            double gy = Math.floor(drawY + r * scale) + 0.5;
            g.strokeLine(startX, gy, endX, gy);
        }
    }

    private void drawSplitOverlay(GraphicsContext g, double drawX, double drawY, double drawW, double drawH) {
        double splitX = drawX + drawW * splitRatio;
        double topY = Math.max(0, drawY);
        double bottomY = Math.min(canvas.getHeight(), drawY + drawH);

        g.setStroke(Color.rgb(0, 0, 0, 0.5));
        g.setLineWidth(4.0);
        g.strokeLine(splitX, topY, splitX, bottomY);

        g.setStroke(Color.WHITE);
        g.setLineWidth(2.0);
        g.strokeLine(splitX, topY, splitX, bottomY);

        double handleY = (topY + bottomY) / 2.0;
        g.setFill(Color.rgb(30, 32, 42, 0.92));
        g.fillOval(splitX - 14, handleY - 14, 28, 28);
        g.setStroke(Color.WHITE);
        g.setLineWidth(2.0);
        g.strokeOval(splitX - 14, handleY - 14, 28, 28);

        g.setStroke(Color.WHITE);
        g.setLineWidth(1.6);
        g.strokePolyline(new double[]{splitX - 4, splitX - 8, splitX - 4}, new double[]{handleY - 4, handleY, handleY + 4}, 3);
        g.strokePolyline(new double[]{splitX + 4, splitX + 8, splitX + 4}, new double[]{handleY - 4, handleY, handleY + 4}, 3);

        if (splitX - drawX > 72) drawCornerBadge(g, Math.max(12, drawX + 10), Math.max(12, drawY + 10), "元画像");
        if ((drawX + drawW) - splitX > 78) drawCornerBadge(g, Math.min(canvas.getWidth() - 82, drawX + drawW - 76), Math.max(12, drawY + 10), pixelateMode ? "ドット絵" : "編集後");
    }

    private void drawCornerBadge(GraphicsContext g, double x, double y, String text) {
        g.setFont(Font.font("Segoe UI", FontWeight.BOLD, 11));
        double width = Math.max(52, text.length() * 8.5 + 18);
        g.setFill(Color.rgb(15, 18, 28, 0.8));
        g.fillRoundRect(x, y, width, 22, 10, 10);
        g.setStroke(Color.rgb(255, 255, 255, 0.22));
        g.setLineWidth(1.0);
        g.strokeRoundRect(x, y, width, 22, 10, 10);
        g.setFill(Color.WHITE);
        g.fillText(text, x + 9, y + 15);
    }

    public void fitToScreen() {
        BufferedImage composited = layerManager.getCompositedImage();
        BufferedImage source = layerManager.getLayer1Source();
        if (composited == null && source == null) return;

        double containerW = getWidth() > 80 ? getWidth() - 48 : 700;
        double containerH = getHeight() > 80 ? getHeight() - 48 : 500;

        double imgW = composited != null ? composited.getWidth() : source.getWidth();
        double imgH = composited != null ? composited.getHeight() : source.getHeight();

        this.scale = Math.max(0.1, Math.min(64.0, Math.min(containerW / imgW, containerH / imgH)));
        this.translateX = 0.0;
        this.translateY = 0.0;
        redraw();
        notifyZoomChanged();
    }

    public void zoomIn() { disableAutoFitIfActive(); setScale(scale * 1.25); }
    public void zoomOut() { disableAutoFitIfActive(); setScale(scale / 1.25); }

    public void resetView() {
        disableAutoFitIfActive();
        this.scale = 1.0;
        this.translateX = 0.0;
        this.translateY = 0.0;
        redraw();
        notifyZoomChanged();
    }

    public void setAutoFit(boolean enabled) {
        this.autoFit = enabled;
        if (enabled) {
            fitToScreen();
        }
    }

    public boolean isAutoFit() { return autoFit; }

    private void disableAutoFitIfActive() {
        if (autoFit) {
            autoFit = false;
            if (autoFitChangeListener != null) {
                autoFitChangeListener.accept(false);
            }
        }
    }

    public void setScale(double newScale) {
        disableAutoFitIfActive();
        this.scale = Math.max(0.1, Math.min(64.0, newScale));
        redraw();
        notifyZoomChanged();
    }

    public double getScale() { return scale; }
    public void setShowGrid(boolean showGrid) { this.showGrid = showGrid; redraw(); }
    public boolean isShowGrid() { return showGrid; }
    public void setPixelateMode(boolean enabled) { this.pixelateMode = enabled; redraw(); }
    public void setDisplayMode(DisplayMode mode) { this.displayMode = mode != null ? mode : DisplayMode.PIXEL; redraw(); }
    public DisplayMode getDisplayMode() { return displayMode; }
    public void setToolMode(RetouchToolbarView.ToolMode mode) {
        this.toolMode = mode != null ? mode : RetouchToolbarView.ToolMode.PAN;
        if (this.toolMode != RetouchToolbarView.ToolMode.CROP) {
            pendingCropRect = null;
        }
        if (this.toolMode != RetouchToolbarView.ToolMode.TEXT) {
            pendingStamp = null;
        }
        redraw();
    }
    public void setDrawColor(Color color) { if (color != null) this.drawColor = color; }
    public void setBrushSettings(BrushSettings penSettings, BrushSettings eraserSettings) {
        if (penSettings != null) this.penBrushSettings = penSettings;
        if (eraserSettings != null) this.eraserBrushSettings = eraserSettings;
        redraw();
    }
    public void setBrushSize(int size) { this.brushSize = Math.max(1, Math.min(64, size)); }
    public void setWandTolerance(int tol) { this.wandTolerance = Math.max(0, Math.min(100, tol)); }
    public void setBucketTolerance(int tol) { this.bucketTolerance = Math.max(0, Math.min(100, tol)); }
    public void setBucketContiguous(boolean contiguous) { this.bucketContiguous = contiguous; }
    public void setCropAspectRatio(double ratio) { this.cropAspectRatio = Math.max(0.0, ratio); }
    public void setCropSnapToPixel(boolean snap) { this.cropSnapToPixel = snap; redraw(); }
    public void setGuideConfig(GuideConfig cfg) {
        if (cfg != null) {
            this.guideConfig = cfg;
            redraw();
        }
    }
    public void setShapeType(String type) { this.shapeType = type; }
    public void setShapeFilled(boolean filled) { this.shapeFilled = filled; }
    public void setShapePixelArtMode(boolean pixelArt) { this.shapePixelArtMode = pixelArt; }
    public void setGradientSuppliers(java.util.function.Supplier<Color> endColorSup, java.util.function.BooleanSupplier ditherSup) {
        this.gradientEndColorSupplier = endColorSup;
        this.gradientDitherSupplier = ditherSup;
    }

    public void setPendingStamp(TextStamp stamp) {
        this.pendingStamp = stamp;
        this.stampScale = 1.0;
        this.stampRotationDeg = 0;
        redraw();
    }
    public void rotatePendingStamp90() {
        if (pendingStamp != null) {
            stampRotationDeg = (stampRotationDeg + 90) % 360;
            redraw();
        }
    }
    public double getStampScale() { return stampScale; }
    public int getStampRotationDeg() { return stampRotationDeg; }
    public boolean hasPendingStamp() { return pendingStamp != null; }
    public void clearPendingStamp() {
        if (pendingStamp != null) {
            pendingStamp = null;
            redraw();
        }
    }

    public int[] getPendingCropRect() { return pendingCropRect; }
    public void clearPendingCropRect() { pendingCropRect = null; redraw(); }

    private int toArgb(Color c) {
        int a = (int) Math.round(c.getOpacity() * 255);
        int r = (int) Math.round(c.getRed() * 255);
        int g = (int) Math.round(c.getGreen() * 255);
        int b = (int) Math.round(c.getBlue() * 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private java.awt.Color toAwtColor(Color c) {
        return new java.awt.Color(
            (int) Math.round(c.getRed() * 255),
            (int) Math.round(c.getGreen() * 255),
            (int) Math.round(c.getBlue() * 255),
            (int) Math.round(c.getOpacity() * 255)
        );
    }

    private void notifyZoomChanged() {
        if (zoomChangeListener != null) zoomChangeListener.accept(scale);
    }

    private double[] getImageDrawRect() {
        BufferedImage composited = layerManager.getCompositedImage();
        BufferedImage source = layerManager.getLayer1Source();
        if (composited == null && source == null) return null;

        int imgW = composited != null ? composited.getWidth() : source.getWidth();
        int imgH = composited != null ? composited.getHeight() : source.getHeight();
        double drawW = imgW * scale;
        double drawH = imgH * scale;
        double drawX = (canvas.getWidth() - drawW) / 2.0 + translateX;
        double drawY = (canvas.getHeight() - drawH) / 2.0 + translateY;
        return new double[]{drawX, drawY, drawW, drawH, imgW, imgH};
    }

    private int[] toDisplayPixelCoords(double mouseX, double mouseY) {
        double[] rect = getImageDrawRect();
        if (rect == null) return null;
        int px = (int) Math.floor((mouseX - rect[0]) / scale);
        int py = (int) Math.floor((mouseY - rect[1]) / scale);
        if (px >= 0 && px < (int) rect[4] && py >= 0 && py < (int) rect[5]) {
            return new int[]{px, py};
        }
        return null;
    }

    private int[] toDocumentCoordsClamped(double mouseX, double mouseY) {
        double[] rect = getImageDrawRect();
        if (rect == null || !documentModel.hasDocument()) return null;
        double nx = (mouseX - rect[0]) / rect[2];
        double ny = (mouseY - rect[1]) / rect[3];
        int dx = Math.max(0, Math.min(documentModel.getWidth() - 1, (int) Math.floor(nx * documentModel.getWidth())));
        int dy = Math.max(0, Math.min(documentModel.getHeight() - 1, (int) Math.floor(ny * documentModel.getHeight())));
        return new int[]{dx, dy};
    }

    private boolean isNearSplitBar(double mouseX, double mouseY) {
        if (displayMode != DisplayMode.SPLIT) return false;
        double[] rect = getImageDrawRect();
        if (rect == null) return false;
        double splitX = rect[0] + rect[2] * splitRatio;
        return Math.abs(mouseX - splitX) <= 14.0 && mouseY >= rect[1] - 10 && mouseY <= rect[1] + rect[3] + 10;
    }

    private void handleScroll(ScrollEvent event) {
        if (pendingStamp != null) {
            double f = event.getDeltaY() > 0 ? 1.12 : (1.0 / 1.12);
            stampScale = Math.max(0.2, Math.min(6.0, stampScale * f));
            redraw();
            event.consume();
            return;
        }
        if (layerManager.getCompositedImage() == null && layerManager.getLayer1Source() == null) return;
        double oldScale = scale;
        double factor = event.getDeltaY() > 0 ? 1.18 : (1.0 / 1.18);
        double newScale = Math.max(0.1, Math.min(64.0, oldScale * factor));
        if (Math.abs(newScale - oldScale) > 1e-6) {
            disableAutoFitIfActive();
            double cx = canvas.getWidth() / 2.0;
            double cy = canvas.getHeight() / 2.0;
            double relX = event.getX() - (cx + translateX);
            double relY = event.getY() - (cy + translateY);
            double ratio = newScale / oldScale;
            translateX -= relX * (ratio - 1.0);
            translateY -= relY * (ratio - 1.0);
            scale = newScale;
            redraw();
            notifyZoomChanged();
        }
        event.consume();
    }

    private void handleMousePressed(MouseEvent event) {
        if (event.getButton() == MouseButton.PRIMARY && isNearSplitBar(event.getX(), event.getY())) {
            draggingSplit = true;
            canvas.setCursor(Cursor.H_RESIZE);
            event.consume();
            return;
        }

        if (event.getButton() == MouseButton.MIDDLE
            || event.getButton() == MouseButton.SECONDARY
            || (event.getButton() == MouseButton.PRIMARY && toolMode == RetouchToolbarView.ToolMode.PAN)) {
            panning = true;
            dragStartX = event.getX();
            dragStartY = event.getY();
            startTranslateX = translateX;
            startTranslateY = translateY;
            canvas.setCursor(Cursor.CLOSED_HAND);
            return;
        }

        if (event.getButton() != MouseButton.PRIMARY || !documentModel.hasDocument()) return;

        int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
        int[] dispPt = toDisplayPixelCoords(event.getX(), event.getY());

        switch (toolMode) {
            case MOVE_LAYER -> {
                if (docPt != null) {
                    draggingMoveLayer = true;
                    moveLayerLastX = docPt[0];
                    moveLayerLastY = docPt[1];
                    moveLayerMoved = false;
                }
            }
            case CROP -> {
                if (docPt != null) {
                    int handle = hitTestCropHandle(event.getX(), event.getY());
                    draggingCrop = true;
                    cropDragHandle = handle;
                    if (handle >= 0 && pendingCropRect != null) {
                        int x0 = pendingCropRect[0], y0 = pendingCropRect[1];
                        int x1 = x0 + pendingCropRect[2], y1 = y0 + pendingCropRect[3];
                        // 反対側の角を固定点にする
                        switch (handle) {
                            case 0 -> { dragOriginDocX = x1; dragOriginDocY = y1; }
                            case 1 -> { dragOriginDocX = x0; dragOriginDocY = y1; }
                            case 2 -> { dragOriginDocX = x1; dragOriginDocY = y0; }
                            case 3 -> { dragOriginDocX = x0; dragOriginDocY = y0; }
                        }
                        dragCurrDocX = docPt[0];
                        dragCurrDocY = docPt[1];
                    } else {
                        dragOriginDocX = docPt[0];
                        dragOriginDocY = docPt[1];
                        dragCurrDocX = docPt[0];
                        dragCurrDocY = docPt[1];
                    }
                    updatePendingCrop();
                    redraw();
                }
            }
            case SELECT_RECT -> {
                if (docPt != null) {
                    draggingSelect = true;
                    dragOriginDocX = docPt[0];
                    dragOriginDocY = docPt[1];
                    dragCurrDocX = docPt[0];
                    dragCurrDocY = docPt[1];
                    redraw();
                }
            }
            case LASSO_SELECT -> {
                if (docPt != null) {
                    draggingLasso = true;
                    lassoPoints.clear();
                    lassoPoints.add(new int[]{docPt[0], docPt[1]});
                    redraw();
                }
            }
            case MAGIC_WAND -> {
                if (docPt != null) {
                    documentModel.magicWandSelect(docPt[0], docPt[1], wandTolerance);
                    redraw();
                    if (onRetouchChanged != null) onRetouchChanged.run();
                }
            }
            case COLOR_SELECT -> {
                if (docPt != null) {
                    documentModel.selectColorRange(docPt[0], docPt[1], wandTolerance);
                    redraw();
                    if (onRetouchChanged != null) onRetouchChanged.run();
                }
            }
            case GRADIENT -> {
                if (docPt != null) {
                    draggingGradient = true;
                    dragOriginDocX = docPt[0];
                    dragOriginDocY = docPt[1];
                    dragCurrDocX = docPt[0];
                    dragCurrDocY = docPt[1];
                    redraw();
                }
            }
            case SHAPE -> {
                if (docPt != null) {
                    draggingShape = true;
                    dragOriginDocX = docPt[0];
                    dragOriginDocY = docPt[1];
                    dragCurrDocX = docPt[0];
                    dragCurrDocY = docPt[1];
                    redraw();
                }
            }
            case TEXT -> {
                if (pendingStamp != null) {
                    if (dispPt != null && docPt != null && onStampPlaced != null) {
                        TextStamp stampToPlace = pendingStamp;
                        pendingStamp = null;
                        redraw();
                        onStampPlaced.onStampPlaced(stampToPlace, dispPt[0], dispPt[1], docPt[0], docPt[1]);
                    }
                } else if (docPt != null && onTextPlacementRequested != null) {
                    onTextPlacementRequested.accept(docPt[0], docPt[1]);
                }
            }
            case EYEDROPPER -> {
                if (dispPt != null) {
                    BufferedImage img = layerManager.getCompositedImage();
                    if (img != null) {
                        int argb = img.getRGB(dispPt[0], dispPt[1]);
                        if (((argb >> 24) & 0xFF) > 0) {
                            Color picked = Color.rgb((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
                            this.drawColor = picked;
                            if (onColorPicked != null) onColorPicked.accept(picked);
                        }
                    }
                }
            }
            case BUCKET -> {
                if (pixelateMode && displayMode != DisplayMode.ORIGINAL && dispPt != null) {
                    layerManager.pushUndoState();
                    layerManager.floodFill(dispPt[0], dispPt[1], toArgb(drawColor), bucketTolerance, bucketContiguous);
                    invalidateImageCache();
                    redraw();
                    if (onRetouchChanged != null) onRetouchChanged.run();
                } else if (!pixelateMode && docPt != null) {
                    documentModel.floodFillActiveLayer(docPt[0], docPt[1], toArgb(drawColor), bucketTolerance, bucketContiguous);
                    if (onDocumentMutated != null) onDocumentMutated.run();
                }
            }
            case PEN, ERASER -> {
                boolean erase = (toolMode == RetouchToolbarView.ToolMode.ERASER);
                BrushSettings activeBrush = getActiveBrushSettings();
                int rgb = toArgb(drawColor) & 0xFFFFFF;
                if (pixelateMode && displayMode != DisplayMode.ORIGINAL && dispPt != null) {
                    layerManager.pushUndoState();
                    drawingPixelRetouch = true;
                    lastDrawPx = dispPt[0];
                    lastDrawPy = dispPt[1];
                    layerManager.drawBrushStroke(dispPt[0], dispPt[1], dispPt[0], dispPt[1], rgb, activeBrush, erase);
                    invalidateImageCache();
                    redraw();
                    if (onRetouchChanged != null) onRetouchChanged.run();
                } else if (!pixelateMode && docPt != null) {
                    drawingDocBrush = true;
                    lastDrawPx = docPt[0];
                    lastDrawPy = docPt[1];
                    documentModel.drawBrushStroke(docPt[0], docPt[1], docPt[0], docPt[1], rgb, activeBrush, erase, guideConfig.isShowTilePreview());
                    if (onDocumentMutated != null) onDocumentMutated.run();
                }
            }
            default -> {}
        }
    }

    private void handleMouseDragged(MouseEvent event) {
        if (draggingSplit) {
            double[] rect = getImageDrawRect();
            if (rect != null && rect[2] > 0) {
                splitRatio = Math.max(0.02, Math.min(0.98, (event.getX() - rect[0]) / rect[2]));
                redraw();
            }
            event.consume();
            return;
        }
        if (panning) {
            double dx = event.getX() - dragStartX;
            double dy = event.getY() - dragStartY;
            if (Math.abs(dx) > 2.0 || Math.abs(dy) > 2.0) {
                disableAutoFitIfActive();
            }
            translateX = startTranslateX + dx;
            translateY = startTranslateY + dy;
            redraw();
            return;
        }
        if (draggingCrop) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                dragCurrDocX = docPt[0];
                dragCurrDocY = docPt[1];
                updatePendingCrop();
                redraw();
            }
            return;
        }
        if (draggingMoveLayer) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                int dx = docPt[0] - moveLayerLastX;
                int dy = docPt[1] - moveLayerLastY;
                if (dx != 0 || dy != 0) {
                    if (documentModel.moveActiveLayer(dx, dy, false)) {
                        moveLayerMoved = true;
                        moveLayerLastX = docPt[0];
                        moveLayerLastY = docPt[1];
                        if (onDocumentMutated != null) onDocumentMutated.run();
                    }
                }
            }
            return;
        }
        if (draggingLasso) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                lassoPoints.add(new int[]{docPt[0], docPt[1]});
                redraw();
            }
            return;
        }
        if (draggingGradient) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                dragCurrDocX = docPt[0];
                dragCurrDocY = docPt[1];
                redraw();
            }
            return;
        }
        if (draggingSelect || draggingShape) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                if (draggingShape && event.isShiftDown()) {
                    int dx = docPt[0] - dragOriginDocX;
                    int dy = docPt[1] - dragOriginDocY;
                    if ("LINE".equals(shapeType) || "ARROW".equals(shapeType) || "DOUBLE_ARROW".equals(shapeType)) {
                        double ang = Math.atan2(dy, dx);
                        double snapped = Math.round(ang / (Math.PI / 4.0)) * (Math.PI / 4.0);
                        double dist = Math.hypot(dx, dy);
                        dragCurrDocX = dragOriginDocX + (int) Math.round(Math.cos(snapped) * dist);
                        dragCurrDocY = dragOriginDocY + (int) Math.round(Math.sin(snapped) * dist);
                    } else {
                        int side = Math.max(Math.abs(dx), Math.abs(dy));
                        dragCurrDocX = dragOriginDocX + (dx >= 0 ? side : -side);
                        dragCurrDocY = dragOriginDocY + (dy >= 0 ? side : -side);
                    }
                } else {
                    dragCurrDocX = docPt[0];
                    dragCurrDocY = docPt[1];
                }
                redraw();
            }
            return;
        }
        if (drawingPixelRetouch) {
            int[] pt = toDisplayPixelCoords(event.getX(), event.getY());
            if (pt != null) {
                hoverPx = pt[0];
                hoverPy = pt[1];
                int rgb = toArgb(drawColor) & 0xFFFFFF;
                layerManager.drawBrushStroke(lastDrawPx, lastDrawPy, pt[0], pt[1], rgb, getActiveBrushSettings(), toolMode == RetouchToolbarView.ToolMode.ERASER);
                lastDrawPx = pt[0];
                lastDrawPy = pt[1];
                invalidateImageCache();
                redraw();
            }
            return;
        }
        if (drawingDocBrush) {
            int[] docPt = toDocumentCoordsClamped(event.getX(), event.getY());
            if (docPt != null) {
                hoverPx = docPt[0];
                hoverPy = docPt[1];
                int rgb = toArgb(drawColor) & 0xFFFFFF;
                documentModel.drawBrushStroke(lastDrawPx, lastDrawPy, docPt[0], docPt[1], rgb, getActiveBrushSettings(), toolMode == RetouchToolbarView.ToolMode.ERASER, guideConfig.isShowTilePreview());
                lastDrawPx = docPt[0];
                lastDrawPy = docPt[1];
                if (onDocumentMutated != null) onDocumentMutated.run();
            }
        }
    }

    private void handleMouseReleased(MouseEvent event) {
        if (draggingSelect) {
            draggingSelect = false;
            int rx = Math.min(dragOriginDocX, dragCurrDocX);
            int ry = Math.min(dragOriginDocY, dragCurrDocY);
            int rw = Math.abs(dragCurrDocX - dragOriginDocX);
            int rh = Math.abs(dragCurrDocY - dragOriginDocY);
            if (rw >= 2 && rh >= 2) {
                documentModel.selectRect(rx, ry, rw, rh);
            } else {
                documentModel.clearSelection();
            }
            redraw();
        }
        if (draggingMoveLayer) {
            draggingMoveLayer = false;
            if (moveLayerMoved) {
                documentModel.commitHistory("レイヤー移動");
                if (onRetouchChanged != null) onRetouchChanged.run();
            }
        }
        if (draggingLasso) {
            draggingLasso = false;
            if (lassoPoints.size() >= 3) {
                documentModel.selectLasso(lassoPoints);
            }
            lassoPoints.clear();
            redraw();
        }
        if (draggingGradient) {
            draggingGradient = false;
            int rgb0 = toArgb(drawColor) & 0xFFFFFF;
            int rgb1 = toArgb(gradientEndColorSupplier.get()) & 0xFFFFFF;
            documentModel.drawGradientOnActiveLayer(dragOriginDocX, dragOriginDocY, dragCurrDocX, dragCurrDocY, rgb0, rgb1, gradientDitherSupplier.getAsBoolean());
            if (onDocumentMutated != null) onDocumentMutated.run();
        }
        if (draggingShape) {
            draggingShape = false;
            documentModel.drawShape(shapeType, dragOriginDocX, dragOriginDocY, dragCurrDocX, dragCurrDocY, toAwtColor(drawColor), brushSize, shapeFilled, shapePixelArtMode);
            if (onDocumentMutated != null) onDocumentMutated.run();
        }
        if (drawingDocBrush) {
            drawingDocBrush = false;
            documentModel.commitHistory(toolMode == RetouchToolbarView.ToolMode.ERASER ? "消しゴム" : "ブラシ描画");
            if (onRetouchChanged != null) onRetouchChanged.run();
        }
        if (drawingPixelRetouch) {
            drawingPixelRetouch = false;
            if (onRetouchChanged != null) onRetouchChanged.run();
        }
        if (draggingCrop && pendingCropRect != null && onCropChanged != null) {
            onCropChanged.onCropRectChanged(pendingCropRect[0], pendingCropRect[1], pendingCropRect[2], pendingCropRect[3]);
        }

        draggingSplit = false;
        panning = false;
        draggingCrop = false;
        lastDrawPx = -1;
        lastDrawPy = -1;
        updateCursor(event.getX(), event.getY());
    }

    private void updatePendingCrop() {
        int docW = Math.max(1, documentModel.getWidth());
        int docH = Math.max(1, documentModel.getHeight());
        double stepX = 1.0, stepY = 1.0;
        if (cropSnapToPixel) {
            com.pixelart.model.ImageLayer active = documentModel.getActiveLayer();
            if (active != null && active.isPixelateEnabled()) {
                com.pixelart.model.PixelConfig pc = active.getPixelConfig();
                switch (pc.getResolutionMode()) {
                    case BLOCK_SIZE -> { stepX = Math.max(1, pc.getBlockSize()); stepY = stepX; }
                    case FIXED_WIDTH -> {
                        int gw = Math.max(1, pc.getTargetWidth());
                        stepX = docW / (double) gw;
                        stepY = stepX;
                    }
                    case FIXED_HEIGHT -> {
                        int gh = Math.max(1, pc.getTargetHeight());
                        stepY = docH / (double) gh;
                        stepX = stepY;
                    }
                }
            }
        }

        int ox = cropSnapToPixel ? (int) Math.round(Math.floor(dragOriginDocX / stepX) * stepX) : dragOriginDocX;
        int oy = cropSnapToPixel ? (int) Math.round(Math.floor(dragOriginDocY / stepY) * stepY) : dragOriginDocY;
        int cx = cropSnapToPixel ? (int) Math.round(Math.ceil(dragCurrDocX / stepX) * stepX) : dragCurrDocX;
        int cy = cropSnapToPixel ? (int) Math.round(Math.ceil(dragCurrDocY / stepY) * stepY) : dragCurrDocY;

        int dx = cx - ox;
        int dy = cy - oy;
        if (cropAspectRatio > 0.001) {
            int absW = Math.abs(dx);
            int absH = Math.max(1, (int) Math.round(absW / cropAspectRatio));
            if (cropSnapToPixel) {
                absH = Math.max((int) Math.round(stepY), (int) Math.round(Math.round(absH / stepY) * stepY));
            }
            dy = dy >= 0 ? absH : -absH;
        }
        int x = Math.max(0, Math.min(ox, ox + dx));
        int y = Math.max(0, Math.min(oy, oy + dy));
        int x2 = Math.min(docW, Math.max(ox, ox + dx));
        int y2 = Math.min(docH, Math.max(oy, oy + dy));
        pendingCropRect = new int[]{x, y, Math.max(1, x2 - x), Math.max(1, y2 - y)};
    }

    private int hitTestCropHandle(double mouseX, double mouseY) {
        if (pendingCropRect == null || !documentModel.hasDocument()) return -1;
        double[] rect = getImageDrawRect();
        if (rect == null) return -1;
        int dw = Math.max(1, documentModel.getWidth());
        int dh = Math.max(1, documentModel.getHeight());
        double rx = rect[0] + (pendingCropRect[0] / (double) dw) * rect[2];
        double ry = rect[1] + (pendingCropRect[1] / (double) dh) * rect[3];
        double rw = (pendingCropRect[2] / (double) dw) * rect[2];
        double rh = (pendingCropRect[3] / (double) dh) * rect[3];
        double[][] corners = {{rx, ry}, {rx + rw, ry}, {rx, ry + rh}, {rx + rw, ry + rh}};
        for (int i = 0; i < 4; i++) {
            if (Math.hypot(mouseX - corners[i][0], mouseY - corners[i][1]) <= 12.0) return i;
        }
        return -1;
    }

    private void handleMouseMoved(MouseEvent event) {
        lastMouseX = event.getX();
        lastMouseY = event.getY();
        updateCursor(event.getX(), event.getY());
        int[] pt = toDisplayPixelCoords(event.getX(), event.getY());
        int newPx = pt != null ? pt[0] : -1;
        int newPy = pt != null ? pt[1] : -1;
        boolean hoverChanged = (newPx != hoverPx || newPy != hoverPy);
        hoverPx = newPx;
        hoverPy = newPy;
        if (guideConfig.isShowRuler() || (hoverChanged && (pendingStamp != null || toolMode == RetouchToolbarView.ToolMode.PEN || toolMode == RetouchToolbarView.ToolMode.ERASER
                || toolMode == RetouchToolbarView.ToolMode.BUCKET || toolMode == RetouchToolbarView.ToolMode.EYEDROPPER))) {
            redraw();
        }

        if (hoverPixelListener == null) return;
        BufferedImage img = layerManager.getCompositedImage();
        if (img != null && pt != null) {
            hoverPixelListener.onHoverPixel(pt[0], pt[1], img.getRGB(pt[0], pt[1]));
        } else {
            hoverPixelListener.onHoverPixel(-1, -1, null);
        }
    }

    private void updateCursor(double mouseX, double mouseY) {
        if (layerManager.getCompositedImage() == null && layerManager.getLayer1Source() == null) {
            canvas.setCursor(Cursor.DEFAULT);
        } else if (isNearSplitBar(mouseX, mouseY)) {
            canvas.setCursor(Cursor.H_RESIZE);
        } else if (toolMode == RetouchToolbarView.ToolMode.PAN) {
            canvas.setCursor(Cursor.OPEN_HAND);
        } else {
            canvas.setCursor(Cursor.CROSSHAIR);
        }
    }

    public void setZoomChangeListener(Consumer<Double> listener) { this.zoomChangeListener = listener; }
    public void setAutoFitChangeListener(Consumer<Boolean> listener) { this.autoFitChangeListener = listener; }
    public void setHoverPixelListener(HoverPixelListener listener) { this.hoverPixelListener = listener; }
    public void setOnOpenFileRequest(Runnable listener) { this.onOpenFileRequest = listener; }
    public void setOnRetouchChanged(Runnable listener) { this.onRetouchChanged = listener; }
    public void setOnDocumentMutated(Runnable listener) { this.onDocumentMutated = listener; }
    public void setOnColorPicked(Consumer<Color> listener) { this.onColorPicked = listener; }
    public void setOnTextPlacementRequested(BiConsumer<Integer, Integer> listener) { this.onTextPlacementRequested = listener; }
    public void setOnStampPlaced(StampPlaceListener listener) { this.onStampPlaced = listener; }
    public void setOnStampCancelled(Runnable listener) { this.onStampCancelled = listener; }
    public void setOnCropChanged(CropListener listener) { this.onCropChanged = listener; }
}
