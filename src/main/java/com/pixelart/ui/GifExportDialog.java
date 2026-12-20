package com.pixelart.ui;

import com.pixelart.model.DocumentModel;
import com.pixelart.model.ImageEditConfig;
import com.pixelart.model.ImageLayer;
import com.pixelart.model.PixelConfig;
import com.pixelart.processor.AnimatedGifWriter;
import com.pixelart.processor.EffectLayerGenerator;
import com.pixelart.processor.ImageEditProcessor;
import com.pixelart.processor.PixelConverter;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * GIFアニメーション書き出し専用モーダルウィンドウ。
 * ・左上：実際に保存されるGIFのループ再生プレビュー
 * ・左下：GIF化する各フレーム画像を左から右へ羅列したタイムライン（各フレーム表示時間付き）
 * ・右側：FPS/ms切替・レイヤー役割＆個別表示時間・出力倍率・全10種エフェクト詳細生成
 */
public class GifExportDialog extends Stage {

    public enum PlayPattern {
        LOOP("通常ループ (1→2→3)"),
        PING_PONG("ピンポン往復 (1→2→3→2)"),
        ACCUMULATE("累積重ね (1→1+2→1+2+3)");

        private final String label;
        PlayPattern(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private final DocumentModel documentModel;
    private final ImageEditConfig editConfig;
    private final PixelConfig pixelConfig;
    private File lastDirectory;
    private final Runnable onDocumentModified;

    // プレビュー & フレーム列
    private final StackPane previewHolder;
    private final Canvas previewCanvas;
    private final Label frameInfoLabel;
    private final Label outputSizeLabel;
    private final ToggleButton playPauseBtn;
    private final HBox frameStripBox;
    private final ScrollPane frameStripScroll;

    // 再生・タイミング設定
    private ComboBox<PlayPattern> patternCombo;
    private boolean useMsMode = false;
    private int baseDelayMs = 125; // デフォルト 8 FPS = 125ms
    private NumericSliderControl fpsCtrl;
    private NumericSliderControl msCtrl;
    private Label timingSummaryLabel;
    private CheckBox infiniteLoopCheck;
    private Spinner<Integer> loopCountSpin;

    // レイヤー役割 & 個別時間
    private VBox layerRolesBox;

    // 出力設定
    private CheckBox applyPipelineCheck;
    private ComboBox<Integer> scaleCombo;

    // 簡易エフェクト詳細生成
    private ComboBox<EffectLayerGenerator.EffectType> effectTypeCombo;
    private NumericSliderControl effectFramesCtrl;
    private NumericSliderControl effectDensityCtrl;
    private NumericSliderControl effectAngleCtrl;
    private HBox effectDirBox;
    private ToggleButton dirRightBtn;
    private ToggleButton dirLeftBtn;
    private HBox speedLineModeBox;
    private CheckBox radialSpeedCheck;
    private NumericSliderControl effectLengthCtrl;
    private NumericSliderControl effectSizeCtrl;
    private NumericSliderControl effectOpacityCtrl;
    private HBox effectRegionBox;
    private ComboBox<EffectLayerGenerator.Region> effectRegionCombo;
    private CheckBox cloudTwoToneCheck;
    private ColorPicker effectColorPicker;
    private long effectSeed = 101L;
    private Label seedLabel;

    private final Label statusLabel;
    private final Button exportBtn;

    // アニメーション状態
    private List<BufferedImage> builtAwtFrames = List.of();
    private List<Image> builtFxFrames = List.of();
    private int[] builtDelaysMs = new int[0];
    private final List<StackPane> thumbTiles = new ArrayList<>();
    private final List<Label> thumbLabels = new ArrayList<>();
    private int currentFrameIdx = 0;
    private boolean isPlaying = true;
    private Timeline playTimeline;

    private final ExecutorService buildExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gif-preview-builder");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong buildGeneration = new AtomicLong(0);

    public GifExportDialog(Stage owner, DocumentModel documentModel, ImageEditConfig editConfig,
                           PixelConfig pixelConfig, File initialDir, Runnable onDocumentModified) {
        this.documentModel = documentModel;
        this.editConfig = editConfig.copy();
        this.pixelConfig = pixelConfig.copy();
        this.lastDirectory = initialDir;
        this.onDocumentModified = onDocumentModified;

        initOwner(owner);
        initModality(Modality.APPLICATION_MODAL);
        setTitle("GIF アニメーション書き出し");
        setMinWidth(980);
        setMinHeight(660);

        BorderPane root = new BorderPane();
        root.getStyleClass().add("batch-dialog");

        // === 左側（左上：プレビュー + 左下：フレーム横並び列） ===
        VBox leftArea = new VBox(10);
        leftArea.setPadding(new Insets(12, 10, 12, 12));

        previewCanvas = new Canvas(480, 340);
        previewHolder = new StackPane(previewCanvas);
        previewHolder.getStyleClass().add("canvas-container");
        previewHolder.setMinSize(320, 240);
        VBox.setVgrow(previewHolder, Priority.ALWAYS);

        previewHolder.widthProperty().addListener((o, ov, nv) -> {
            previewCanvas.setWidth(Math.max(10, nv.doubleValue()));
            drawCurrentFrame();
        });
        previewHolder.heightProperty().addListener((o, ov, nv) -> {
            previewCanvas.setHeight(Math.max(10, nv.doubleValue()));
            drawCurrentFrame();
        });

        playPauseBtn = new ToggleButton("一時停止");
        playPauseBtn.setSelected(true);
        playPauseBtn.getStyleClass().add("toolbar-toggle");
        playPauseBtn.setOnAction(e -> {
            isPlaying = playPauseBtn.isSelected();
            playPauseBtn.setText(isPlaying ? "一時停止" : "再生");
            updateTimelineState();
        });

        Button prevFrameBtn = new Button("◀");
        prevFrameBtn.getStyleClass().add("icon-button");
        prevFrameBtn.setOnAction(e -> stepFrame(-1));

        Button nextFrameBtn = new Button("▶");
        nextFrameBtn.getStyleClass().add("icon-button");
        nextFrameBtn.setOnAction(e -> stepFrame(1));

        frameInfoLabel = new Label("Frame 0 / 0");
        frameInfoLabel.getStyleClass().add("value-badge");

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        outputSizeLabel = new Label("出力: -");
        outputSizeLabel.getStyleClass().add("status-meta");

        HBox previewBar = new HBox(8, playPauseBtn, prevFrameBtn, nextFrameBtn, frameInfoLabel, sp, outputSizeLabel);
        previewBar.setAlignment(Pos.CENTER_LEFT);

        Label stripTitle = new Label("GIFフレーム一覧 (左から右へ順に再生・クリックでプレビュー移動)");
        stripTitle.getStyleClass().add("field-label");

        frameStripBox = new HBox(8);
        frameStripBox.setPadding(new Insets(8));
        frameStripBox.setAlignment(Pos.CENTER_LEFT);

        frameStripScroll = new ScrollPane(frameStripBox);
        frameStripScroll.setFitToHeight(true);
        frameStripScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        frameStripScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        frameStripScroll.setPrefHeight(136);
        frameStripScroll.setMinHeight(136);
        frameStripScroll.getStyleClass().add("gif-frame-strip");

        leftArea.getChildren().addAll(previewHolder, previewBar, stripTitle, frameStripScroll);
        root.setCenter(leftArea);

        // === 右側（右いっぱいに各種設定） ===
        BorderPane rightPanel = new BorderPane();
        rightPanel.getStyleClass().add("inspector-panel");
        rightPanel.setPrefWidth(392);
        rightPanel.setMinWidth(356);

        VBox settingsContent = new VBox(11);
        settingsContent.setPadding(new Insets(12, 14, 16, 14));
        settingsContent.getStyleClass().add("inspector-content");
        settingsContent.getChildren().addAll(
            buildPlaySettingsCard(),
            buildLayerRolesCard(),
            buildOutputSettingsCard(),
            buildEffectGeneratorCard()
        );

        ScrollPane rightScroll = new ScrollPane(settingsContent);
        rightScroll.setFitToWidth(true);
        rightScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        rightScroll.getStyleClass().add("inspector-scroll");
        rightPanel.setCenter(rightScroll);

        statusLabel = new Label("準備完了");
        statusLabel.getStyleClass().add("status-meta");

        Button closeBtn = new Button("閉じる");
        closeBtn.getStyleClass().add("toolbar-button");
        closeBtn.setOnAction(e -> close());

        exportBtn = new Button("GIFを保存...");
        exportBtn.setGraphic(Icons.create(Icons.DOWNLOAD, 14));
        exportBtn.getStyleClass().add("primary-button");
        HBox.setHgrow(exportBtn, Priority.ALWAYS);
        exportBtn.setMaxWidth(Double.MAX_VALUE);
        exportBtn.setOnAction(e -> exportGifFile());

        HBox btnRow = new HBox(8, closeBtn, exportBtn);
        VBox footer = new VBox(6, statusLabel, btnRow);
        footer.setPadding(new Insets(10, 14, 12, 14));
        footer.getStyleClass().add("inspector-footer");
        rightPanel.setBottom(footer);

        root.setRight(rightPanel);

        Scene scene = new Scene(root, 1060, 700);
        if (owner != null && owner.getScene() != null) {
            scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        setScene(scene);

        setOnHidden(e -> cleanup());

        updateEffectControlsVisibility();
        refreshLayerRolesUI();
        rebuildFramesAsync();
    }

    private VBox createCard(String title, javafx.scene.Node action) {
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

    private VBox buildPlaySettingsCard() {
        VBox card = createCard("再生・タイミング設定", null);

        Label patLbl = new Label("再生パターン");
        patLbl.getStyleClass().add("field-label");
        patternCombo = new ComboBox<>();
        patternCombo.getItems().addAll(PlayPattern.values());
        patternCombo.setValue(PlayPattern.LOOP);
        patternCombo.setMaxWidth(Double.MAX_VALUE);
        patternCombo.setOnAction(e -> rebuildFramesAsync());

        // FPS / ms 切替セグメント
        HBox unitSeg = new HBox(3);
        unitSeg.getStyleClass().add("segmented-control");
        ToggleGroup unitGroup = new ToggleGroup();
        ToggleButton fpsModeBtn = new ToggleButton("FPS 指定");
        fpsModeBtn.setToggleGroup(unitGroup);
        fpsModeBtn.getStyleClass().add("segment-button");
        fpsModeBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(fpsModeBtn, Priority.ALWAYS);
        fpsModeBtn.setSelected(true);

        ToggleButton msModeBtn = new ToggleButton("ms 直接指定");
        msModeBtn.setToggleGroup(unitGroup);
        msModeBtn.getStyleClass().add("segment-button");
        msModeBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(msModeBtn, Priority.ALWAYS);

        unitSeg.getChildren().addAll(fpsModeBtn, msModeBtn);

        fpsCtrl = NumericSliderControl.forInt("基本速度 (FPS)", 1, 30, 8, 8, "fps", v -> {
            if (!useMsMode) {
                int fps = Math.max(1, (int) Math.round(v));
                baseDelayMs = Math.max(20, (int) Math.round(1000.0 / fps));
                msCtrl.setValue(baseDelayMs);
                refreshDelaysAndTimeline();
            }
        });

        msCtrl = NumericSliderControl.forInt("基本間隔 (ms)", 20, 2000, 125, 125, "ms", v -> {
            if (useMsMode) {
                baseDelayMs = Math.max(20, (int) Math.round(v));
                fpsCtrl.setValue(Math.max(1, Math.min(30, Math.round(1000.0 / baseDelayMs))));
                refreshDelaysAndTimeline();
            }
        });
        setVisibleManaged(msCtrl, false);

        fpsModeBtn.setOnAction(e -> {
            if (!fpsModeBtn.isSelected()) { fpsModeBtn.setSelected(true); return; }
            useMsMode = false;
            setVisibleManaged(fpsCtrl, true);
            setVisibleManaged(msCtrl, false);
            updateTimingSummary();
        });
        msModeBtn.setOnAction(e -> {
            if (!msModeBtn.isSelected()) { msModeBtn.setSelected(true); return; }
            useMsMode = true;
            setVisibleManaged(fpsCtrl, false);
            setVisibleManaged(msCtrl, true);
            updateTimingSummary();
        });

        timingSummaryLabel = new Label("基本間隔: 125 ms (約 8.0 FPS)");
        timingSummaryLabel.getStyleClass().add("hint-label");

        infiniteLoopCheck = new CheckBox("無限ループ再生");
        infiniteLoopCheck.setSelected(true);
        loopCountSpin = new Spinner<>(1, 100, 3);
        loopCountSpin.setPrefWidth(72);
        loopCountSpin.setDisable(true);
        infiniteLoopCheck.setOnAction(e -> loopCountSpin.setDisable(infiniteLoopCheck.isSelected()));

        HBox loopRow = new HBox(8, infiniteLoopCheck, new Region(), loopCountSpin, new Label("回"));
        HBox.setHgrow(loopRow.getChildren().get(1), Priority.ALWAYS);
        loopRow.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(patLbl, patternCombo, unitSeg, fpsCtrl, msCtrl, timingSummaryLabel, loopRow);
        return card;
    }

    private void updateTimingSummary() {
        double fps = 1000.0 / Math.max(20, baseDelayMs);
        timingSummaryLabel.setText(String.format("基本間隔: %d ms (約 %.1f FPS)", baseDelayMs, fps));
    }

    private VBox buildLayerRolesCard() {
        Button quickBaseBtn = new Button("最下層を背景固定");
        quickBaseBtn.getStyleClass().add("mini-link-button");
        quickBaseBtn.setTooltip(new Tooltip("一番下のレイヤーを「背景固定」、それ以外を「アニメ枠」にします"));
        quickBaseBtn.setOnAction(e -> {
            List<ImageLayer> layers = documentModel.getLayers();
            for (int i = 0; i < layers.size(); i++) {
                layers.get(i).setAnimRole(i == 0 && layers.size() > 1 ? ImageLayer.AnimRole.BASE : ImageLayer.AnimRole.FRAME);
            }
            refreshLayerRolesUI();
            rebuildFramesAsync();
        });

        VBox card = createCard("レイヤーの役割 & 個別表示時間", quickBaseBtn);
        layerRolesBox = new VBox(6);
        Label hint = new Label("※ 「アニメ枠」は基本間隔のほか ×N倍 や ms直接指定 で長く止められます");
        hint.getStyleClass().add("hint-label");
        card.getChildren().addAll(layerRolesBox, hint);
        return card;
    }

    private void refreshLayerRolesUI() {
        layerRolesBox.getChildren().clear();
        List<ImageLayer> layers = documentModel.getLayers();
        for (int i = layers.size() - 1; i >= 0; i--) {
            ImageLayer layer = layers.get(i);
            VBox itemBox = new VBox(4);
            itemBox.setPadding(new Insets(4, 6, 4, 6));
            itemBox.setStyle("-fx-background-color: -app-bg; -fx-border-color: -app-border; -fx-border-width: 1;");

            HBox topRow = new HBox(6);
            topRow.setAlignment(Pos.CENTER_LEFT);

            CheckBox vis = new CheckBox();
            vis.setSelected(layer.isVisible());
            vis.setOnAction(e -> {
                layer.setVisible(vis.isSelected());
                rebuildFramesAsync();
            });

            Label nameLbl = new Label(layer.getName());
            nameLbl.setMaxWidth(145);
            nameLbl.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
            HBox.setHgrow(nameLbl, Priority.ALWAYS);

            ComboBox<ImageLayer.AnimRole> roleCombo = new ComboBox<>();
            roleCombo.getItems().addAll(ImageLayer.AnimRole.values());
            roleCombo.setValue(layer.getAnimRole());
            roleCombo.setPrefWidth(134);
            roleCombo.setOnAction(e -> {
                layer.setAnimRole(roleCombo.getValue());
                refreshLayerRolesUI();
                rebuildFramesAsync();
            });

            topRow.getChildren().addAll(vis, nameLbl, roleCombo);
            itemBox.getChildren().add(topRow);

            // アニメ枠のときだけ個別表示時間設定行を表示
            if (layer.getAnimRole() == ImageLayer.AnimRole.FRAME) {
                HBox delayRow = new HBox(6);
                delayRow.setAlignment(Pos.CENTER_LEFT);
                delayRow.setPadding(new Insets(0, 0, 0, 22));

                Label dLbl = new Label("表示:");
                dLbl.getStyleClass().add("hint-label");

                ComboBox<ImageLayer.DelayMode> modeCombo = new ComboBox<>();
                modeCombo.getItems().addAll(ImageLayer.DelayMode.values());
                modeCombo.setValue(layer.getDelayMode());
                modeCombo.setPrefWidth(84);

                Spinner<Integer> multSpin = new Spinner<>(1, 20, layer.getDelayMultiplier(), 1);
                multSpin.setEditable(true);
                multSpin.setPrefWidth(64);
                multSpin.getStyleClass().add("numeric-spinner");
                Label multUnit = new Label("倍");
                multUnit.getStyleClass().add("unit-label");

                Spinner<Integer> msSpin = new Spinner<>(20, 10000, layer.getDelayFixedMs(), 50);
                msSpin.setEditable(true);
                msSpin.setPrefWidth(78);
                msSpin.getStyleClass().add("numeric-spinner");
                Label msUnit = new Label("ms");
                msUnit.getStyleClass().add("unit-label");

                Runnable syncDelayWidgets = () -> {
                    ImageLayer.DelayMode dm = layer.getDelayMode();
                    setVisibleManaged(multSpin, dm == ImageLayer.DelayMode.MULTIPLIER);
                    setVisibleManaged(multUnit, dm == ImageLayer.DelayMode.MULTIPLIER);
                    setVisibleManaged(msSpin, dm == ImageLayer.DelayMode.FIXED_MS);
                    setVisibleManaged(msUnit, dm == ImageLayer.DelayMode.FIXED_MS);
                };
                syncDelayWidgets.run();

                modeCombo.setOnAction(e -> {
                    layer.setDelayMode(modeCombo.getValue());
                    syncDelayWidgets.run();
                    refreshDelaysAndTimeline();
                });
                multSpin.valueProperty().addListener((o, ov, nv) -> {
                    if (nv != null) {
                        layer.setDelayMultiplier(nv);
                        refreshDelaysAndTimeline();
                    }
                });
                msSpin.valueProperty().addListener((o, ov, nv) -> {
                    if (nv != null) {
                        layer.setDelayFixedMs(nv);
                        refreshDelaysAndTimeline();
                    }
                });

                delayRow.getChildren().addAll(dLbl, modeCombo, multSpin, multUnit, msSpin, msUnit);
                itemBox.getChildren().add(delayRow);
            }

            layerRolesBox.getChildren().add(itemBox);
        }
    }

    private VBox buildOutputSettingsCard() {
        VBox card = createCard("出力・変換設定", null);

        applyPipelineCheck = new CheckBox("現在の編集 & ドット絵設定を適用");
        applyPipelineCheck.setSelected(true);
        applyPipelineCheck.setOnAction(e -> rebuildFramesAsync());

        Label scLbl = new Label("出力拡大倍率:");
        scLbl.getStyleClass().add("field-label");
        scaleCombo = new ComboBox<>();
        scaleCombo.getItems().addAll(1, 2, 4, 8);
        scaleCombo.setValue(1);
        scaleCombo.setPrefWidth(90);
        scaleCombo.setOnAction(e -> rebuildFramesAsync());

        HBox scRow = new HBox(8, scLbl, new Region(), scaleCombo);
        HBox.setHgrow(scRow.getChildren().get(1), Priority.ALWAYS);
        scRow.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(applyPipelineCheck, scRow);
        return card;
    }

    private VBox buildEffectGeneratorCard() {
        Button rndSeedBtn = new Button("ランダム配置");
        rndSeedBtn.getStyleClass().add("mini-link-button");
        rndSeedBtn.setOnAction(e -> {
            effectSeed = new Random().nextInt(99999) + 1;
            seedLabel.setText("パターン #" + effectSeed);
        });

        VBox card = createCard("簡易エフェクトレイヤー生成 (全10種)", rndSeedBtn);

        effectTypeCombo = new ComboBox<>();
        effectTypeCombo.getItems().addAll(EffectLayerGenerator.EffectType.values());
        effectTypeCombo.setValue(EffectLayerGenerator.EffectType.RAIN);
        effectTypeCombo.setMaxWidth(Double.MAX_VALUE);
        effectTypeCombo.setOnAction(e -> {
            applyDefaultPresetForEffect(effectTypeCombo.getValue());
            updateEffectControlsVisibility();
        });

        effectFramesCtrl = NumericSliderControl.forInt("生成フレーム数", 2, 12, 4, 4, "枚", null);
        effectDensityCtrl = NumericSliderControl.forInt("密度 / 量", 10, 100, 50, 50, "%", null);
        effectAngleCtrl = NumericSliderControl.forInt("向き / 角度", -60, 60, -15, -15, "°", null);

        // 水平方向切替（雲・霧・横スピード線）
        Label dirLbl = new Label("流れる向き:");
        dirLbl.getStyleClass().add("field-label");
        ToggleGroup dirGroup = new ToggleGroup();
        dirRightBtn = new ToggleButton("左 → 右");
        dirRightBtn.setToggleGroup(dirGroup);
        dirRightBtn.getStyleClass().add("chip-button");
        dirRightBtn.setSelected(true);
        dirLeftBtn = new ToggleButton("右 → 左");
        dirLeftBtn.setToggleGroup(dirGroup);
        dirLeftBtn.getStyleClass().add("chip-button");
        effectDirBox = new HBox(6, dirLbl, new Region(), dirRightBtn, dirLeftBtn);
        HBox.setHgrow(effectDirBox.getChildren().get(1), Priority.ALWAYS);
        effectDirBox.setAlignment(Pos.CENTER_LEFT);

        // スピード線モード（集中線 vs 横線）
        radialSpeedCheck = new CheckBox("中心へ向かう集中線にする (OFFで横スピード線)");
        radialSpeedCheck.setSelected(true);
        radialSpeedCheck.setOnAction(e -> updateEffectControlsVisibility());
        speedLineModeBox = new HBox(radialSpeedCheck);

        effectLengthCtrl = NumericSliderControl.forInt("線の長さ", 10, 100, 50, 50, "%", null);
        effectSizeCtrl = NumericSliderControl.forInt("太さ / サイズ", 10, 100, 50, 50, "%", null);
        effectOpacityCtrl = NumericSliderControl.forInt("不透明度", 10, 100, 80, 80, "%", null);

        Label regLbl = new Label("配置エリア:");
        regLbl.getStyleClass().add("field-label");
        effectRegionCombo = new ComboBox<>();
        effectRegionCombo.getItems().addAll(EffectLayerGenerator.Region.values());
        effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
        effectRegionCombo.setPrefWidth(190);
        effectRegionBox = new HBox(6, regLbl, new Region(), effectRegionCombo);
        HBox.setHgrow(effectRegionBox.getChildren().get(1), Priority.ALWAYS);
        effectRegionBox.setAlignment(Pos.CENTER_LEFT);

        cloudTwoToneCheck = new CheckBox("雲の下側に立体影 (2トーン) を付ける");
        cloudTwoToneCheck.setSelected(true);

        HBox colorRow = new HBox(8);
        colorRow.setAlignment(Pos.CENTER_LEFT);
        Label cLbl = new Label("エフェクト色:");
        cLbl.getStyleClass().add("field-label");
        effectColorPicker = new ColorPicker(Color.web("#E0F2FE"));
        effectColorPicker.getStyleClass().add("compact-color-picker");
        effectColorPicker.setPrefWidth(48);
        seedLabel = new Label("パターン #" + effectSeed);
        seedLabel.getStyleClass().add("hint-label");
        colorRow.getChildren().addAll(cLbl, effectColorPicker, new Region(), seedLabel);
        HBox.setHgrow(colorRow.getChildren().get(2), Priority.ALWAYS);

        Button genBtn = new Button("エフェクトレイヤーを生成して追加");
        genBtn.setGraphic(Icons.create(Icons.SPARKLES, 14));
        genBtn.getStyleClass().add("toolbar-button");
        genBtn.setMaxWidth(Double.MAX_VALUE);
        genBtn.setOnAction(e -> generateAndAppendEffectLayers());

        card.getChildren().addAll(
            effectTypeCombo,
            effectFramesCtrl, effectDensityCtrl,
            effectAngleCtrl, effectDirBox, speedLineModeBox,
            effectLengthCtrl, effectSizeCtrl, effectOpacityCtrl,
            effectRegionBox, cloudTwoToneCheck,
            colorRow, genBtn
        );
        return card;
    }

    private void applyDefaultPresetForEffect(EffectLayerGenerator.EffectType type) {
        if (type == null) return;
        switch (type) {
            case RAIN -> {
                effectColorPicker.setValue(Color.web("#E0F2FE"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(80);
            }
            case SNOW -> {
                effectColorPicker.setValue(Color.WHITE);
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(90);
            }
            case CLOUDS -> {
                effectColorPicker.setValue(Color.web("#F8FAFC"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.TOP_HALF);
                effectOpacityCtrl.setValue(90);
            }
            case MIST -> {
                effectColorPicker.setValue(Color.web("#E2E8F0"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.BOTTOM_HALF);
                effectOpacityCtrl.setValue(65);
            }
            case PETALS -> {
                effectColorPicker.setValue(Color.web("#FFB7C5"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(92);
            }
            case EMBERS -> {
                effectColorPicker.setValue(Color.web("#FF9933"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.BOTTOM_HALF);
                effectOpacityCtrl.setValue(95);
            }
            case BUBBLES -> {
                effectColorPicker.setValue(Color.web("#BAE6FD"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(85);
            }
            case SPARKLE -> {
                effectColorPicker.setValue(Color.web("#FEF08A"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(95);
            }
            case SPEED_LINES -> {
                effectColorPicker.setValue(Color.WHITE);
                effectOpacityCtrl.setValue(85);
            }
            case SCANLINE_GLITCH -> {
                effectColorPicker.setValue(Color.web("#38BDF8"));
                effectRegionCombo.setValue(EffectLayerGenerator.Region.FULL);
                effectOpacityCtrl.setValue(75);
            }
        }
    }

    private void updateEffectControlsVisibility() {
        EffectLayerGenerator.EffectType t = effectTypeCombo.getValue();
        boolean showAngle = (t == EffectLayerGenerator.EffectType.RAIN
            || t == EffectLayerGenerator.EffectType.SNOW
            || t == EffectLayerGenerator.EffectType.PETALS);
        boolean showDir = (t == EffectLayerGenerator.EffectType.CLOUDS
            || t == EffectLayerGenerator.EffectType.MIST
            || (t == EffectLayerGenerator.EffectType.SPEED_LINES && !radialSpeedCheck.isSelected()));
        boolean showLength = (t == EffectLayerGenerator.EffectType.RAIN
            || t == EffectLayerGenerator.EffectType.SPEED_LINES);
        boolean showRegion = (t != EffectLayerGenerator.EffectType.SPEED_LINES);

        setVisibleManaged(effectAngleCtrl, showAngle);
        setVisibleManaged(effectDirBox, showDir);
        setVisibleManaged(speedLineModeBox, t == EffectLayerGenerator.EffectType.SPEED_LINES);
        setVisibleManaged(effectLengthCtrl, showLength);
        setVisibleManaged(effectRegionBox, showRegion);
        setVisibleManaged(cloudTwoToneCheck, t == EffectLayerGenerator.EffectType.CLOUDS);
    }

    private void setVisibleManaged(javafx.scene.Node n, boolean v) {
        n.setVisible(v);
        n.setManaged(v);
    }

    private void generateAndAppendEffectLayers() {
        if (!documentModel.hasDocument()) return;
        EffectLayerGenerator.EffectParams params = new EffectLayerGenerator.EffectParams();
        params.type = effectTypeCombo.getValue();
        params.frameCount = (int) Math.round(effectFramesCtrl.getValue());
        params.density = (int) Math.round(effectDensityCtrl.getValue());
        params.angleDeg = (int) Math.round(effectAngleCtrl.getValue());
        params.directionRight = dirRightBtn.isSelected();
        params.radialSpeedLines = radialSpeedCheck.isSelected();
        params.lengthPct = (int) Math.round(effectLengthCtrl.getValue());
        params.sizePct = (int) Math.round(effectSizeCtrl.getValue());
        params.opacityPct = (int) Math.round(effectOpacityCtrl.getValue());
        params.region = effectRegionCombo.getValue();
        params.twoToneCloud = cloudTwoToneCheck.isSelected();
        params.seed = effectSeed;

        Color fxCol = effectColorPicker.getValue();
        params.color = new java.awt.Color((float) fxCol.getRed(), (float) fxCol.getGreen(), (float) fxCol.getBlue(), 1.0f);

        if (documentModel.getLayers().size() == 1) {
            documentModel.getLayers().get(0).setAnimRole(ImageLayer.AnimRole.BASE);
        }

        List<BufferedImage> generated = EffectLayerGenerator.generate(params, documentModel.getWidth(), documentModel.getHeight());
        for (int i = 0; i < generated.size(); i++) {
            documentModel.addGeneratedEffectLayer(generated.get(i), params.type.getDisplayName() + " #" + (i + 1));
        }
        documentModel.commitHistory("エフェクト生成: " + params.type.getDisplayName() + " (" + params.frameCount + "枚)");

        if (onDocumentModified != null) onDocumentModified.run();
        refreshLayerRolesUI();
        rebuildFramesAsync();
        statusLabel.setText(params.type.getDisplayName() + " を " + params.frameCount + " 枚追加しました");
    }

    private int[] computeCurrentFrameDelays() {
        List<ImageLayer> frameLayers = new ArrayList<>();
        for (ImageLayer l : documentModel.getLayers()) {
            if (l.isVisible() && l.getAnimRole() == ImageLayer.AnimRole.FRAME) {
                frameLayers.add(l);
            }
        }
        if (frameLayers.isEmpty()) {
            return new int[]{baseDelayMs};
        }
        PlayPattern pattern = patternCombo.getValue();
        List<Integer> seq = new ArrayList<>();
        for (int i = 0; i < frameLayers.size(); i++) seq.add(i);
        if (pattern == PlayPattern.PING_PONG && frameLayers.size() > 2) {
            for (int i = frameLayers.size() - 2; i >= 1; i--) seq.add(i);
        }
        int[] delays = new int[seq.size()];
        for (int i = 0; i < seq.size(); i++) {
            delays[i] = frameLayers.get(seq.get(i)).computeDelayMs(baseDelayMs);
        }
        return delays;
    }

    private void refreshDelaysAndTimeline() {
        updateTimingSummary();
        builtDelaysMs = computeCurrentFrameDelays();
        for (int i = 0; i < thumbLabels.size(); i++) {
            int ms = (i < builtDelaysMs.length) ? builtDelaysMs[i] : baseDelayMs;
            thumbLabels.get(i).setText("#" + (i + 1) + " (" + ms + "ms)");
        }
        updateTimelineSpeed();
        drawCurrentFrame();
    }

    private void rebuildFramesAsync() {
        if (!documentModel.hasDocument()) return;

        long gen = buildGeneration.incrementAndGet();
        statusLabel.setText("フレームを生成中...");
        exportBtn.setDisable(true);

        int docW = documentModel.getWidth();
        int docH = documentModel.getHeight();
        List<ImageLayer> baseLayers = new ArrayList<>();
        List<ImageLayer> frameLayers = new ArrayList<>();
        List<ImageLayer> overlayLayers = new ArrayList<>();

        for (ImageLayer l : documentModel.getLayers()) {
            if (!l.isVisible()) continue;
            ImageLayer copy = l.deepCopy();
            switch (l.getAnimRole()) {
                case BASE -> baseLayers.add(copy);
                case OVERLAY -> overlayLayers.add(copy);
                default -> frameLayers.add(copy);
            }
        }

        PlayPattern pattern = patternCombo.getValue();
        boolean applyPipe = applyPipelineCheck.isSelected();
        int scale = scaleCombo.getValue() != null ? scaleCombo.getValue() : 1;

        buildExecutor.submit(() -> {
            if (gen != buildGeneration.get()) return;

            List<BufferedImage> rawComposed = new ArrayList<>();
            if (frameLayers.isEmpty()) {
                List<ImageLayer> all = new ArrayList<>(baseLayers);
                all.addAll(overlayLayers);
                rawComposed.add(DocumentModel.compositeSubset(all, docW, docH));
            } else {
                List<Integer> seq = new ArrayList<>();
                for (int i = 0; i < frameLayers.size(); i++) seq.add(i);
                if (pattern == PlayPattern.PING_PONG && frameLayers.size() > 2) {
                    for (int i = frameLayers.size() - 2; i >= 1; i--) seq.add(i);
                }

                if (pattern == PlayPattern.ACCUMULATE) {
                    List<ImageLayer> accum = new ArrayList<>();
                    for (int idx : seq) {
                        accum.add(frameLayers.get(idx));
                        List<ImageLayer> stack = new ArrayList<>(baseLayers);
                        stack.addAll(accum);
                        stack.addAll(overlayLayers);
                        rawComposed.add(DocumentModel.compositeSubset(stack, docW, docH));
                    }
                } else {
                    for (int idx : seq) {
                        List<ImageLayer> stack = new ArrayList<>(baseLayers);
                        stack.add(frameLayers.get(idx));
                        stack.addAll(overlayLayers);
                        rawComposed.add(DocumentModel.compositeSubset(stack, docW, docH));
                    }
                }
            }

            List<BufferedImage> finalFrames = new ArrayList<>(rawComposed.size());
            List<Image> fxFrames = new ArrayList<>(rawComposed.size());

            for (BufferedImage raw : rawComposed) {
                if (gen != buildGeneration.get()) return;
                BufferedImage processed = raw;
                if (applyPipe) {
                    processed = ImageEditProcessor.process(processed, editConfig);
                    if (editConfig.isPixelateEnabled()) {
                        processed = PixelConverter.convert(processed, pixelConfig);
                    } else {
                        processed = ImageEditProcessor.applyBasicBCS(processed,
                            pixelConfig.getBrightness(), pixelConfig.getContrast(), pixelConfig.getSaturation());
                    }
                }
                if (scale > 1) {
                    int sw = processed.getWidth() * scale;
                    int sh = processed.getHeight() * scale;
                    BufferedImage scaled = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = scaled.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.drawImage(processed, 0, 0, sw, sh, null);
                    g.dispose();
                    processed = scaled;
                }
                finalFrames.add(processed);
                fxFrames.add(SwingFXUtils.toFXImage(processed, null));
            }

            Platform.runLater(() -> {
                if (gen != buildGeneration.get()) return;
                builtAwtFrames = finalFrames;
                builtFxFrames = fxFrames;
                builtDelaysMs = computeCurrentFrameDelays();
                currentFrameIdx = 0;
                exportBtn.setDisable(builtAwtFrames.isEmpty());

                if (!builtAwtFrames.isEmpty()) {
                    BufferedImage first = builtAwtFrames.get(0);
                    outputSizeLabel.setText(String.format("出力: %d × %d px (%dフレーム)",
                        first.getWidth(), first.getHeight(), builtAwtFrames.size()));
                }
                rebuildFrameStrip();
                drawCurrentFrame();
                updateTimelineSpeed();
                statusLabel.setText("プレビュー準備完了 (" + builtAwtFrames.size() + " フレーム)");
            });
        });
    }

    private void rebuildFrameStrip() {
        frameStripBox.getChildren().clear();
        thumbTiles.clear();
        thumbLabels.clear();

        for (int i = 0; i < builtFxFrames.size(); i++) {
            final int idx = i;
            Image fxImg = builtFxFrames.get(i);

            ImageView iv = new ImageView(fxImg);
            iv.setPreserveRatio(true);
            iv.setSmooth(!editConfig.isPixelateEnabled());
            iv.setFitWidth(74);
            iv.setFitHeight(74);

            StackPane imgBox = new StackPane(iv);
            imgBox.setPrefSize(78, 78);
            imgBox.getStyleClass().add("gif-thumb-image");

            int ms = (i < builtDelaysMs.length) ? builtDelaysMs[i] : baseDelayMs;
            Label numLbl = new Label("#" + (i + 1) + " (" + ms + "ms)");
            numLbl.getStyleClass().add("hint-label");
            thumbLabels.add(numLbl);

            VBox card = new VBox(3, imgBox, numLbl);
            card.setAlignment(Pos.CENTER);

            StackPane tile = new StackPane(card);
            tile.getStyleClass().add("gif-frame-tile");
            tile.setPadding(new Insets(5));
            tile.setOnMouseClicked(e -> {
                currentFrameIdx = idx;
                drawCurrentFrame();
                highlightCurrentThumb();
            });

            thumbTiles.add(tile);
            frameStripBox.getChildren().add(tile);
        }
        highlightCurrentThumb();
    }

    private void highlightCurrentThumb() {
        for (int i = 0; i < thumbTiles.size(); i++) {
            StackPane tile = thumbTiles.get(i);
            tile.getStyleClass().remove("gif-frame-tile-active");
            if (i == currentFrameIdx) {
                tile.getStyleClass().add("gif-frame-tile-active");
            }
        }
    }

    private void stepFrame(int delta) {
        if (builtFxFrames.isEmpty()) return;
        currentFrameIdx = (currentFrameIdx + delta + builtFxFrames.size()) % builtFxFrames.size();
        drawCurrentFrame();
        highlightCurrentThumb();
    }

    /**
     * 各フレームの個別ディレイ（builtDelaysMs）を反映した再生タイムラインを構築します。
     */
    private void updateTimelineSpeed() {
        if (playTimeline != null) {
            playTimeline.stop();
        }
        if (builtFxFrames.size() <= 1) {
            playTimeline = null;
            return;
        }

        playTimeline = new Timeline();
        double elapsed = 0;
        for (int i = 0; i < builtFxFrames.size(); i++) {
            final int frameIdx = i;
            playTimeline.getKeyFrames().add(new KeyFrame(Duration.millis(elapsed), e -> {
                currentFrameIdx = frameIdx;
                drawCurrentFrame();
                highlightCurrentThumb();
            }));
            int delay = (i < builtDelaysMs.length) ? Math.max(20, builtDelaysMs[i]) : baseDelayMs;
            elapsed += delay;
        }
        // ループ終端マーカー
        playTimeline.getKeyFrames().add(new KeyFrame(Duration.millis(elapsed)));
        playTimeline.setCycleCount(Timeline.INDEFINITE);
        updateTimelineState();
    }

    private void updateTimelineState() {
        if (playTimeline == null) return;
        if (isPlaying && builtFxFrames.size() > 1) {
            playTimeline.play();
        } else {
            playTimeline.pause();
        }
    }

    private void drawCurrentFrame() {
        double cw = previewCanvas.getWidth();
        double ch = previewCanvas.getHeight();
        GraphicsContext g = previewCanvas.getGraphicsContext2D();
        g.clearRect(0, 0, cw, ch);

        if (builtFxFrames.isEmpty() || currentFrameIdx >= builtFxFrames.size()) {
            frameInfoLabel.setText("Frame 0 / 0");
            return;
        }

        Image img = builtFxFrames.get(currentFrameIdx);
        int ms = (currentFrameIdx < builtDelaysMs.length) ? builtDelaysMs[currentFrameIdx] : baseDelayMs;
        frameInfoLabel.setText(String.format("Frame %d / %d (%dms)", currentFrameIdx + 1, builtFxFrames.size(), ms));

        double pad = 16;
        double availW = Math.max(10, cw - pad * 2);
        double availH = Math.max(10, ch - pad * 2);
        double scale = Math.min(availW / img.getWidth(), availH / img.getHeight());
        double dw = img.getWidth() * scale;
        double dh = img.getHeight() * scale;
        double dx = (cw - dw) / 2.0;
        double dy = (ch - dh) / 2.0;

        // 透過確認チェッカーボード（Pixel化ON時はピクセル境界に整列）
        double tile;
        if (editConfig.isPixelateEnabled() && scale > 0.05) {
            int step = (scale >= 8.0) ? 1 : Math.max(1, (int) Math.ceil(8.0 / scale));
            tile = scale * step;
        } else {
            tile = 10.0;
        }

        g.save();
        g.beginPath();
        g.rect(dx, dy, dw, dh);
        g.clip();
        g.setFill(Color.rgb(200, 204, 212));
        g.fillRect(dx, dy, dw, dh);
        g.setFill(Color.rgb(162, 168, 178));
        for (int r = 0; r * tile < dh; r++) {
            for (int c = 0; c * tile < dw; c++) {
                if (((r + c) & 1) == 1) {
                    g.fillRect(dx + c * tile, dy + r * tile, tile, tile);
                }
            }
        }
        g.setImageSmoothing(!editConfig.isPixelateEnabled());
        g.drawImage(img, dx, dy, dw, dh);
        g.restore();

        g.setStroke(Color.rgb(255, 255, 255, 0.25));
        g.strokeRect(dx - 0.5, dy - 0.5, dw + 1, dh + 1);
    }

    private void exportGifFile() {
        if (builtAwtFrames.isEmpty()) return;

        FileChooser fc = new FileChooser();
        fc.setTitle("アニメーションGIFを保存");
        if (lastDirectory != null && lastDirectory.exists()) fc.setInitialDirectory(lastDirectory);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("GIF アニメーション (*.gif)", "*.gif"));
        fc.setInitialFileName("animation.gif");

        File saveFile = fc.showSaveDialog(this);
        if (saveFile == null) return;

        this.lastDirectory = saveFile.getParentFile();
        int[] delaysSnapshot = builtDelaysMs.clone();
        int loopCount = infiniteLoopCheck.isSelected() ? 0 : loopCountSpin.getValue();

        exportBtn.setDisable(true);
        statusLabel.setText("GIFファイルを書き出し中...");

        List<BufferedImage> framesToWrite = builtAwtFrames;
        buildExecutor.submit(() -> {
            try {
                AnimatedGifWriter.writeGif(saveFile, framesToWrite, delaysSnapshot, loopCount);
                Platform.runLater(() -> {
                    exportBtn.setDisable(false);
                    statusLabel.setText("保存しました: " + saveFile.getName());
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    exportBtn.setDisable(false);
                    statusLabel.setText("GIF保存エラー: " + ex.getMessage());
                });
            }
        });
    }

    private void cleanup() {
        if (playTimeline != null) playTimeline.stop();
        buildExecutor.shutdownNow();
    }
}
