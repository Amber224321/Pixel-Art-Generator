package com.pixelart.ui;

import com.pixelart.model.BrushSettings;
import com.pixelart.model.StampStore;
import com.pixelart.model.TextStamp;
import com.pixelart.processor.ShapeRenderer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 右インスペクター「ペン」タブ：
 * 上部に描画ツール6種を固定配置し、選択中のツールに応じて描画色と下部設定メニューを切り替えます。
 * ペンと消しゴムは独立したブラシ設定を記憶し、文字ツールでは最大12件＋ピン留め対応のスタンプ一覧を管理します。
 */
public class PenPanelView extends ScrollPane {

    public static final int MAX_STAMPS = 12;

    private final BrushSettings penBrushSettings;
    private final BrushSettings eraserBrushSettings;

    private final Map<RetouchToolbarView.ToolMode, ToggleButton> toolButtons = new EnumMap<>(RetouchToolbarView.ToolMode.class);
    private final ToggleGroup toolGroup = new ToggleGroup();

    // 表示切替カード群
    private final VBox colorCard;
    private final VBox penBrushCard;
    private final VBox eraserBrushCard;
    private final VBox bucketCard;
    private final VBox gradientCard;
    private final VBox eyedropperCard;
    private final VBox shapeCard;
    private final VBox textStampCard;
    private final VBox emptyGuideCard;

    // グラデーション設定
    private final ColorPicker gradientEndPicker;
    private final CheckBox gradientDitherCheck;

    // 図形ドット絵モード
    private final CheckBox shapePixelArtCheck;

    // 描画色
    private final ColorPicker colorPicker;
    private final Label hexLabel;
    private final Label hintLabel;

    // ペン / 消しゴム 個別サイズ同期用
    private NumericSliderControl penSizeCtrl;
    private NumericSliderControl eraserSizeCtrl;

    // スポイト自動復帰
    private final CheckBox eyedropperAutoReturnCheck;

    // テキストスタンプ関連
    private final ToggleButton stampNewLayerBtn;
    private final ToggleButton stampDirectBtn;
    private final VBox stampListBox;
    private final Label stampCountLabel;
    private final List<TextStamp> stamps = new ArrayList<>();
    private String selectedStampId = null;

    private RetouchToolbarView.ToolMode currentTool = RetouchToolbarView.ToolMode.PAN;

    private Consumer<RetouchToolbarView.ToolMode> onToolChanged;
    private Consumer<Color> onColorChanged;
    private Runnable onBrushSettingsChanged;
    private IntConsumer onBucketToleranceChanged;
    private Consumer<Boolean> onBucketContiguousChanged;
    private IntConsumer onShapeStrokeWidthChanged;
    private Consumer<String> onShapeTypeChanged;
    private Consumer<Boolean> onShapeFilledChanged;
    private Consumer<Boolean> onShapePixelArtChanged;
    private Runnable onCreateTextStampRequest;
    private Runnable onRegisterImageStampRequest;
    private Consumer<TextStamp> onExportStampPng;
    private Consumer<TextStamp> onSelectTextStamp;
    private Consumer<TextStamp> onEditTextStamp;

    private boolean syncingTool = false;
    private boolean syncingColor = false;

    public PenPanelView(BrushSettings penBrushSettings, BrushSettings eraserBrushSettings) {
        this.penBrushSettings = penBrushSettings;
        this.eraserBrushSettings = eraserBrushSettings;

        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        getStyleClass().add("inspector-scroll");

        VBox content = new VBox(11);
        content.setPadding(new Insets(11, 13, 16, 13));
        content.getStyleClass().add("inspector-content");

        // --- 1. 描画ツール（上部常時固定） ---
        VBox toolCard = createCard("描画ツール", null);
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 3.0);
            cc.setFillWidth(true);
            grid.getColumnConstraints().add(cc);
        }

        addToolButton(grid, 0, 0, RetouchToolbarView.ToolMode.PEN, Icons.PEN, "ペン", "ペン / ブラシ (B)\nPixel化ON時はドット描画、OFF時はブラシ描画");
        addToolButton(grid, 1, 0, RetouchToolbarView.ToolMode.ERASER, Icons.ERASER, "消しゴム", "消しゴム (E)\nクリック/ドラッグで透明化");
        addToolButton(grid, 2, 0, RetouchToolbarView.ToolMode.BUCKET, Icons.BUCKET, "塗りつぶし", "塗りつぶし (F)\n近似色領域を一括塗りつぶし");
        addToolButton(grid, 0, 1, RetouchToolbarView.ToolMode.EYEDROPPER, Icons.EYEDROPPER, "スポイト", "スポイト (I)\nキャンバスから描画色を取得");
        addToolButton(grid, 1, 1, RetouchToolbarView.ToolMode.SHAPE, Icons.SHAPE, "図形", "図形ツール (U)\n全18種類の図形を描画（Shiftで正円・正方形）");
        addToolButton(grid, 2, 1, RetouchToolbarView.ToolMode.TEXT, Icons.TEXT, "文字", "テキスト・画像スタンプ (T)\n専用ウィンドウで作成して貼付");

        ToggleButton gradBtn = new ToggleButton("グラデーション (G)");
        gradBtn.setGraphic(Icons.create(Icons.GRADIENT, 14));
        gradBtn.setMaxWidth(Double.MAX_VALUE);
        gradBtn.setPrefHeight(34);
        gradBtn.setToggleGroup(toolGroup);
        gradBtn.getStyleClass().add("pen-tool-btn");
        gradBtn.setTooltip(new Tooltip("グラデーション描画 (G)\n通常またはドット絵向けディザーグラデーション"));
        gradBtn.setOnAction(e -> {
            if (syncingTool) return;
            if (!gradBtn.isSelected()) { gradBtn.setSelected(true); return; }
            if (onToolChanged != null) onToolChanged.accept(RetouchToolbarView.ToolMode.GRADIENT);
        });
        toolButtons.put(RetouchToolbarView.ToolMode.GRADIENT, gradBtn);

        hintLabel = new Label("描画ツールを選択すると設定が表示されます");
        hintLabel.getStyleClass().add("hint-label");
        hintLabel.setWrapText(true);
        toolCard.getChildren().addAll(grid, gradBtn, hintLabel);

        // --- 2. 描画色（色を使うツールのみ表示） ---
        colorCard = createCard("描画色", null);
        HBox colorRow = new HBox(10);
        colorRow.setAlignment(Pos.CENTER_LEFT);
        colorPicker = new ColorPicker(Color.web("#111118"));
        colorPicker.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(colorPicker, Priority.ALWAYS);
        colorPicker.setTooltip(new Tooltip("描画色を選択"));
        hexLabel = new Label("#111118");
        hexLabel.getStyleClass().add("field-label");
        hexLabel.setMinWidth(Region.USE_PREF_SIZE);
        hexLabel.setAlignment(Pos.CENTER_RIGHT);
        colorPicker.setOnAction(e -> {
            Color c = colorPicker.getValue();
            updateHexLabel(c);
            if (!syncingColor && onColorChanged != null) {
                onColorChanged.accept(c);
            }
        });
        colorRow.getChildren().addAll(colorPicker, hexLabel);

        String[] quickHexes = {
            "#111118", "#555566", "#FFFFFF", "#E63946", "#F77F00",
            "#FCBF49", "#2A9D8F", "#38BDF8", "#3B82F6", "#A855F7"
        };
        FlowPane quickPalette = new FlowPane(5, 5);
        quickPalette.setAlignment(Pos.CENTER_LEFT);
        for (String hex : quickHexes) {
            Button swatch = new Button();
            swatch.getStyleClass().add("quick-color-btn");
            swatch.setStyle("-fx-background-color: " + hex + ";");
            swatch.setTooltip(new Tooltip(hex));
            swatch.setFocusTraversable(false);
            swatch.setOnAction(e -> {
                Color c = Color.web(hex);
                setDrawColor(c);
                if (onColorChanged != null) onColorChanged.accept(c);
            });
            quickPalette.getChildren().add(swatch);
        }
        colorCard.getChildren().addAll(colorRow, quickPalette);

        // --- 3A. ペン用ブラシ設定 ---
        penBrushCard = buildBrushCard("ペン設定", penBrushSettings, 4, true);

        // --- 3B. 消しゴム用ブラシ設定 ---
        eraserBrushCard = buildBrushCard("消しゴム設定", eraserBrushSettings, 8, false);

        // --- 3C. 塗りつぶし設定 ---
        bucketCard = createCard("塗りつぶし設定", null);
        NumericSliderControl tolCtrl = NumericSliderControl.forInt("許容度（近似色も塗る）", 0, 100, 0, 0, "%", v -> {
            if (onBucketToleranceChanged != null) onBucketToleranceChanged.accept((int) Math.round(v));
        });
        Label rangeLbl = new Label("塗り範囲");
        rangeLbl.getStyleClass().add("field-label");
        ToggleGroup rangeGroup = new ToggleGroup();
        ToggleButton contigBtn = new ToggleButton("隣接のみ");
        contigBtn.setToggleGroup(rangeGroup);
        contigBtn.setSelected(true);
        contigBtn.getStyleClass().add("segment-button");
        contigBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(contigBtn, Priority.ALWAYS);
        ToggleButton globalBtn = new ToggleButton("同色すべて");
        globalBtn.setToggleGroup(rangeGroup);
        globalBtn.getStyleClass().add("segment-button");
        globalBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(globalBtn, Priority.ALWAYS);
        contigBtn.setOnAction(e -> {
            contigBtn.setSelected(true);
            if (onBucketContiguousChanged != null) onBucketContiguousChanged.accept(true);
        });
        globalBtn.setOnAction(e -> {
            globalBtn.setSelected(true);
            if (onBucketContiguousChanged != null) onBucketContiguousChanged.accept(false);
        });
        HBox rangeSeg = new HBox(2, contigBtn, globalBtn);
        rangeSeg.getStyleClass().add("segmented-control");
        bucketCard.getChildren().addAll(tolCtrl, rangeLbl, rangeSeg);

        // --- 3C2. グラデーション設定 ---
        gradientCard = createCard("グラデーション設定", null);
        HBox gradEndRow = new HBox(8);
        gradEndRow.setAlignment(Pos.CENTER_LEFT);
        Label gradEndLbl = new Label("終点色:");
        gradEndLbl.getStyleClass().add("field-label");
        gradEndLbl.setMinWidth(Region.USE_PREF_SIZE);
        gradientEndPicker = new ColorPicker(Color.web("#38BDF8"));
        gradientEndPicker.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(gradientEndPicker, Priority.ALWAYS);
        gradEndRow.getChildren().addAll(gradEndLbl, gradientEndPicker);
        gradientDitherCheck = new CheckBox("ドット絵向けディザーグラデーション");
        gradientDitherCheck.setSelected(true);
        Label gradHint = new Label("始点色は上の「描画色」を使用します。キャンバスをドラッグして方向を指定してください。");
        gradHint.getStyleClass().add("hint-label");
        gradHint.setWrapText(true);
        gradientCard.getChildren().addAll(gradEndRow, gradientDitherCheck, gradHint);

        // --- 3D. スポイト設定 ---
        eyedropperCard = createCard("スポイト設定", null);
        eyedropperAutoReturnCheck = new CheckBox("色を取得したら自動でペンに戻る");
        eyedropperAutoReturnCheck.setSelected(true);
        Label eyeHint = new Label("キャンバス上の任意のピクセルをクリックすると描画色として取り込みます。");
        eyeHint.getStyleClass().add("hint-label");
        eyeHint.setWrapText(true);
        eyedropperCard.getChildren().addAll(eyedropperAutoReturnCheck, eyeHint);

        // --- 3E. 図形設定（全18種類グリッド） ---
        shapeCard = createCard("図形設定", null);
        Label sLbl = new Label("図形の種類（全18種）");
        sLbl.getStyleClass().add("field-label");

        GridPane shapeGrid = new GridPane();
        shapeGrid.setHgap(4);
        shapeGrid.setVgap(4);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 3.0);
            cc.setFillWidth(true);
            shapeGrid.getColumnConstraints().add(cc);
        }
        ToggleGroup shapeGroup = new ToggleGroup();
        ShapeRenderer.ShapeKind[] kinds = ShapeRenderer.ShapeKind.values();
        for (int i = 0; i < kinds.length; i++) {
            ShapeRenderer.ShapeKind kind = kinds[i];
            ToggleButton btn = new ToggleButton(kind.getLabel());
            btn.setToggleGroup(shapeGroup);
            btn.getStyleClass().add("chip-button");
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setPrefHeight(27);
            if (kind == ShapeRenderer.ShapeKind.RECT) {
                btn.setSelected(true);
            }
            btn.setOnAction(e -> {
                btn.setSelected(true);
                if (onShapeTypeChanged != null) onShapeTypeChanged.accept(kind.getCode());
            });
            shapeGrid.add(btn, i % 3, i / 3);
        }

        CheckBox fillCheck = new CheckBox("塗りつぶし（直線・矢印以外）");
        fillCheck.setOnAction(e -> {
            if (onShapeFilledChanged != null) onShapeFilledChanged.accept(fillCheck.isSelected());
        });
        shapePixelArtCheck = new CheckBox("ドット絵モード（アンチエイリアスOFF）");
        shapePixelArtCheck.setSelected(true);
        shapePixelArtCheck.setOnAction(e -> {
            if (onShapePixelArtChanged != null) onShapePixelArtChanged.accept(shapePixelArtCheck.isSelected());
        });
        Label shiftHint = new Label("※ Shiftキーを押しながらドラッグで正方形・正円・45°直線");
        shiftHint.getStyleClass().add("hint-label");
        shiftHint.setWrapText(true);
        NumericSliderControl swCtrl = NumericSliderControl.forInt("線幅", 1, 32, 4, 4, "px", v -> {
            if (onShapeStrokeWidthChanged != null) onShapeStrokeWidthChanged.accept((int) Math.round(v));
        });
        shapeCard.getChildren().addAll(sLbl, shapeGrid, fillCheck, shapePixelArtCheck, swCtrl, shiftHint);

        // --- 3F. テキスト＆画像スタンプ設定 & 保存一覧 ---
        textStampCard = createCard("テキスト / 画像スタンプ", null);

        Button createStampBtn = new Button("テキストスタンプを作成...");
        createStampBtn.setGraphic(Icons.create(Icons.PLUS, 14));
        createStampBtn.getStyleClass().add("primary-button");
        createStampBtn.setMaxWidth(Double.MAX_VALUE);
        createStampBtn.setOnAction(e -> {
            if (onCreateTextStampRequest != null) onCreateTextStampRequest.run();
        });

        Button regImgStampBtn = new Button("選択/レイヤーを画像スタンプ登録");
        regImgStampBtn.setGraphic(Icons.create(Icons.IMAGE_UPLOAD, 14));
        regImgStampBtn.getStyleClass().add("toolbar-button");
        regImgStampBtn.setMaxWidth(Double.MAX_VALUE);
        regImgStampBtn.setTooltip(new Tooltip("現在の選択範囲（未選択時はアクティブレイヤー）をスタンプ一覧に登録します"));
        regImgStampBtn.setOnAction(e -> {
            if (onRegisterImageStampRequest != null) onRegisterImageStampRequest.run();
        });

        Label destLbl = new Label("ドット文字スタンプの貼り付け先");
        destLbl.getStyleClass().add("field-label");
        ToggleGroup destGroup = new ToggleGroup();
        stampNewLayerBtn = new ToggleButton("新規レイヤー");
        stampNewLayerBtn.setToggleGroup(destGroup);
        stampNewLayerBtn.setSelected(true);
        stampNewLayerBtn.getStyleClass().add("segment-button");
        stampNewLayerBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(stampNewLayerBtn, Priority.ALWAYS);
        stampNewLayerBtn.setOnAction(e -> stampNewLayerBtn.setSelected(true));

        stampDirectBtn = new ToggleButton("直描き");
        stampDirectBtn.setToggleGroup(destGroup);
        stampDirectBtn.getStyleClass().add("segment-button");
        stampDirectBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(stampDirectBtn, Priority.ALWAYS);
        stampDirectBtn.setOnAction(e -> stampDirectBtn.setSelected(true));

        HBox destSeg = new HBox(2, stampNewLayerBtn, stampDirectBtn);
        destSeg.getStyleClass().add("segmented-control");

        Label normalNote = new Label("※ 通常テキスト（非ピクセル）は常に新規レイヤーとして上に追加されます");
        normalNote.getStyleClass().add("hint-label");
        normalNote.setWrapText(true);

        HBox listHeader = new HBox(6);
        listHeader.setAlignment(Pos.CENTER_LEFT);
        Label listTitle = new Label("保存済みスタンプ");
        listTitle.getStyleClass().add("field-label");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        stampCountLabel = new Label("0 / " + MAX_STAMPS);
        stampCountLabel.getStyleClass().add("hint-label");
        listHeader.getChildren().addAll(listTitle, sp, stampCountLabel);

        stampListBox = new VBox(6);
        // 永続保存されたスタンプを復元
        stamps.addAll(StampStore.loadAll());
        refreshStampListUI();

        Label placeTip = new Label("※ 配置中：ホイールで拡大縮小 / Rキーで90°回転 / Escで解除");
        placeTip.getStyleClass().add("hint-label");
        placeTip.setWrapText(true);

        textStampCard.getChildren().addAll(createStampBtn, regImgStampBtn, destLbl, destSeg, normalNote, placeTip, new Separator(), listHeader, stampListBox);

        // --- 3G. 左ツールバー選択時の案内 ---
        emptyGuideCard = createCard("ツールガイド", null);
        Label emptyLbl = new Label("上の描画ツール（ペン・消しゴム・塗りつぶし・スポイト・図形・文字・グラデーション）を選択すると、ここに専用の設定メニューが表示されます。");
        emptyLbl.getStyleClass().add("hint-label");
        emptyLbl.setWrapText(true);
        emptyGuideCard.getChildren().add(emptyLbl);

        content.getChildren().addAll(
            toolCard, colorCard,
            penBrushCard, eraserBrushCard, bucketCard, gradientCard, eyedropperCard, shapeCard, textStampCard, emptyGuideCard
        );
        setContent(content);
        updatePanelsForTool(RetouchToolbarView.ToolMode.PAN);
    }

    private VBox buildBrushCard(String title, BrushSettings settings, int defaultSize, boolean isPen) {
        Button resetBtn = new Button("リセット");
        resetBtn.getStyleClass().add("mini-link-button");
        resetBtn.setTooltip(new Tooltip(title + "を初期値に戻します"));
        VBox card = createCard(title, resetBtn);

        Label typeLbl = new Label("ブラシ形状");
        typeLbl.getStyleClass().add("field-label");
        ComboBox<BrushSettings.BrushType> typeCombo = new ComboBox<>();
        typeCombo.getItems().addAll(BrushSettings.BrushType.values());
        typeCombo.setValue(settings.getBrushType());
        typeCombo.setMaxWidth(Double.MAX_VALUE);

        NumericSliderControl sizeCtrl = NumericSliderControl.forInt("太さ（[ / ] キーでも変更可）", 1, 64, settings.getSize(), defaultSize, "px", v -> {
            settings.setSize((int) Math.round(v));
            notifyBrushChanged();
        });
        if (isPen) penSizeCtrl = sizeCtrl;
        else eraserSizeCtrl = sizeCtrl;

        NumericSliderControl opacityCtrl = NumericSliderControl.forInt("不透明度", 1, 100, settings.getOpacity(), 100, "%", v -> {
            settings.setOpacity((int) Math.round(v));
            notifyBrushChanged();
        });

        NumericSliderControl hardnessCtrl = NumericSliderControl.forInt("硬さ（ソフトブラシ用）", 0, 100, settings.getHardness(), 50, "%", v -> {
            settings.setHardness((int) Math.round(v));
            notifyBrushChanged();
        });
        Runnable syncHardness = () -> hardnessCtrl.setDisable(settings.getBrushType() != BrushSettings.BrushType.SOFT_ROUND);
        syncHardness.run();

        typeCombo.setOnAction(e -> {
            if (typeCombo.getValue() != null) {
                settings.setBrushType(typeCombo.getValue());
                syncHardness.run();
                notifyBrushChanged();
            }
        });

        Label symLbl = new Label("対称描画（ミラー）");
        symLbl.getStyleClass().add("field-label");
        ComboBox<BrushSettings.SymmetryMode> symCombo = new ComboBox<>();
        symCombo.getItems().addAll(BrushSettings.SymmetryMode.values());
        symCombo.setValue(settings.getSymmetry());
        symCombo.setMaxWidth(Double.MAX_VALUE);
        symCombo.setTooltip(new Tooltip("左右・上下・4方向のミラー対称描画"));
        symCombo.setOnAction(e -> {
            if (symCombo.getValue() != null) {
                settings.setSymmetry(symCombo.getValue());
                notifyBrushChanged();
            }
        });

        resetBtn.setOnAction(e -> {
            settings.setBrushType(BrushSettings.BrushType.HARD_ROUND);
            settings.setSize(defaultSize);
            settings.setOpacity(100);
            settings.setHardness(50);
            settings.setSymmetry(BrushSettings.SymmetryMode.NONE);
            typeCombo.setValue(settings.getBrushType());
            sizeCtrl.setValue(defaultSize);
            opacityCtrl.setValue(100);
            hardnessCtrl.setValue(50);
            symCombo.setValue(settings.getSymmetry());
            syncHardness.run();
            notifyBrushChanged();
        });

        card.getChildren().addAll(typeLbl, typeCombo, sizeCtrl, opacityCtrl, hardnessCtrl, symLbl, symCombo);
        return card;
    }

    private VBox createCard(String title, Node action) {
        VBox card = new VBox(8);
        card.getStyleClass().add("control-card");
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        Label lbl = new Label(title);
        lbl.getStyleClass().add("section-header");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        row.getChildren().addAll(lbl, sp);
        if (action != null) row.getChildren().add(action);
        card.getChildren().add(row);
        return card;
    }

    private void addToolButton(GridPane grid, int col, int row, RetouchToolbarView.ToolMode mode,
                               String iconPath, String text, String tooltip) {
        ToggleButton btn = new ToggleButton(text);
        btn.setGraphic(Icons.create(iconPath, 15));
        btn.setContentDisplay(ContentDisplay.TOP);
        btn.setGraphicTextGap(4);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setPrefHeight(52);
        btn.setToggleGroup(toolGroup);
        btn.getStyleClass().add("pen-tool-btn");
        btn.setTooltip(new Tooltip(tooltip));
        btn.setOnAction(e -> {
            if (syncingTool) return;
            if (!btn.isSelected()) {
                btn.setSelected(true);
                return;
            }
            if (onToolChanged != null) {
                onToolChanged.accept(mode);
            }
        });
        toolButtons.put(mode, btn);
        grid.add(btn, col, row);
    }

    public void syncSelectedTool(RetouchToolbarView.ToolMode mode) {
        currentTool = mode != null ? mode : RetouchToolbarView.ToolMode.PAN;
        syncingTool = true;
        ToggleButton btn = toolButtons.get(currentTool);
        if (btn != null) {
            btn.setSelected(true);
        } else {
            toolGroup.selectToggle(null);
        }
        updatePanelsForTool(currentTool);
        syncingTool = false;
    }

    private void updatePanelsForTool(RetouchToolbarView.ToolMode mode) {
        boolean showColor = (mode == RetouchToolbarView.ToolMode.PEN
            || mode == RetouchToolbarView.ToolMode.BUCKET
            || mode == RetouchToolbarView.ToolMode.GRADIENT
            || mode == RetouchToolbarView.ToolMode.SHAPE
            || mode == RetouchToolbarView.ToolMode.TEXT);

        setCardVisible(colorCard, showColor);
        setCardVisible(penBrushCard, mode == RetouchToolbarView.ToolMode.PEN);
        setCardVisible(eraserBrushCard, mode == RetouchToolbarView.ToolMode.ERASER);
        setCardVisible(bucketCard, mode == RetouchToolbarView.ToolMode.BUCKET);
        setCardVisible(gradientCard, mode == RetouchToolbarView.ToolMode.GRADIENT);
        setCardVisible(eyedropperCard, mode == RetouchToolbarView.ToolMode.EYEDROPPER);
        setCardVisible(shapeCard, mode == RetouchToolbarView.ToolMode.SHAPE);
        setCardVisible(textStampCard, mode == RetouchToolbarView.ToolMode.TEXT);

        boolean isDrawTool = toolButtons.containsKey(mode);
        setCardVisible(emptyGuideCard, !isDrawTool);

        String hint = switch (mode) {
            case PEN -> "ペン描画中：ドラッグで線を描きます（[ / ] で太さ変更）";
            case ERASER -> "消しゴム中：ドラッグで透明化します（[ / ] で太さ変更）";
            case BUCKET -> "塗りつぶし中：クリックした領域を一括で塗ります";
            case GRADIENT -> "グラデーション中：始点から終点へドラッグしてください";
            case EYEDROPPER -> "スポイト中：クリックした位置の色を取得します";
            case SHAPE -> "図形描画中：キャンバス上でドラッグ（Shiftで正円・正方形）";
            case TEXT -> "スタンプを作成・登録し、下の一覧から選んで書き込みます";
            default -> "描画ツールを選ぶとキャンバス上でペイントできます";
        };
        hintLabel.setText(hint);
    }

    private static void setCardVisible(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    // --- スタンプ履歴管理（最大12件＋ピン留め保護） ---

    public void addOrUpdateStamp(TextStamp stamp) {
        if (stamp == null) return;
        int existingIdx = -1;
        for (int i = 0; i < stamps.size(); i++) {
            if (stamps.get(i).getId().equals(stamp.getId())) {
                existingIdx = i;
                break;
            }
        }
        if (existingIdx >= 0) {
            stamps.remove(existingIdx);
            stamps.add(0, stamp);
        } else {
            stamps.add(0, stamp);
            enforceStampLimit();
        }
        StampStore.saveAll(stamps);
        refreshStampListUI();
    }

    private void enforceStampLimit() {
        while (stamps.size() > MAX_STAMPS) {
            // ピン留めされていない一番古い（末尾側の）スタンプを削除
            int removeIdx = -1;
            for (int i = stamps.size() - 1; i >= 0; i--) {
                if (!stamps.get(i).isPinned()) {
                    removeIdx = i;
                    break;
                }
            }
            if (removeIdx < 0) {
                // 全件ピン留めされている場合は末尾を削除
                removeIdx = stamps.size() - 1;
            }
            stamps.remove(removeIdx);
        }
    }

    public void setSelectedStamp(TextStamp stamp) {
        this.selectedStampId = (stamp != null) ? stamp.getId() : null;
        refreshStampListUI();
    }

    private void refreshStampListUI() {
        stampListBox.getChildren().clear();
        stampCountLabel.setText(stamps.size() + " / " + MAX_STAMPS);

        if (stamps.isEmpty()) {
            Label empty = new Label("まだ保存されたスタンプはありません。\n「テキストスタンプを作成...」で文字を保存するとここに並び、クリックでキャンバスへ書き込みできます。");
            empty.getStyleClass().add("hint-label");
            empty.setWrapText(true);
            stampListBox.getChildren().add(empty);
            return;
        }

        // ピン留め済みを上に表示
        List<TextStamp> ordered = new ArrayList<>();
        for (TextStamp s : stamps) if (s.isPinned()) ordered.add(s);
        for (TextStamp s : stamps) if (!s.isPinned()) ordered.add(s);

        for (TextStamp stamp : ordered) {
            boolean isSelected = stamp.getId().equals(selectedStampId);
            HBox card = new HBox(7);
            card.setAlignment(Pos.CENTER_LEFT);
            card.getStyleClass().add("layer-card");
            if (isSelected) {
                card.getStyleClass().add("stamp-card-selected");
            }
            card.setCursor(javafx.scene.Cursor.HAND);
            card.setOnMouseClicked(e -> {
                if (isSelected) {
                    // 選択中カードを再クリックで解除
                    setSelectedStamp(null);
                    if (onSelectTextStamp != null) onSelectTextStamp.accept(null);
                } else {
                    setSelectedStamp(stamp);
                    if (onSelectTextStamp != null) onSelectTextStamp.accept(stamp);
                }
            });

            ImageView iv = new ImageView(stamp.getFxImage());
            iv.setPreserveRatio(true);
            iv.setSmooth(!stamp.isPixelMode());
            iv.setFitWidth(36);
            iv.setFitHeight(28);
            StackPane thumb = new StackPane(iv);
            thumb.setPrefSize(38, 30);
            thumb.setMinSize(38, 30);
            thumb.setMaxSize(38, 30);
            thumb.getStyleClass().add("layer-thumb-box");

            VBox info = new VBox(1);
            HBox.setHgrow(info, Priority.ALWAYS);
            Label nameLbl = new Label(stamp.getDisplayLabel());
            nameLbl.getStyleClass().add("layer-card-title");
            String typeTag = stamp.isPixelMode() ? "ドット" : "通常";
            String sizeStr = stamp.getImage() != null
                ? stamp.getImage().getWidth() + "×" + stamp.getImage().getHeight()
                : "-";
            String statusSuffix = isSelected ? " ・ 【選択中】" : (stamp.isPinned() ? " ・ ピン留め" : "");
            Label metaLbl = new Label(typeTag + " ・ " + sizeStr + statusSuffix);
            metaLbl.getStyleClass().add(isSelected ? "section-header" : "hint-label");
            if (isSelected) {
                metaLbl.setStyle("-fx-font-size: 11px;");
            }
            info.getChildren().addAll(nameLbl, metaLbl);

            ToggleButton pinBtn = new ToggleButton();
            pinBtn.setGraphic(Icons.create(Icons.PIN, 12));
            pinBtn.setSelected(stamp.isPinned());
            pinBtn.getStyleClass().add("stamp-mini-btn");
            pinBtn.setTooltip(new Tooltip(stamp.isPinned() ? "ピン留め解除" : "ピン留め（上限で消えないように保護）"));
            pinBtn.setFocusTraversable(false);
            pinBtn.setOnMouseClicked(e -> e.consume());
            pinBtn.setOnAction(e -> {
                stamp.setPinned(pinBtn.isSelected());
                StampStore.saveAll(stamps);
                refreshStampListUI();
            });

            Button savePngBtn = new Button();
            savePngBtn.setGraphic(Icons.create(Icons.DOWNLOAD, 12));
            savePngBtn.getStyleClass().add("stamp-mini-btn");
            savePngBtn.setTooltip(new Tooltip("このスタンプを単体PNG保存"));
            savePngBtn.setFocusTraversable(false);
            savePngBtn.setOnMouseClicked(e -> e.consume());
            savePngBtn.setOnAction(e -> {
                if (onExportStampPng != null) onExportStampPng.accept(stamp);
            });

            Button editBtn = new Button();
            editBtn.setGraphic(Icons.create(Icons.PEN, 12));
            editBtn.getStyleClass().add("stamp-mini-btn");
            editBtn.setTooltip(new Tooltip("このスタンプを再編集"));
            editBtn.setFocusTraversable(false);
            editBtn.setOnMouseClicked(e -> e.consume());
            editBtn.setOnAction(e -> {
                if (onEditTextStamp != null) onEditTextStamp.accept(stamp);
            });

            Button delBtn = new Button();
            delBtn.setGraphic(Icons.create(Icons.TRASH, 12));
            delBtn.getStyleClass().add("stamp-mini-btn");
            delBtn.setTooltip(new Tooltip("一覧から削除"));
            delBtn.setFocusTraversable(false);
            delBtn.setOnMouseClicked(e -> e.consume());
            delBtn.setOnAction(e -> {
                if (stamp.getId().equals(selectedStampId)) {
                    selectedStampId = null;
                    if (onSelectTextStamp != null) onSelectTextStamp.accept(null);
                }
                stamps.remove(stamp);
                StampStore.saveAll(stamps);
                refreshStampListUI();
            });

            card.getChildren().addAll(thumb, info, pinBtn, savePngBtn, editBtn, delBtn);
            stampListBox.getChildren().add(card);
        }
    }

    public boolean isPixelStampAsNewLayer() {
        return stampNewLayerBtn.isSelected();
    }

    public boolean isEyedropperAutoReturn() {
        return eyedropperAutoReturnCheck.isSelected();
    }

    public void setDrawColor(Color color) {
        if (color == null) return;
        syncingColor = true;
        colorPicker.setValue(color);
        updateHexLabel(color);
        syncingColor = false;
    }

    private void updateHexLabel(Color color) {
        if (color == null) return;
        String hex = String.format("#%02X%02X%02X",
            (int) Math.round(color.getRed() * 255),
            (int) Math.round(color.getGreen() * 255),
            (int) Math.round(color.getBlue() * 255));
        hexLabel.setText(hex);
    }

    public void adjustActiveBrushSize(int delta) {
        if (currentTool == RetouchToolbarView.ToolMode.ERASER) {
            int clamped = Math.max(1, Math.min(64, eraserBrushSettings.getSize() + delta));
            eraserBrushSettings.setSize(clamped);
            eraserSizeCtrl.setValue(clamped);
            notifyBrushChanged();
        } else if (currentTool == RetouchToolbarView.ToolMode.PEN) {
            int clamped = Math.max(1, Math.min(64, penBrushSettings.getSize() + delta));
            penBrushSettings.setSize(clamped);
            penSizeCtrl.setValue(clamped);
            notifyBrushChanged();
        }
    }

    private void notifyBrushChanged() {
        if (onBrushSettingsChanged != null) onBrushSettingsChanged.run();
    }

    public void setOnToolChanged(Consumer<RetouchToolbarView.ToolMode> c) { this.onToolChanged = c; }
    public void setOnColorChanged(Consumer<Color> c) { this.onColorChanged = c; }
    public void setOnBrushSettingsChanged(Runnable r) { this.onBrushSettingsChanged = r; }
    public void setOnBucketToleranceChanged(IntConsumer c) { this.onBucketToleranceChanged = c; }
    public void setOnBucketContiguousChanged(Consumer<Boolean> c) { this.onBucketContiguousChanged = c; }
    public void setOnShapeStrokeWidthChanged(IntConsumer c) { this.onShapeStrokeWidthChanged = c; }
    public void setOnShapeTypeChanged(Consumer<String> c) { this.onShapeTypeChanged = c; }
    public Color getGradientEndColor() { return gradientEndPicker.getValue(); }
    public boolean isGradientDither() { return gradientDitherCheck.isSelected(); }
    public boolean isShapePixelArtMode() { return shapePixelArtCheck.isSelected(); }

    public void setOnShapeFilledChanged(Consumer<Boolean> c) { this.onShapeFilledChanged = c; }
    public void setOnShapePixelArtChanged(Consumer<Boolean> c) { this.onShapePixelArtChanged = c; }
    public void setOnCreateTextStampRequest(Runnable r) { this.onCreateTextStampRequest = r; }
    public void setOnRegisterImageStampRequest(Runnable r) { this.onRegisterImageStampRequest = r; }
    public void setOnExportStampPng(Consumer<TextStamp> c) { this.onExportStampPng = c; }
    public void setOnSelectTextStamp(Consumer<TextStamp> c) { this.onSelectTextStamp = c; }
    public void setOnEditTextStamp(Consumer<TextStamp> c) { this.onEditTextStamp = c; }
}
