package com.pixelart.ui;

import com.pixelart.model.TextStamp;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * テキストスタンプ作成・ドット微調整専用モーダルウィンドウ。
 * ・ドット文字スタンプモード：指定フォントの文字をドット絵化し、グリッド上で1ドットずつ修正可能。
 * ・通常テキスト（非ピクセル）モード：クッキリした高解像度文字を新規レイヤー用スタンプとして作成。
 */
public class TextStampDialog {

    private enum EditTool { PEN, ERASER, EYEDROPPER }

    private final Stage stage;
    private final Canvas editCanvas;
    private final StackPane canvasHolder;
    private final Label infoLabel;
    private final HBox pixelEditBar;
    private final VBox pixelOnlySettingsBox;

    private final ToggleButton pixelModeBtn;
    private final ToggleButton normalModeBtn;
    private final TextArea textArea;
    private final ComboBox<String> fontCombo;
    private final NumericSliderControl fontSizeCtrl;
    private final CheckBox boldCheck;
    private final ColorPicker fillPicker;
    private final ColorPicker strokePicker;
    private final NumericSliderControl strokeWidthCtrl;
    private final CheckBox shadowCheck;
    private final NumericSliderControl thresholdCtrl;
    private final ColorPicker dotDrawColorPicker;
    private final CheckBox gridCheck;
    private final Button undoBtn;
    private final Button zoomPercentBtn;

    private EditTool editTool = EditTool.PEN;
    private BufferedImage workingImage;
    private final Deque<BufferedImage> undoStack = new ArrayDeque<>();
    private boolean manuallyEdited = false;
    private boolean syncing = false;
    private int hoverGx = -1, hoverGy = -1;
    private int lastGx = -1, lastGy = -1;
    private boolean draggingEdit = false;
    private boolean dragErasing = false;

    // ズーム & パン状態
    private double zoomFactor = 1.0; // 1.0 = 画面フィット基準
    private double panX = 0.0;
    private double panY = 0.0;
    private boolean panning = false;
    private double panStartMouseX, panStartMouseY, panStartX, panStartY;

    private TextStamp resultStamp = null;

    public TextStampDialog(Window owner, Color initialDrawColor, int suggestedPixelFontSize,
                           int suggestedNormalFontSize, TextStamp editingTarget) {
        stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) stage.initOwner(owner);
        stage.setTitle(editingTarget != null ? "テキストスタンプを編集" : "テキストスタンプを作成");
        stage.setMinWidth(820);
        stage.setMinHeight(560);

        boolean initPixelMode = editingTarget != null ? editingTarget.isPixelMode() : true;
        String initText = editingTarget != null ? editingTarget.getText() : "PIXEL";
        String initFont = editingTarget != null ? editingTarget.getFontFamily() : "MS Gothic";
        int initSize = editingTarget != null ? editingTarget.getFontSize()
            : (initPixelMode ? Math.max(8, Math.min(48, suggestedPixelFontSize)) : Math.max(24, Math.min(180, suggestedNormalFontSize)));
        boolean initBold = editingTarget != null ? editingTarget.isBold() : true;
        Color initFill = editingTarget != null && editingTarget.getFillColor() != null
            ? awtToFx(editingTarget.getFillColor())
            : (initialDrawColor != null ? initialDrawColor : Color.WHITE);
        Color initStroke = editingTarget != null && editingTarget.getStrokeColor() != null
            ? awtToFx(editingTarget.getStrokeColor())
            : Color.BLACK;
        int initStrokeW = editingTarget != null ? editingTarget.getStrokeWidth() : 1;
        boolean initShadow = editingTarget != null && editingTarget.isDropShadow();
        int initThreshold = editingTarget != null ? editingTarget.getThreshold() : 120;

        // === 左側：ドット編集ツールバー + キャンバス ===
        ToggleGroup editToolGroup = new ToggleGroup();
        ToggleButton penBtn = new ToggleButton("ペン");
        penBtn.setGraphic(Icons.create(Icons.PEN, 13));
        penBtn.setToggleGroup(editToolGroup);
        penBtn.setSelected(true);
        penBtn.getStyleClass().add("toolbar-toggle");
        penBtn.setOnAction(e -> { editTool = EditTool.PEN; penBtn.setSelected(true); });

        ToggleButton eraserBtn = new ToggleButton("消しゴム");
        eraserBtn.setGraphic(Icons.create(Icons.ERASER, 13));
        eraserBtn.setToggleGroup(editToolGroup);
        eraserBtn.getStyleClass().add("toolbar-toggle");
        eraserBtn.setOnAction(e -> { editTool = EditTool.ERASER; eraserBtn.setSelected(true); });

        ToggleButton pickBtn = new ToggleButton("スポイト");
        pickBtn.setGraphic(Icons.create(Icons.EYEDROPPER, 13));
        pickBtn.setToggleGroup(editToolGroup);
        pickBtn.getStyleClass().add("toolbar-toggle");
        pickBtn.setOnAction(e -> { editTool = EditTool.EYEDROPPER; pickBtn.setSelected(true); });

        dotDrawColorPicker = new ColorPicker(initFill);
        dotDrawColorPicker.setPrefWidth(92);
        dotDrawColorPicker.setTooltip(new Tooltip("ドット手動修正用の描画色"));

        gridCheck = new CheckBox("グリッド");
        gridCheck.setSelected(true);
        gridCheck.setOnAction(e -> redrawCanvas());

        undoBtn = new Button("戻す");
        undoBtn.setGraphic(Icons.create(Icons.UNDO, 13));
        undoBtn.getStyleClass().add("toolbar-button");
        undoBtn.setDisable(true);
        undoBtn.setOnAction(e -> performUndo());

        Button flipHBtn = new Button();
        flipHBtn.setGraphic(Icons.create(Icons.FLIP_H, 13));
        flipHBtn.getStyleClass().add("icon-button");
        flipHBtn.setTooltip(new Tooltip("左右反転"));
        flipHBtn.setOnAction(e -> flipWorkingImage(true));

        Button flipVBtn = new Button();
        flipVBtn.setGraphic(Icons.create(Icons.FLIP_V, 13));
        flipVBtn.getStyleClass().add("icon-button");
        flipVBtn.setTooltip(new Tooltip("上下反転"));
        flipVBtn.setOnAction(e -> flipWorkingImage(false));

        Button clearBtn = new Button("クリア");
        clearBtn.getStyleClass().add("toolbar-button");
        clearBtn.setTooltip(new Tooltip("編集中のドットを透明にクリア"));
        clearBtn.setOnAction(e -> {
            if (workingImage == null) return;
            pushUndo();
            workingImage = new BufferedImage(workingImage.getWidth(), workingImage.getHeight(), BufferedImage.TYPE_INT_ARGB);
            manuallyEdited = true;
            updateInfoLabel();
            redrawCanvas();
        });

        pixelEditBar = new HBox(6, penBtn, eraserBtn, pickBtn, dotDrawColorPicker, gridCheck, undoBtn, flipHBtn, flipVBtn, clearBtn);
        pixelEditBar.setAlignment(Pos.CENTER_LEFT);
        pixelEditBar.setPadding(new Insets(6, 10, 6, 10));
        pixelEditBar.getStyleClass().add("tool-options-bar");

        // ズーム操作バー（ドット文字・通常文字の両方で常時利用可能）
        Button zoomOutBtn = new Button();
        zoomOutBtn.setGraphic(Icons.create(Icons.ZOOM_OUT, 13));
        zoomOutBtn.getStyleClass().add("icon-button");
        zoomOutBtn.setTooltip(new Tooltip("縮小 (ホイール下)"));
        zoomOutBtn.setOnAction(e -> adjustZoom(1.0 / 1.25));

        zoomPercentBtn = new Button("100%");
        zoomPercentBtn.getStyleClass().add("zoom-readout-button");
        zoomPercentBtn.setTooltip(new Tooltip("クリックで画面にフィット（ズームリセット）"));
        zoomPercentBtn.setOnAction(e -> resetZoomAndPan());

        Button zoomInBtn = new Button();
        zoomInBtn.setGraphic(Icons.create(Icons.ZOOM_IN, 13));
        zoomInBtn.getStyleClass().add("icon-button");
        zoomInBtn.setTooltip(new Tooltip("拡大 (ホイール上)"));
        zoomInBtn.setOnAction(e -> adjustZoom(1.25));

        Button zoomFitBtn = new Button();
        zoomFitBtn.setGraphic(Icons.create(Icons.FIT_SCREEN, 13));
        zoomFitBtn.getStyleClass().add("icon-button");
        zoomFitBtn.setTooltip(new Tooltip("画面にフィット"));
        zoomFitBtn.setOnAction(e -> resetZoomAndPan());

        HBox zoomGroup = new HBox(2, zoomOutBtn, zoomPercentBtn, zoomInBtn, zoomFitBtn);
        zoomGroup.getStyleClass().add("zoom-group");
        zoomGroup.setAlignment(Pos.CENTER);

        Label panHint = new Label("ホイールで拡大縮小 / 中ドラッグで移動");
        panHint.getStyleClass().add("hint-label");
        Region infoSpacer = new Region();
        HBox.setHgrow(infoSpacer, Priority.ALWAYS);

        editCanvas = new Canvas(520, 420);
        canvasHolder = new StackPane(editCanvas);
        canvasHolder.getStyleClass().add("canvas-container");
        canvasHolder.setMinSize(320, 260);
        VBox.setVgrow(canvasHolder, Priority.ALWAYS);

        canvasHolder.widthProperty().addListener((o, ov, nv) -> {
            editCanvas.setWidth(Math.max(100, nv.doubleValue()));
            redrawCanvas();
        });
        canvasHolder.heightProperty().addListener((o, ov, nv) -> {
            editCanvas.setHeight(Math.max(100, nv.doubleValue()));
            redrawCanvas();
        });

        setupCanvasInteraction();

        infoLabel = new Label("サイズ: -");
        infoLabel.getStyleClass().add("hint-label");
        HBox infoBar = new HBox(10, infoLabel, infoSpacer, panHint, zoomGroup);
        infoBar.setAlignment(Pos.CENTER_LEFT);
        infoBar.setPadding(new Insets(5, 12, 5, 12));
        infoBar.getStyleClass().add("status-bar");

        VBox leftPane = new VBox(0, pixelEditBar, canvasHolder, infoBar);
        HBox.setHgrow(leftPane, Priority.ALWAYS);

        // === 右側：設定パネル ===
        VBox rightContent = new VBox(11);
        rightContent.setPadding(new Insets(12, 14, 16, 14));
        rightContent.getStyleClass().add("inspector-content");

        // 1. モード切替
        VBox modeCard = createCard("スタンプ種別");
        ToggleGroup modeGroup = new ToggleGroup();
        pixelModeBtn = new ToggleButton("ドット文字");
        pixelModeBtn.setToggleGroup(modeGroup);
        pixelModeBtn.getStyleClass().add("segment-button");
        pixelModeBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(pixelModeBtn, Priority.ALWAYS);

        normalModeBtn = new ToggleButton("通常文字 (非ピクセル)");
        normalModeBtn.setToggleGroup(modeGroup);
        normalModeBtn.getStyleClass().add("segment-button");
        normalModeBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(normalModeBtn, Priority.ALWAYS);

        HBox modeSeg = new HBox(2, pixelModeBtn, normalModeBtn);
        modeSeg.getStyleClass().add("segmented-control");
        Label modeHint = new Label();
        modeHint.getStyleClass().add("hint-label");
        modeHint.setWrapText(true);
        modeCard.getChildren().addAll(modeSeg, modeHint);

        // 2. テキスト入力
        VBox textCard = createCard("テキスト内容");
        textArea = new TextArea(initText);
        textArea.setPrefRowCount(3);
        textArea.setWrapText(true);
        textArea.textProperty().addListener((o, ov, nv) -> onSettingsChanged(false));
        textCard.getChildren().add(textArea);

        // 3. フォント & サイズ
        VBox fontCard = createCard("フォント & サイズ");
        HBox fontRow = new HBox(8);
        fontRow.setAlignment(Pos.CENTER_LEFT);
        Label fontLbl = new Label("書体:");
        fontLbl.getStyleClass().add("field-label");
        fontLbl.setMinWidth(Region.USE_PREF_SIZE);
        fontCombo = new ComboBox<>();
        fontCombo.getItems().addAll("MS Gothic", "Meiryo", "Yu Gothic UI", "Consolas", "Segoe UI", "Impact", "Arial");
        fontCombo.setValue(fontCombo.getItems().contains(initFont) ? initFont : "MS Gothic");
        fontCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(fontCombo, Priority.ALWAYS);
        fontCombo.setOnAction(e -> onSettingsChanged(false));
        fontRow.getChildren().addAll(fontLbl, fontCombo);

        fontSizeCtrl = NumericSliderControl.forInt(
            "文字サイズ",
            initPixelMode ? 6 : 12,
            initPixelMode ? 64 : 240,
            initSize,
            initPixelMode ? 14 : 48,
            "px",
            v -> onSettingsChanged(false)
        );
        boldCheck = new CheckBox("太字 (Bold)");
        boldCheck.setSelected(initBold);
        boldCheck.setOnAction(e -> onSettingsChanged(false));
        fontCard.getChildren().addAll(fontRow, fontSizeCtrl, boldCheck);

        // 4. 色 & 装飾
        VBox styleCard = createCard("色 & 装飾");
        HBox fillRow = new HBox(8);
        fillRow.setAlignment(Pos.CENTER_LEFT);
        Label fillLbl = new Label("文字色:");
        fillLbl.getStyleClass().add("field-label");
        fillLbl.setMinWidth(Region.USE_PREF_SIZE);
        fillPicker = new ColorPicker(initFill);
        fillPicker.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(fillPicker, Priority.ALWAYS);
        fillPicker.setOnAction(e -> {
            dotDrawColorPicker.setValue(fillPicker.getValue());
            onSettingsChanged(false);
        });
        fillRow.getChildren().addAll(fillLbl, fillPicker);

        HBox strokeRow = new HBox(8);
        strokeRow.setAlignment(Pos.CENTER_LEFT);
        Label strokeLbl = new Label("縁取り色:");
        strokeLbl.getStyleClass().add("field-label");
        strokeLbl.setMinWidth(Region.USE_PREF_SIZE);
        strokePicker = new ColorPicker(initStroke);
        strokePicker.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(strokePicker, Priority.ALWAYS);
        strokePicker.setOnAction(e -> onSettingsChanged(false));
        strokeRow.getChildren().addAll(strokeLbl, strokePicker);

        strokeWidthCtrl = NumericSliderControl.forInt("縁取りの太さ", 0, 8, initStrokeW, 1, "px", v -> onSettingsChanged(false));
        shadowCheck = new CheckBox("ドロップシャドウ");
        shadowCheck.setSelected(initShadow);
        shadowCheck.setOnAction(e -> onSettingsChanged(false));
        styleCard.getChildren().addAll(fillRow, strokeRow, strokeWidthCtrl, shadowCheck);

        // 5. ドット化設定
        pixelOnlySettingsBox = createCard("ドット化微調整");
        thresholdCtrl = NumericSliderControl.forInt("くっきり度 (しきい値)", 20, 235, initThreshold, 120, "", v -> onSettingsChanged(false));
        Label thHint = new Label("小さいほど太く、大きいほど細くくっきり変換されます");
        thHint.getStyleClass().add("hint-label");
        thHint.setWrapText(true);
        Button regenBtn = new Button("テキストから再生成（手動修正をリセット）");
        regenBtn.getStyleClass().add("toolbar-button");
        regenBtn.setMaxWidth(Double.MAX_VALUE);
        regenBtn.setOnAction(e -> {
            if (manuallyEdited) {
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "手動で修正したドットが破棄され、テキストから再生成されます。よろしいですか？",
                    ButtonType.OK, ButtonType.CANCEL);
                confirm.initOwner(stage);
                confirm.setHeaderText(null);
                confirm.setTitle("再生成の確認");
                Optional<ButtonType> r = confirm.showAndWait();
                if (r.isEmpty() || r.get() != ButtonType.OK) return;
            }
            manuallyEdited = false;
            undoStack.clear();
            undoBtn.setDisable(true);
            regenerateWorkingImage();
        });
        pixelOnlySettingsBox.getChildren().addAll(thresholdCtrl, thHint, regenBtn);

        rightContent.getChildren().addAll(modeCard, textCard, fontCard, styleCard, pixelOnlySettingsBox);

        ScrollPane rightScroll = new ScrollPane(rightContent);
        rightScroll.setFitToWidth(true);
        rightScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        rightScroll.getStyleClass().add("inspector-scroll");
        rightScroll.setPrefWidth(340);
        rightScroll.setMinWidth(310);

        Runnable syncModeUI = () -> {
            boolean isPix = pixelModeBtn.isSelected();
            pixelEditBar.setVisible(isPix);
            pixelEditBar.setManaged(isPix);
            pixelOnlySettingsBox.setVisible(isPix);
            pixelOnlySettingsBox.setManaged(isPix);
            modeHint.setText(isPix
                ? "左のグリッド上で1ドットずつ修正できます（左ドラッグ: 描画 / 右ドラッグ: 消去）"
                : "ピクセル化しない高解像度テキストを新規レイヤーとして貼り付けます");
            if (!syncing) {
                syncing = true;
                int cur = (int) Math.round(fontSizeCtrl.getValue());
                if (isPix) {
                    fontSizeCtrl.setRangeAndValue("文字サイズ", 6, 64, Math.max(8, Math.min(48, cur > 64 ? 14 : cur)));
                } else {
                    fontSizeCtrl.setRangeAndValue("文字サイズ", 12, 240, Math.max(24, Math.min(240, cur < 20 ? 48 : cur)));
                }
                syncing = false;
            }
        };

        pixelModeBtn.setOnAction(e -> {
            pixelModeBtn.setSelected(true);
            manuallyEdited = false;
            syncModeUI.run();
            regenerateWorkingImage();
        });
        normalModeBtn.setOnAction(e -> {
            normalModeBtn.setSelected(true);
            manuallyEdited = false;
            syncModeUI.run();
            regenerateWorkingImage();
        });

        // === フッター ===
        Button cancelBtn = new Button("キャンセル");
        cancelBtn.getStyleClass().add("toolbar-button");
        cancelBtn.setOnAction(e -> stage.close());

        Button confirmBtn = new Button(editingTarget != null ? "変更を保存" : "文字を保存");
        confirmBtn.setGraphic(Icons.create(Icons.SAVE, 14));
        confirmBtn.getStyleClass().add("primary-button");
        confirmBtn.setOnAction(e -> {
            if (workingImage == null) return;
            BufferedImage trimmed = trimTransparent(workingImage);
            if (trimmed == null) {
                Alert warn = new Alert(Alert.AlertType.WARNING, "スタンプが空です。文字を入力してください。", ButtonType.OK);
                warn.initOwner(stage);
                warn.setHeaderText(null);
                warn.showAndWait();
                return;
            }
            resultStamp = new TextStamp(
                textArea.getText(),
                pixelModeBtn.isSelected(),
                trimmed,
                fontCombo.getValue(),
                (int) Math.round(fontSizeCtrl.getValue()),
                boldCheck.isSelected(),
                fxToAwt(fillPicker.getValue()),
                fxToAwt(strokePicker.getValue()),
                (int) Math.round(strokeWidthCtrl.getValue()),
                shadowCheck.isSelected(),
                (int) Math.round(thresholdCtrl.getValue()),
                manuallyEdited
            );
            stage.close();
        });

        Region fSpacer = new Region();
        HBox.setHgrow(fSpacer, Priority.ALWAYS);
        HBox footer = new HBox(10, fSpacer, cancelBtn, confirmBtn);
        footer.setPadding(new Insets(10, 14, 10, 14));
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.getStyleClass().add("inspector-footer");

        BorderPane root = new BorderPane();
        root.setCenter(leftPane);
        root.setRight(rightScroll);
        root.setBottom(footer);

        Scene scene = new Scene(root, 960, 650);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        stage.setScene(scene);

        // 初期状態反映
        syncing = true;
        pixelModeBtn.setSelected(initPixelMode);
        normalModeBtn.setSelected(!initPixelMode);
        syncModeUI.run();
        syncing = false;

        if (editingTarget != null && editingTarget.getImage() != null && editingTarget.isManuallyEdited() && initPixelMode) {
            workingImage = padImage(editingTarget.getImage(), 2);
            manuallyEdited = true;
            updateInfoLabel();
            redrawCanvas();
        } else {
            regenerateWorkingImage();
        }
    }

    public Optional<TextStamp> showAndWait() {
        stage.showAndWait();
        return Optional.ofNullable(resultStamp);
    }

    private VBox createCard(String title) {
        VBox card = new VBox(8);
        card.getStyleClass().add("control-card");
        Label lbl = new Label(title);
        lbl.getStyleClass().add("section-header");
        card.getChildren().add(lbl);
        return card;
    }

    private void onSettingsChanged(boolean force) {
        if (syncing) return;
        if (!force && manuallyEdited && pixelModeBtn.isSelected()) {
            // 手動ドット修正中は設定変更で勝手に上書きしない
            return;
        }
        regenerateWorkingImage();
    }

    private void regenerateWorkingImage() {
        String text = textArea.getText();
        if (text == null || text.isBlank()) {
            workingImage = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            updateInfoLabel();
            redrawCanvas();
            return;
        }
        boolean isPix = pixelModeBtn.isSelected();
        int fontSize = (int) Math.round(fontSizeCtrl.getValue());
        boolean bold = boldCheck.isSelected();
        String fontFamily = fontCombo.getValue() != null ? fontCombo.getValue() : "MS Gothic";
        java.awt.Color fill = fxToAwt(fillPicker.getValue());
        java.awt.Color stroke = fxToAwt(strokePicker.getValue());
        int strokeW = (int) Math.round(strokeWidthCtrl.getValue());
        boolean shadow = shadowCheck.isSelected();
        int threshold = (int) Math.round(thresholdCtrl.getValue());

        workingImage = renderTextImage(text, fontFamily, fontSize, bold, fill, stroke, strokeW, shadow, isPix, threshold);
        updateInfoLabel();
        redrawCanvas();
    }

    public static BufferedImage renderTextImage(String text, String fontFamily, int fontSize, boolean bold,
                                                java.awt.Color fill, java.awt.Color stroke, int strokeW,
                                                boolean shadow, boolean pixelMode, int alphaThreshold) {
        String[] lines = text.split("\\R", -1);
        Font font = new Font(fontFamily, bold ? Font.BOLD : Font.PLAIN, Math.max(6, fontSize));

        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        pg.setFont(font);
        FontMetrics fm = pg.getFontMetrics();
        int maxLineW = 1;
        for (String line : lines) {
            maxLineW = Math.max(maxLineW, fm.stringWidth(line));
        }
        int lineH = Math.max(1, fm.getHeight());
        int ascent = fm.getAscent();
        pg.dispose();

        int pad = Math.max(2, strokeW + (shadow ? Math.max(2, fontSize / 12) : 0) + 2);
        int w = Math.max(8, maxLineW + pad * 2);
        int h = Math.max(8, lineH * lines.length + pad * 2);

        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        if (pixelMode) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        } else {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        g.setFont(font);

        int shadowOff = pixelMode ? 1 : Math.max(2, fontSize / 14);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int x = pad;
            int y = pad + ascent + i * lineH;

            if (shadow) {
                g.setColor(new java.awt.Color(0, 0, 0, pixelMode ? 220 : 150));
                g.drawString(line, x + shadowOff, y + shadowOff);
            }
            if (strokeW > 0 && stroke != null) {
                g.setColor(stroke);
                for (int ox = -strokeW; ox <= strokeW; ox++) {
                    for (int oy = -strokeW; oy <= strokeW; oy++) {
                        if (ox * ox + oy * oy <= strokeW * strokeW) {
                            g.drawString(line, x + ox, y + oy);
                        }
                    }
                }
            }
            g.setColor(fill != null ? fill : java.awt.Color.WHITE);
            g.drawString(line, x, y);
        }
        g.dispose();

        if (pixelMode) {
            // しきい値で半透明ジャギーを除去してくっきりドット化
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    int argb = img.getRGB(px, py);
                    int a = (argb >>> 24) & 0xFF;
                    if (a < alphaThreshold) {
                        img.setRGB(px, py, 0x00000000);
                    } else {
                        img.setRGB(px, py, (0xFF << 24) | (argb & 0x00FFFFFF));
                    }
                }
            }
            BufferedImage trimmed = trimTransparent(img);
            return trimmed != null ? padImage(trimmed, 2) : new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        } else {
            BufferedImage trimmed = trimTransparent(img);
            return trimmed != null ? trimmed : new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        }
    }

    private void setupCanvasInteraction() {
        editCanvas.setOnScroll(e -> {
            if (workingImage == null) return;
            double factor = e.getDeltaY() > 0 ? 1.2 : (1.0 / 1.2);
            adjustZoom(factor);
            e.consume();
        });
        editCanvas.setOnMouseMoved(e -> {
            if (!pixelModeBtn.isSelected()) return;
            int[] pt = toPixelCoord(e.getX(), e.getY());
            int nx = pt != null ? pt[0] : -1;
            int ny = pt != null ? pt[1] : -1;
            if (nx != hoverGx || ny != hoverGy) {
                hoverGx = nx;
                hoverGy = ny;
                redrawCanvas();
            }
        });
        editCanvas.setOnMouseExited(e -> {
            hoverGx = -1;
            hoverGy = -1;
            redrawCanvas();
        });
        editCanvas.setOnMousePressed(e -> {
            if (e.getButton() == MouseButton.MIDDLE || (e.getButton() == MouseButton.PRIMARY && e.isShiftDown())) {
                panning = true;
                panStartMouseX = e.getX();
                panStartMouseY = e.getY();
                panStartX = panX;
                panStartY = panY;
                return;
            }
            if (!pixelModeBtn.isSelected() || workingImage == null) return;
            int[] pt = toPixelCoord(e.getX(), e.getY());
            if (pt == null) return;

            if (e.getButton() == MouseButton.PRIMARY && editTool == EditTool.EYEDROPPER) {
                int argb = workingImage.getRGB(pt[0], pt[1]);
                if (((argb >>> 24) & 0xFF) > 0) {
                    dotDrawColorPicker.setValue(Color.rgb((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF));
                }
                return;
            }
            if (e.getButton() != MouseButton.PRIMARY && e.getButton() != MouseButton.SECONDARY) return;

            pushUndo();
            draggingEdit = true;
            dragErasing = (e.getButton() == MouseButton.SECONDARY || editTool == EditTool.ERASER);
            lastGx = pt[0];
            lastGy = pt[1];
            applyDot(pt[0], pt[1], dragErasing);
            manuallyEdited = true;
            updateInfoLabel();
            redrawCanvas();
        });
        editCanvas.setOnMouseDragged(e -> {
            if (panning) {
                panX = panStartX + (e.getX() - panStartMouseX);
                panY = panStartY + (e.getY() - panStartMouseY);
                redrawCanvas();
                return;
            }
            if (!draggingEdit || workingImage == null) return;
            int[] pt = toPixelCoord(e.getX(), e.getY());
            if (pt == null) return;
            drawLineDots(lastGx, lastGy, pt[0], pt[1], dragErasing);
            lastGx = pt[0];
            lastGy = pt[1];
            hoverGx = pt[0];
            hoverGy = pt[1];
            redrawCanvas();
        });
        editCanvas.setOnMouseReleased(e -> {
            draggingEdit = false;
            panning = false;
        });
    }

    private void adjustZoom(double factor) {
        zoomFactor = Math.max(0.25, Math.min(8.0, zoomFactor * factor));
        updateZoomLabel();
        redrawCanvas();
    }

    private void resetZoomAndPan() {
        zoomFactor = 1.0;
        panX = 0.0;
        panY = 0.0;
        updateZoomLabel();
        redrawCanvas();
    }

    private void updateZoomLabel() {
        if (zoomPercentBtn != null) {
            zoomPercentBtn.setText(Math.round(zoomFactor * 100) + "%");
        }
    }

    private void applyDot(int x, int y, boolean erase) {
        if (workingImage == null || x < 0 || y < 0 || x >= workingImage.getWidth() || y >= workingImage.getHeight()) return;
        if (erase) {
            workingImage.setRGB(x, y, 0x00000000);
        } else {
            Color c = dotDrawColorPicker.getValue();
            int argb = (0xFF << 24)
                | ((int) Math.round(c.getRed() * 255) << 16)
                | ((int) Math.round(c.getGreen() * 255) << 8)
                | (int) Math.round(c.getBlue() * 255);
            workingImage.setRGB(x, y, argb);
        }
    }

    private void drawLineDots(int x0, int y0, int x1, int y1, boolean erase) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            applyDot(x0, y0, erase);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    private void pushUndo() {
        if (workingImage == null) return;
        undoStack.push(TextStamp.copyImage(workingImage));
        while (undoStack.size() > 30) undoStack.removeLast();
        undoBtn.setDisable(false);
    }

    private void performUndo() {
        if (undoStack.isEmpty()) return;
        workingImage = undoStack.pop();
        undoBtn.setDisable(undoStack.isEmpty());
        updateInfoLabel();
        redrawCanvas();
    }

    private void flipWorkingImage(boolean horizontal) {
        if (workingImage == null) return;
        pushUndo();
        int w = workingImage.getWidth(), h = workingImage.getHeight();
        BufferedImage flipped = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int sx = horizontal ? (w - 1 - x) : x;
                int sy = horizontal ? y : (h - 1 - y);
                flipped.setRGB(x, y, workingImage.getRGB(sx, sy));
            }
        }
        workingImage = flipped;
        manuallyEdited = true;
        redrawCanvas();
    }

    private double[] getDrawRect() {
        if (workingImage == null) return null;
        double cw = editCanvas.getWidth(), ch = editCanvas.getHeight();
        double pad = 24;
        double availW = Math.max(20, cw - pad * 2);
        double availH = Math.max(20, ch - pad * 2);
        int iw = workingImage.getWidth(), ih = workingImage.getHeight();
        double baseScale = Math.min(availW / iw, availH / ih);
        if (pixelModeBtn.isSelected()) {
            baseScale = Math.max(1.0, Math.floor(baseScale));
        } else {
            baseScale = Math.min(4.0, baseScale);
        }
        double scale = baseScale * zoomFactor;
        if (pixelModeBtn.isSelected()) {
            scale = Math.max(1.0, scale);
        }
        double dw = iw * scale, dh = ih * scale;
        double dx = Math.floor((cw - dw) / 2.0 + panX);
        double dy = Math.floor((ch - dh) / 2.0 + panY);
        return new double[]{dx, dy, dw, dh, scale};
    }

    private int[] toPixelCoord(double mx, double my) {
        double[] r = getDrawRect();
        if (r == null || workingImage == null) return null;
        int gx = (int) Math.floor((mx - r[0]) / r[4]);
        int gy = (int) Math.floor((my - r[1]) / r[4]);
        if (gx < 0 || gy < 0 || gx >= workingImage.getWidth() || gy >= workingImage.getHeight()) return null;
        return new int[]{gx, gy};
    }

    private void redrawCanvas() {
        double cw = editCanvas.getWidth(), ch = editCanvas.getHeight();
        GraphicsContext gc = editCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, cw, ch);
        if (workingImage == null) return;

        double[] r = getDrawRect();
        if (r == null) return;
        double dx = r[0], dy = r[1], dw = r[2], dh = r[3], scale = r[4];
        int iw = workingImage.getWidth(), ih = workingImage.getHeight();

        // 市松模様背景
        double tile = pixelModeBtn.isSelected() ? Math.max(6, scale) : 12;
        Color c1 = Color.rgb(228, 232, 238);
        Color c2 = Color.rgb(196, 202, 212);
        for (double y = 0; y < dh; y += tile) {
            for (double x = 0; x < dw; x += tile) {
                int ix = (int) Math.floor(x / tile);
                int iy = (int) Math.floor(y / tile);
                gc.setFill(((ix + iy) & 1) == 0 ? c1 : c2);
                gc.fillRect(dx + x, dy + y, Math.min(tile, dw - x), Math.min(tile, dh - y));
            }
        }

        // 本体描画
        Image fxImg = SwingFXUtils.toFXImage(workingImage, null);
        gc.setImageSmoothing(!pixelModeBtn.isSelected());
        gc.drawImage(fxImg, dx, dy, dw, dh);

        // ピクセルグリッド
        if (pixelModeBtn.isSelected() && gridCheck.isSelected() && scale >= 5.0) {
            gc.setStroke(Color.rgb(60, 70, 90, 0.28));
            gc.setLineWidth(1.0);
            for (int x = 0; x <= iw; x++) {
                double lx = dx + x * scale + 0.5;
                gc.strokeLine(lx, dy, lx, dy + dh);
            }
            for (int y = 0; y <= ih; y++) {
                double ly = dy + y * scale + 0.5;
                gc.strokeLine(dx, ly, dx + dw, ly);
            }
        }

        // 外枠
        gc.setStroke(Color.rgb(100, 116, 139, 0.8));
        gc.setLineWidth(1.5);
        gc.strokeRect(dx, dy, dw, dh);

        // ホバーセル強調
        if (pixelModeBtn.isSelected() && hoverGx >= 0 && hoverGy >= 0) {
            gc.setStroke(Color.web("#38BDF8"));
            gc.setLineWidth(2.0);
            gc.strokeRect(dx + hoverGx * scale + 1, dy + hoverGy * scale + 1, scale - 2, scale - 2);
        }
    }

    private void updateInfoLabel() {
        if (workingImage == null) {
            infoLabel.setText("サイズ: -");
            return;
        }
        String modeStr = pixelModeBtn.isSelected() ? "ドット文字スタンプ" : "通常テキスト (非ピクセル)";
        String editedStr = (pixelModeBtn.isSelected() && manuallyEdited) ? "  [手動微調整済み]" : "";
        infoLabel.setText(String.format("%s — %d × %d px%s", modeStr, workingImage.getWidth(), workingImage.getHeight(), editedStr));
    }

    private static BufferedImage trimTransparent(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((src.getRGB(x, y) >>> 24) & 0xFF) > 0) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return null;
        int tw = maxX - minX + 1, th = maxY - minY + 1;
        BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, tw, th, minX, minY, maxX + 1, maxY + 1, null);
        g.dispose();
        return out;
    }

    private static BufferedImage padImage(BufferedImage src, int pad) {
        BufferedImage out = new BufferedImage(src.getWidth() + pad * 2, src.getHeight() + pad * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, pad, pad, null);
        g.dispose();
        return out;
    }

    private static java.awt.Color fxToAwt(Color c) {
        if (c == null) return java.awt.Color.WHITE;
        return new java.awt.Color(
            (int) Math.round(c.getRed() * 255),
            (int) Math.round(c.getGreen() * 255),
            (int) Math.round(c.getBlue() * 255),
            (int) Math.round(c.getOpacity() * 255)
        );
    }

    private static Color awtToFx(java.awt.Color c) {
        if (c == null) return Color.WHITE;
        return Color.rgb(c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha() / 255.0);
    }
}
