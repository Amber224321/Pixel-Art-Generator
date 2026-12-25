package com.pixelart.ui;

import com.pixelart.model.ColorPalette;
import com.pixelart.model.ImageLayer;
import com.pixelart.model.PaletteParser;
import com.pixelart.model.PixelConfig;
import com.pixelart.model.PresetStore;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

public class ControlPanelView extends BorderPane {

    private final PixelConfig config;
    private final PresetStore presetStore;
    private ImageLayer targetLayer;
    private Runnable onConfigChangedListener;
    private Consumer<Boolean> onLayerPixelateToggled;
    private Runnable onApplyToAllLayers;
    private Consumer<EffectRequest> onApplyDetailedEffect;
    private Consumer<Color> onSwatchPickColor;
    private Consumer<String> onStatusMessage;
    private boolean isUpdating = false;

    public static final class EffectRequest {
        public final String code;
        public final double intensity;   // 0.05..2.0
        public final int param1;         // CRT:間隔 / Bloom:しきい値 / Grain:シード / Chroma:ズレ幅 / Glow:半径 / Shadow:X
        public final int param2;         // Bloom:半径 / Shadow:Y
        public final int param3;         // Shadow:ぼかし半径
        public final Color color;

        public EffectRequest(String code, double intensity, int param1, int param2, int param3, Color color) {
            this.code = code;
            this.intensity = intensity;
            this.param1 = param1;
            this.param2 = param2;
            this.param3 = param3;
            this.color = color;
        }
    }

    // 対象レイヤー表示バー
    private Label targetLayerLabel;
    private ToggleButton layerPixelToggle;
    private VBox cardsContainer;

    // マイプリセット
    private ComboBox<String> userPresetCombo;

    // 1. 解像度
    private final Map<PixelConfig.ResolutionMode, ToggleButton> resModeButtons = new EnumMap<>(PixelConfig.ResolutionMode.class);
    private NumericSliderControl resSliderCtrl;
    private HBox resChipRow;
    private ComboBox<PixelConfig.SamplingMode> samplingCombo;

    // 2. パレット
    private final Map<PixelConfig.PaletteType, ToggleButton> paletteTypeButtons = new EnumMap<>(PixelConfig.PaletteType.class);
    private final Map<ColorPalette.Category, ToggleButton> presetCategoryButtons = new EnumMap<>(ColorPalette.Category.class);
    private ColorPalette.Category activePresetCategory = ColorPalette.Category.ALL;
    private VBox presetBox;
    private ComboBox<ColorPalette.Preset> presetCombo;
    private VBox customPaletteBox;
    private VBox swatchSection;
    private FlowPane swatchPane;
    private VBox kMeansBox;
    private NumericSliderControl kMeansCtrl;

    // 3. ディザリング & 仕上げ
    private ComboBox<PixelConfig.DitherType> ditherCombo;
    private VBox ditherStrengthBox;
    private NumericSliderControl ditherStrengthCtrl;
    private NumericSliderControl edgeCtrl;
    private CheckBox outlineCheck;
    private HBox outlineOptionsBox;
    private ColorPicker outlineColorPicker;
    private CheckBox outlineDiagCheck;

    // 4. 背景透過 & トリミング
    private CheckBox bgRemoveCheck;
    private VBox bgRemoveOptionsBox;
    private CheckBox bgAutoCornerCheck;
    private HBox bgColorRow;
    private ColorPicker bgColorPicker;
    private NumericSliderControl bgToleranceCtrl;
    private CheckBox autoTrimCheck;

    // 5. 画質調整
    private NumericSliderControl brightnessCtrl;
    private NumericSliderControl contrastCtrl;
    private NumericSliderControl saturationCtrl;

    // フッター
    private CheckBox autoApplyCheck;
    private Button applyBtn;

    public ControlPanelView(PixelConfig config) {
        this.config = config;
        this.presetStore = new PresetStore();

        getStyleClass().add("inspector-panel");
        setPrefWidth(344);
        setMinWidth(300);
        setMaxWidth(400);

        // ヘッダー
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(10, 14, 9, 14));
        header.getStyleClass().add("inspector-header");

        Label titleLabel = new Label("変換設定");
        titleLabel.getStyleClass().add("panel-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button resetAllBtn = new Button("初期化");
        resetAllBtn.setGraphic(Icons.create(Icons.RESET, 13));
        resetAllBtn.getStyleClass().add("ghost-button");
        resetAllBtn.setTooltip(new Tooltip("すべての変換設定を初期値に戻します"));
        resetAllBtn.setOnAction(e -> resetAllSettings());

        header.getChildren().addAll(Icons.create(Icons.SPARKLES, 15), titleLabel, spacer, resetAllBtn);

        // 対象レイヤー個別設定バー
        targetLayerLabel = new Label("対象: レイヤーなし");
        targetLayerLabel.getStyleClass().add("field-label");
        targetLayerLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(targetLayerLabel, Priority.ALWAYS);

        layerPixelToggle = new ToggleButton("Pixel化: ON");
        layerPixelToggle.setGraphic(Icons.create(Icons.SPARKLES, 12));
        layerPixelToggle.setSelected(true);
        layerPixelToggle.getStyleClass().add("toolbar-toggle");
        layerPixelToggle.setMinWidth(Region.USE_PREF_SIZE);
        layerPixelToggle.setStyle("-fx-padding: 3 8; -fx-font-size: 11.5px;");
        layerPixelToggle.setOnAction(e -> {
            if (isUpdating) return;
            boolean on = layerPixelToggle.isSelected();
            layerPixelToggle.setText(on ? "Pixel化: ON" : "Pixel化: OFF");
            if (targetLayer != null) {
                targetLayer.setPixelateEnabled(on);
                updateCardsEnabledState();
            }
            if (onLayerPixelateToggled != null) onLayerPixelateToggled.accept(on);
        });

        Button copyAllBtn = new Button("全レイヤーへ適用");
        copyAllBtn.setGraphic(Icons.create(Icons.LAYERS, 12));
        copyAllBtn.getStyleClass().add("ghost-button");
        copyAllBtn.setMinWidth(Region.USE_PREF_SIZE);
        copyAllBtn.setTooltip(new Tooltip("このレイヤーのピクセル化設定を全レイヤーにコピーします"));
        copyAllBtn.setOnAction(e -> {
            if (onApplyToAllLayers != null) onApplyToAllLayers.run();
        });

        HBox layerBar = new HBox(6, targetLayerLabel, layerPixelToggle);
        layerBar.setAlignment(Pos.CENTER_LEFT);
        layerBar.setPadding(new Insets(6, 12, 4, 12));
        HBox layerBarSub = new HBox(6, copyAllBtn);
        layerBarSub.setAlignment(Pos.CENTER_RIGHT);
        layerBarSub.setPadding(new Insets(0, 12, 6, 12));
        VBox topBox = new VBox(0, header, layerBar, layerBarSub);
        topBox.getStyleClass().add("inspector-header");
        setTop(topBox);

        // スクロール可能なカードコンテナ
        cardsContainer = new VBox(11);
        cardsContainer.getStyleClass().add("inspector-content");

        cardsContainer.getChildren().addAll(
            buildUserPresetCard(),
            buildResolutionCard(),
            buildPaletteCard(),
            buildDitherFinishCard(),
            buildBgTrimCard(),
            buildImageAdjustCard()
        );

        VBox scrollRoot = new VBox(11, cardsContainer, buildDetailedEffectCard());
        scrollRoot.setPadding(new Insets(11, 13, 16, 13));
        scrollRoot.getStyleClass().add("inspector-content");

        ScrollPane scrollPane = new ScrollPane(scrollRoot);
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.getStyleClass().add("inspector-scroll");
        setCenter(scrollPane);

        setBottom(buildFooter());

        syncUIFromConfig();
    }

    private VBox createCard(String title, javafx.scene.Node headerAction) {
        VBox card = new VBox(9);
        card.getStyleClass().add("control-card");

        HBox titleRow = new HBox(6);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        Label titleLbl = new Label(title);
        titleLbl.getStyleClass().add("section-header");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        titleRow.getChildren().addAll(titleLbl, spacer);
        if (headerAction != null) {
            titleRow.getChildren().add(headerAction);
        }

        card.getChildren().add(titleRow);
        return card;
    }

    // --- 0. マイプリセット ---
    private VBox buildUserPresetCard() {
        VBox card = createCard("マイプリセット", null);

        userPresetCombo = new ComboBox<>();
        userPresetCombo.setPromptText("保存済みプリセットを選択...");
        userPresetCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(userPresetCombo, Priority.ALWAYS);
        refreshUserPresetList();
        userPresetCombo.setOnAction(e -> {
            if (isUpdating) return;
            String selected = userPresetCombo.getValue();
            if (selected != null && !selected.isBlank()) {
                PixelConfig loaded = presetStore.loadPreset(selected);
                if (loaded != null) {
                    config.copyFrom(loaded);
                    syncUIFromConfig();
                    triggerUpdate();
                    notifyStatus("プリセットを読み込みました: " + selected);
                }
            }
        });

        Button saveBtn = new Button();
        saveBtn.setGraphic(Icons.create(Icons.SAVE, 14));
        saveBtn.getStyleClass().add("icon-button");
        saveBtn.setTooltip(new Tooltip("現在の設定をマイプリセットとして保存"));
        saveBtn.setOnAction(e -> promptSaveUserPreset());

        Button delBtn = new Button();
        delBtn.setGraphic(Icons.create(Icons.TRASH, 14));
        delBtn.getStyleClass().add("icon-button");
        delBtn.setTooltip(new Tooltip("選択中のマイプリセットを削除"));
        delBtn.setOnAction(e -> {
            String selected = userPresetCombo.getValue();
            if (selected == null || selected.isBlank()) return;
            presetStore.deletePreset(selected);
            refreshUserPresetList();
            notifyStatus("プリセットを削除しました: " + selected);
        });

        HBox row = new HBox(6, userPresetCombo, saveBtn, delBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        card.getChildren().add(row);
        return card;
    }

    private void refreshUserPresetList() {
        boolean prev = isUpdating;
        isUpdating = true;
        String current = userPresetCombo.getValue();
        userPresetCombo.getItems().setAll(presetStore.listPresetNames());
        if (current != null && userPresetCombo.getItems().contains(current)) {
            userPresetCombo.setValue(current);
        } else {
            userPresetCombo.setValue(null);
        }
        isUpdating = prev;
    }

    private void promptSaveUserPreset() {
        TextInputDialog dialog = new TextInputDialog(userPresetCombo.getValue() != null ? userPresetCombo.getValue() : "マイ設定 1");
        dialog.setTitle("プリセット保存");
        dialog.setHeaderText("現在の変換設定に名前を付けて保存します");
        dialog.setContentText("プリセット名:");
        dialog.showAndWait().ifPresent(name -> {
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) {
                presetStore.savePreset(trimmed, config);
                refreshUserPresetList();
                isUpdating = true;
                userPresetCombo.setValue(trimmed);
                isUpdating = false;
                notifyStatus("プリセットを保存しました: " + trimmed);
            }
        });
    }

    // --- 1. 解像度 & サンプリング ---
    private VBox buildResolutionCard() {
        VBox card = createCard("解像度 & サンプリング", null);

        HBox modeSeg = new HBox(3);
        modeSeg.getStyleClass().add("segmented-control");
        ToggleGroup resGroup = new ToggleGroup();
        addResModeButton(modeSeg, resGroup, PixelConfig.ResolutionMode.BLOCK_SIZE, "ブロック");
        addResModeButton(modeSeg, resGroup, PixelConfig.ResolutionMode.FIXED_WIDTH, "幅指定");
        addResModeButton(modeSeg, resGroup, PixelConfig.ResolutionMode.FIXED_HEIGHT, "高さ指定");

        resSliderCtrl = NumericSliderControl.forInt("ブロックサイズ", 1, 64, config.getBlockSize(), 16, "px", v -> {
            if (isUpdating) return;
            int val = (int) Math.round(v);
            switch (config.getResolutionMode()) {
                case FIXED_WIDTH -> config.setTargetWidth(val);
                case FIXED_HEIGHT -> config.setTargetHeight(val);
                default -> config.setBlockSize(val);
            }
            updateResChipSelection(val);
            triggerUpdate();
        });

        resChipRow = new HBox(5);
        resChipRow.setAlignment(Pos.CENTER_LEFT);

        Label samplingLbl = new Label("サンプリング方式");
        samplingLbl.getStyleClass().add("field-label");

        samplingCombo = new ComboBox<>();
        samplingCombo.getItems().addAll(PixelConfig.SamplingMode.values());
        samplingCombo.setMaxWidth(Double.MAX_VALUE);
        samplingCombo.setOnAction(e -> {
            if (isUpdating) return;
            config.setSamplingMode(samplingCombo.getValue());
            triggerUpdate();
        });

        card.getChildren().addAll(modeSeg, resSliderCtrl, resChipRow, samplingLbl, samplingCombo);
        return card;
    }

    private void addResModeButton(HBox container, ToggleGroup group, PixelConfig.ResolutionMode mode, String label) {
        ToggleButton btn = new ToggleButton(label);
        btn.setToggleGroup(group);
        btn.getStyleClass().add("segment-button");
        btn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(btn, Priority.ALWAYS);
        btn.setOnAction(e -> {
            if (!btn.isSelected()) { btn.setSelected(true); return; }
            if (isUpdating) return;
            config.setResolutionMode(mode);
            rebuildResolutionControls();
            triggerUpdate();
        });
        resModeButtons.put(mode, btn);
        container.getChildren().add(btn);
    }

    private void rebuildResolutionControls() {
        boolean prev = isUpdating;
        isUpdating = true;

        PixelConfig.ResolutionMode mode = config.getResolutionMode();
        int[] chips;
        int currentVal;
        if (mode == PixelConfig.ResolutionMode.BLOCK_SIZE) {
            currentVal = config.getBlockSize();
            resSliderCtrl.setRangeAndValue("ブロックサイズ", 1, 64, currentVal);
            chips = new int[]{4, 8, 12, 16, 24, 32};
        } else if (mode == PixelConfig.ResolutionMode.FIXED_WIDTH) {
            currentVal = config.getTargetWidth();
            resSliderCtrl.setRangeAndValue("出力幅 (アスペクト比維持)", 8, 256, currentVal);
            chips = new int[]{16, 32, 48, 64, 96, 128};
        } else {
            currentVal = config.getTargetHeight();
            resSliderCtrl.setRangeAndValue("出力高さ (アスペクト比維持)", 8, 256, currentVal);
            chips = new int[]{16, 32, 48, 64, 96, 128};
        }

        resChipRow.getChildren().clear();
        for (int p : chips) {
            ToggleButton chip = new ToggleButton(String.valueOf(p));
            chip.getStyleClass().add("chip-button");
            chip.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(chip, Priority.ALWAYS);
            chip.setUserData(p);
            chip.setSelected(p == currentVal);
            chip.setOnAction(e -> {
                isUpdating = true;
                switch (config.getResolutionMode()) {
                    case FIXED_WIDTH -> config.setTargetWidth(p);
                    case FIXED_HEIGHT -> config.setTargetHeight(p);
                    default -> config.setBlockSize(p);
                }
                resSliderCtrl.setValue(p);
                updateResChipSelection(p);
                isUpdating = false;
                triggerUpdate();
            });
            resChipRow.getChildren().add(chip);
        }

        isUpdating = prev;
    }

    private void updateResChipSelection(int val) {
        for (javafx.scene.Node n : resChipRow.getChildren()) {
            if (n instanceof ToggleButton tb && tb.getUserData() instanceof Integer v) {
                tb.setSelected(v == val);
            }
        }
    }

    // --- 2. カラーパレット & 減色 ---
    private VBox buildPaletteCard() {
        VBox card = createCard("カラーパレット & 減色", null);

        HBox segBox = new HBox(3);
        segBox.getStyleClass().add("segmented-control");
        ToggleGroup modeGroup = new ToggleGroup();

        addPaletteModeButton(segBox, modeGroup, PixelConfig.PaletteType.ORIGINAL, "原色");
        addPaletteModeButton(segBox, modeGroup, PixelConfig.PaletteType.PRESET, "プリセット");
        addPaletteModeButton(segBox, modeGroup, PixelConfig.PaletteType.K_MEANS, "自動");
        addPaletteModeButton(segBox, modeGroup, PixelConfig.PaletteType.CUSTOM, "カスタム");

        // プリセット選択（カテゴリ絞り込み + 色帯プレビュー付きComboBox + 前後切替）
        presetBox = new VBox(6);

        HBox catRow = new HBox(4);
        catRow.setAlignment(Pos.CENTER_LEFT);
        ToggleGroup catGroup = new ToggleGroup();
        addPresetCategoryChip(catRow, catGroup, ColorPalette.Category.ALL, "すべて");
        addPresetCategoryChip(catRow, catGroup, ColorPalette.Category.RETRO_HARDWARE, "レトロ");
        addPresetCategoryChip(catRow, catGroup, ColorPalette.Category.UNIVERSAL, "定番");
        addPresetCategoryChip(catRow, catGroup, ColorPalette.Category.THEME_MOOD, "雰囲気");

        presetCombo = new ComboBox<>();
        presetCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(presetCombo, Priority.ALWAYS);
        presetCombo.setVisibleRowCount(8);
        presetCombo.setCellFactory(lv -> createPresetListCell());
        presetCombo.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(ColorPalette.Preset item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getDisplayName());
            }
        });
        presetCombo.setOnAction(e -> {
            if (isUpdating || presetCombo.getValue() == null) return;
            config.setPresetPalette(presetCombo.getValue());
            config.getDisabledPaletteIndices().clear();
            updateSwatchPreview();
            triggerUpdate();
        });

        Button prevPresetBtn = new Button("◀");
        prevPresetBtn.getStyleClass().add("icon-button");
        prevPresetBtn.setTooltip(new Tooltip("前のパレットに切替"));
        prevPresetBtn.setOnAction(e -> cyclePreset(-1));

        Button nextPresetBtn = new Button("▶");
        nextPresetBtn.getStyleClass().add("icon-button");
        nextPresetBtn.setTooltip(new Tooltip("次のパレットに切替"));
        nextPresetBtn.setOnAction(e -> cyclePreset(1));

        HBox presetSelectRow = new HBox(4, prevPresetBtn, presetCombo, nextPresetBtn);
        presetSelectRow.setAlignment(Pos.CENTER_LEFT);

        presetBox.getChildren().addAll(catRow, presetSelectRow);
        refreshPresetComboItems();

        // カスタムパレット操作
        customPaletteBox = new VBox(6);
        HBox customBtns = new HBox(6);
        Button importFileBtn = new Button(".hex/.pal 読込");
        importFileBtn.getStyleClass().add("toolbar-button");
        importFileBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(importFileBtn, Priority.ALWAYS);
        importFileBtn.setOnAction(e -> importPaletteFile());

        Button editHexBtn = new Button("HEX編集");
        editHexBtn.getStyleClass().add("toolbar-button");
        editHexBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(editHexBtn, Priority.ALWAYS);
        editHexBtn.setOnAction(e -> openHexEditorDialog());

        ColorPicker addColorPicker = new ColorPicker(Color.web("#FF5588"));
        addColorPicker.getStyleClass().add("compact-color-picker");
        addColorPicker.setPrefSize(34, 30);
        addColorPicker.setTooltip(new Tooltip("新しい色をカスタムパレットに追加"));
        addColorPicker.setOnAction(e -> {
            int rgb = fxColorToRgb(addColorPicker.getValue());
            if (!config.getCustomPaletteColors().contains(rgb)) {
                config.getCustomPaletteColors().add(rgb);
                updateSwatchPreview();
                triggerUpdate();
            }
        });

        customBtns.getChildren().addAll(importFileBtn, editHexBtn, addColorPicker);
        customPaletteBox.getChildren().add(customBtns);

        // 共通スウォッチ表示（プリセット/カスタム時）
        swatchSection = new VBox(5);
        swatchPane = new FlowPane(4, 4);
        swatchPane.getStyleClass().add("swatch-container");
        Label swatchHint = new Label("左クリック: 色ON/OFF  ・  右クリック: ペン色に設定");
        swatchHint.getStyleClass().add("hint-label");
        swatchSection.getChildren().addAll(swatchPane, swatchHint);

        // K-Means
        kMeansBox = new VBox(6);
        kMeansCtrl = NumericSliderControl.forInt("抽出する色数 (K-Means)", 2, 64, config.getKMeansColors(), 16, "色", v -> {
            if (isUpdating) return;
            config.setKMeansColors((int) Math.round(v));
            triggerUpdate();
        });
        kMeansBox.getChildren().add(kMeansCtrl);

        card.getChildren().addAll(segBox, presetBox, customPaletteBox, swatchSection, kMeansBox);
        return card;
    }

    private void addPresetCategoryChip(HBox container, ToggleGroup group, ColorPalette.Category category, String shortLabel) {
        ToggleButton chip = new ToggleButton(shortLabel);
        chip.setToggleGroup(group);
        chip.getStyleClass().add("chip-button");
        chip.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(chip, Priority.ALWAYS);
        chip.setSelected(category == activePresetCategory);
        chip.setOnAction(e -> {
            if (!chip.isSelected()) { chip.setSelected(true); return; }
            activePresetCategory = category;
            refreshPresetComboItems();
        });
        presetCategoryButtons.put(category, chip);
        container.getChildren().add(chip);
    }

    private void refreshPresetComboItems() {
        boolean prev = isUpdating;
        isUpdating = true;

        List<ColorPalette.Preset> filtered = new ArrayList<>();
        for (ColorPalette.Preset p : ColorPalette.Preset.values()) {
            if (activePresetCategory == ColorPalette.Category.ALL || p.getCategory() == activePresetCategory) {
                filtered.add(p);
            }
        }
        presetCombo.getItems().setAll(filtered);

        ColorPalette.Preset current = config.getPresetPalette();
        if (current != null && filtered.contains(current)) {
            presetCombo.setValue(current);
        } else if (!filtered.isEmpty()) {
            presetCombo.setValue(filtered.get(0));
            config.setPresetPalette(filtered.get(0));
            config.getDisabledPaletteIndices().clear();
            updateSwatchPreview();
            isUpdating = prev;
            if (!prev) triggerUpdate();
            return;
        }
        isUpdating = prev;
    }

    private void cyclePreset(int delta) {
        List<ColorPalette.Preset> items = presetCombo.getItems();
        if (items == null || items.isEmpty()) return;
        int idx = items.indexOf(presetCombo.getValue());
        if (idx < 0) idx = 0;
        int nextIdx = (idx + delta + items.size()) % items.size();
        ColorPalette.Preset next = items.get(nextIdx);
        isUpdating = true;
        presetCombo.setValue(next);
        config.setPresetPalette(next);
        config.getDisabledPaletteIndices().clear();
        isUpdating = false;
        updateSwatchPreview();
        triggerUpdate();
    }

    private ListCell<ColorPalette.Preset> createPresetListCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(ColorPalette.Preset item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                VBox box = new VBox(3);
                Label nameLbl = new Label(item.getDisplayName());
                nameLbl.setStyle("-fx-font-size: 12px;");

                // ミニカラーバー（最大16色を等間隔サンプリングして帯表示）
                HBox bar = new HBox(1);
                int[] cols = item.getColors();
                int showCount = Math.min(16, cols.length);
                double segW = Math.max(8.0, 192.0 / showCount);
                for (int i = 0; i < showCount; i++) {
                    int cIdx = (showCount == cols.length) ? i : (int) Math.round(i * (cols.length - 1.0) / (showCount - 1.0));
                    int rgb = cols[cIdx];
                    Rectangle r = new Rectangle(segW, 6);
                    r.setFill(Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
                    bar.getChildren().add(r);
                }

                box.getChildren().addAll(nameLbl, bar);
                setGraphic(box);
                setText(null);
            }
        };
    }

    private void addPaletteModeButton(HBox container, ToggleGroup group, PixelConfig.PaletteType type, String shortLabel) {
        ToggleButton btn = new ToggleButton(shortLabel);
        btn.setToggleGroup(group);
        btn.getStyleClass().add("segment-button");
        btn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(btn, Priority.ALWAYS);
        btn.setOnAction(e -> {
            if (!btn.isSelected()) { btn.setSelected(true); return; }
            if (isUpdating) return;
            config.setPaletteType(type);
            config.getDisabledPaletteIndices().clear();
            updatePaletteVisibility();
            updateSwatchPreview();
            triggerUpdate();
        });
        paletteTypeButtons.put(type, btn);
        container.getChildren().add(btn);
    }

    private void importPaletteFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("パレットファイルを選択 (Lospec .hex / .pal / .gpl)");
        chooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("パレットファイル", "*.hex", "*.pal", "*.gpl", "*.txt"),
            new FileChooser.ExtensionFilter("すべてのファイル", "*.*")
        );
        File file = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        if (file != null) {
            try {
                List<Integer> colors = PaletteParser.parseFile(file);
                if (colors.isEmpty()) {
                    notifyStatus("有効なカラーコードが見つかりませんでした");
                    return;
                }
                config.setCustomPaletteColors(colors);
                config.getDisabledPaletteIndices().clear();
                updateSwatchPreview();
                triggerUpdate();
                notifyStatus("パレットを読み込みました: " + file.getName() + " (" + colors.size() + "色)");
            } catch (IOException ex) {
                notifyStatus("パレット読込エラー: " + ex.getMessage());
            }
        }
    }

    private void openHexEditorDialog() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("カスタムパレット HEX 編集");
        dialog.setHeaderText("HEXカラーコードを1行1色（またはカンマ/空白区切り）で入力してください");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextArea area = new TextArea(PaletteParser.formatAsHexText(config.getCustomPaletteColors()));
        area.setPrefRowCount(10);
        area.setPrefColumnCount(26);
        dialog.getDialogPane().setContent(area);

        dialog.showAndWait().ifPresent(result -> {
            if (result == ButtonType.OK) {
                List<Integer> parsed = PaletteParser.parseText(area.getText());
                if (!parsed.isEmpty()) {
                    config.setCustomPaletteColors(parsed);
                    config.getDisabledPaletteIndices().clear();
                    updateSwatchPreview();
                    triggerUpdate();
                    notifyStatus("カスタムパレットを更新しました (" + parsed.size() + "色)");
                }
            }
        });
    }

    private void updateSwatchPreview() {
        swatchPane.getChildren().clear();
        List<Integer> colors = new ArrayList<>();
        if (config.getPaletteType() == PixelConfig.PaletteType.PRESET && config.getPresetPalette() != null) {
            for (int c : config.getPresetPalette().getColors()) colors.add(c);
        } else if (config.getPaletteType() == PixelConfig.PaletteType.CUSTOM) {
            colors.addAll(config.getCustomPaletteColors());
        } else {
            return;
        }

        Set<Integer> disabled = config.getDisabledPaletteIndices();
        int tileSize = colors.size() > 32 ? 15 : 20;
        int rectSize = colors.size() > 32 ? 13 : 18;
        for (int i = 0; i < colors.size(); i++) {
            final int idx = i;
            int rgb = colors.get(i);
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            boolean isOff = disabled.contains(idx);

            StackPane tile = new StackPane();
            tile.setPrefSize(tileSize, tileSize);
            tile.setMaxSize(tileSize, tileSize);
            tile.setStyle("-fx-cursor: hand;");

            Rectangle rect = new Rectangle(rectSize, rectSize);
            rect.setArcWidth(4);
            rect.setArcHeight(4);
            Color fxColor = Color.rgb(r, g, b);
            rect.setFill(fxColor);
            rect.getStyleClass().add("color-swatch");
            rect.setOpacity(isOff ? 0.25 : 1.0);
            tile.getChildren().add(rect);

            if (isOff) {
                Line slash = new Line(2, rectSize - 2, rectSize - 2, 2);
                slash.setStroke(Color.web("#ef4444"));
                slash.setStrokeWidth(2.0);
                tile.getChildren().add(slash);
            }

            String hex = String.format("#%02X%02X%02X", r, g, b);
            Tooltip.install(tile, new Tooltip(hex + (isOff ? " (無効中)" : "") + "\n左クリック: 有効/無効  /  右クリック: ペン色に設定"));

            tile.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.SECONDARY) {
                    if (onSwatchPickColor != null) {
                        onSwatchPickColor.accept(fxColor);
                    }
                    notifyStatus("描画色に設定しました: " + hex);
                } else if (e.getButton() == MouseButton.PRIMARY) {
                    if (disabled.contains(idx)) {
                        disabled.remove(idx);
                    } else if (colors.size() - disabled.size() > 1) {
                        disabled.add(idx);
                    }
                    updateSwatchPreview();
                    triggerUpdate();
                }
            });

            swatchPane.getChildren().add(tile);
        }
    }

    // --- 3. ディザリング & 仕上げ ---
    private VBox buildDitherFinishCard() {
        VBox card = createCard("ディザリング & 仕上げ", null);

        Label ditherLbl = new Label("ディザリング方式");
        ditherLbl.getStyleClass().add("field-label");

        ditherCombo = new ComboBox<>();
        ditherCombo.getItems().addAll(PixelConfig.DitherType.values());
        ditherCombo.setMaxWidth(Double.MAX_VALUE);
        ditherCombo.setOnAction(e -> {
            if (isUpdating) return;
            config.setDitherType(ditherCombo.getValue());
            updateDitherStrengthVisibility();
            triggerUpdate();
        });

        ditherStrengthBox = new VBox(4);
        ditherStrengthCtrl = NumericSliderControl.forInt("ディザ強度", 0, 100, (int) Math.round(config.getDitherStrength() * 100), 100, "%", v -> {
            if (isUpdating) return;
            config.setDitherStrength(v / 100.0);
            triggerUpdate();
        });
        ditherStrengthBox.getChildren().add(ditherStrengthCtrl);

        edgeCtrl = NumericSliderControl.forDouble("輪郭強調 (Sobel)", 0.0, 2.0, 0.1, config.getEdgeEnhance(), 0.0, "", v -> {
            if (isUpdating) return;
            config.setEdgeEnhance(Math.round(v * 10.0) / 10.0);
            triggerUpdate();
        });

        // 1px アウトライン生成
        outlineCheck = new CheckBox("1px アウトラインを自動生成");
        outlineCheck.setOnAction(e -> {
            if (isUpdating) return;
            config.setOutlineEnabled(outlineCheck.isSelected());
            updateOutlineVisibility();
            triggerUpdate();
        });

        outlineOptionsBox = new HBox(8);
        outlineOptionsBox.setAlignment(Pos.CENTER_LEFT);
        Label outColorLbl = new Label("フチ色:");
        outColorLbl.getStyleClass().add("field-label");
        outlineColorPicker = new ColorPicker(rgbToFxColor(config.getOutlineColor()));
        outlineColorPicker.getStyleClass().add("compact-color-picker");
        outlineColorPicker.setPrefWidth(48);
        outlineColorPicker.setOnAction(e -> {
            if (isUpdating) return;
            config.setOutlineColor(fxColorToRgb(outlineColorPicker.getValue()));
            triggerUpdate();
        });
        outlineDiagCheck = new CheckBox("斜めも囲む (8近傍)");
        outlineDiagCheck.setOnAction(e -> {
            if (isUpdating) return;
            config.setOutlineDiagonal(outlineDiagCheck.isSelected());
            triggerUpdate();
        });
        outlineOptionsBox.getChildren().addAll(outColorLbl, outlineColorPicker, outlineDiagCheck);

        card.getChildren().addAll(ditherLbl, ditherCombo, ditherStrengthBox, edgeCtrl, outlineCheck, outlineOptionsBox);
        return card;
    }

    // --- 4. 背景透過 & トリミング ---
    private VBox buildBgTrimCard() {
        VBox card = createCard("背景透過 & トリミング", null);

        bgRemoveCheck = new CheckBox("背景色を自動で透過する");
        bgRemoveCheck.setOnAction(e -> {
            if (isUpdating) return;
            config.setBgRemovalEnabled(bgRemoveCheck.isSelected());
            updateBgRemoveVisibility();
            triggerUpdate();
        });

        bgRemoveOptionsBox = new VBox(7);
        bgAutoCornerCheck = new CheckBox("四隅の色から背景を自動判定");
        bgAutoCornerCheck.setOnAction(e -> {
            if (isUpdating) return;
            config.setBgRemovalAutoCorner(bgAutoCornerCheck.isSelected());
            updateBgColorRowVisibility();
            triggerUpdate();
        });

        bgColorRow = new HBox(8);
        bgColorRow.setAlignment(Pos.CENTER_LEFT);
        Label bgColorLbl = new Label("透過する指定色:");
        bgColorLbl.getStyleClass().add("field-label");
        bgColorPicker = new ColorPicker(rgbToFxColor(config.getBgRemovalColor()));
        bgColorPicker.getStyleClass().add("compact-color-picker");
        bgColorPicker.setPrefWidth(54);
        bgColorPicker.setOnAction(e -> {
            if (isUpdating) return;
            config.setBgRemovalColor(fxColorToRgb(bgColorPicker.getValue()));
            triggerUpdate();
        });
        bgColorRow.getChildren().addAll(bgColorLbl, bgColorPicker);

        bgToleranceCtrl = NumericSliderControl.forInt("透過の許容度", 0, 100, config.getBgRemovalTolerance(), 24, "%", v -> {
            if (isUpdating) return;
            config.setBgRemovalTolerance((int) Math.round(v));
            triggerUpdate();
        });

        bgRemoveOptionsBox.getChildren().addAll(bgAutoCornerCheck, bgColorRow, bgToleranceCtrl);

        autoTrimCheck = new CheckBox("周囲の透明余白を自動トリミング");
        autoTrimCheck.setOnAction(e -> {
            if (isUpdating) return;
            config.setAutoTrimEnabled(autoTrimCheck.isSelected());
            triggerUpdate();
        });

        card.getChildren().addAll(bgRemoveCheck, bgRemoveOptionsBox, autoTrimCheck);
        return card;
    }

    // --- 5. 画質調整 ---
    private VBox buildImageAdjustCard() {
        Button resetAdjustBtn = new Button("リセット");
        resetAdjustBtn.getStyleClass().add("mini-link-button");
        resetAdjustBtn.setOnAction(e -> resetColorAdjustments());

        VBox card = createCard("画質調整", resetAdjustBtn);

        brightnessCtrl = NumericSliderControl.forInt("明るさ", -100, 100, 0, 0, "", v -> {
            if (isUpdating) return;
            config.setBrightness(v);
            triggerUpdate();
        });

        contrastCtrl = NumericSliderControl.forInt("コントラスト", -100, 100, 0, 0, "", v -> {
            if (isUpdating) return;
            config.setContrast(v);
            triggerUpdate();
        });

        saturationCtrl = NumericSliderControl.forInt("彩度", -100, 100, 0, 0, "", v -> {
            if (isUpdating) return;
            config.setSaturation(v);
            triggerUpdate();
        });

        Label hint = new Label("※ スライダーをダブルクリックで初期値にリセット");
        hint.getStyleClass().add("hint-label");

        card.getChildren().addAll(
            brightnessCtrl,
            contrastCtrl,
            saturationCtrl,
            hint
        );
        return card;
    }

    private VBox buildFooter() {
        VBox footer = new VBox(8);
        footer.setPadding(new Insets(10, 14, 12, 14));
        footer.getStyleClass().add("inspector-footer");

        autoApplyCheck = new CheckBox("変更をリアルタイム反映");
        autoApplyCheck.setSelected(true);
        autoApplyCheck.setOnAction(e -> {
            if (autoApplyCheck.isSelected()) {
                triggerUpdate();
            }
        });

        applyBtn = new Button("ドット絵を再変換");
        applyBtn.setGraphic(Icons.create(Icons.SPARKLES, 14));
        applyBtn.getStyleClass().add("primary-button");
        applyBtn.setMaxWidth(Double.MAX_VALUE);
        applyBtn.setOnAction(e -> {
            syncConfigToTargetLayer();
            if (onConfigChangedListener != null) {
                onConfigChangedListener.run();
            }
        });

        footer.getChildren().addAll(autoApplyCheck, applyBtn);
        return footer;
    }

    public void syncUIFromConfig() {
        isUpdating = true;

        // 解像度
        resModeButtons.forEach((m, b) -> b.setSelected(m == config.getResolutionMode()));
        rebuildResolutionControls();
        samplingCombo.setValue(config.getSamplingMode());

        // パレット
        paletteTypeButtons.forEach((t, b) -> b.setSelected(t == config.getPaletteType()));
        if (config.getPresetPalette() != null && !presetCombo.getItems().contains(config.getPresetPalette())) {
            activePresetCategory = ColorPalette.Category.ALL;
            presetCategoryButtons.forEach((c, b) -> b.setSelected(c == activePresetCategory));
            refreshPresetComboItems();
        }
        presetCombo.setValue(config.getPresetPalette());
        kMeansCtrl.setValue(config.getKMeansColors());
        updatePaletteVisibility();
        updateSwatchPreview();

        // ディザ & 仕上げ
        ditherCombo.setValue(config.getDitherType());
        ditherStrengthCtrl.setValue(config.getDitherStrength() * 100.0);
        updateDitherStrengthVisibility();

        edgeCtrl.setValue(config.getEdgeEnhance());

        outlineCheck.setSelected(config.isOutlineEnabled());
        outlineColorPicker.setValue(rgbToFxColor(config.getOutlineColor()));
        outlineDiagCheck.setSelected(config.isOutlineDiagonal());
        updateOutlineVisibility();

        // 背景透過 & トリミング
        bgRemoveCheck.setSelected(config.isBgRemovalEnabled());
        bgAutoCornerCheck.setSelected(config.isBgRemovalAutoCorner());
        bgColorPicker.setValue(rgbToFxColor(config.getBgRemovalColor()));
        bgToleranceCtrl.setValue(config.getBgRemovalTolerance());
        autoTrimCheck.setSelected(config.isAutoTrimEnabled());
        updateBgRemoveVisibility();

        // 画質
        brightnessCtrl.setValue(config.getBrightness());
        contrastCtrl.setValue(config.getContrast());
        saturationCtrl.setValue(config.getSaturation());

        isUpdating = false;
    }

    private void updatePaletteVisibility() {
        PixelConfig.PaletteType type = config.getPaletteType();
        setVisibleManaged(presetBox, type == PixelConfig.PaletteType.PRESET);
        setVisibleManaged(customPaletteBox, type == PixelConfig.PaletteType.CUSTOM);
        setVisibleManaged(swatchSection, type == PixelConfig.PaletteType.PRESET || type == PixelConfig.PaletteType.CUSTOM);
        setVisibleManaged(kMeansBox, type == PixelConfig.PaletteType.K_MEANS);
    }

    private void updateDitherStrengthVisibility() {
        setVisibleManaged(ditherStrengthBox, config.getDitherType() != PixelConfig.DitherType.NONE);
    }

    private void updateOutlineVisibility() {
        setVisibleManaged(outlineOptionsBox, config.isOutlineEnabled());
    }

    private void updateBgRemoveVisibility() {
        setVisibleManaged(bgRemoveOptionsBox, config.isBgRemovalEnabled());
        updateBgColorRowVisibility();
    }

    private void updateBgColorRowVisibility() {
        setVisibleManaged(bgColorRow, config.isBgRemovalEnabled() && !config.isBgRemovalAutoCorner());
    }

    private void setVisibleManaged(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private HBox createFieldHeader(String labelText, String valueText) {
        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("field-label");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label val = new Label(valueText);
        val.getStyleClass().add("value-badge");

        HBox row = new HBox(6, lbl, spacer, val);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private Slider createResettableSlider(double min, double max, double initial, double defaultVal, Consumer<Double> onChange) {
        Slider slider = new Slider(min, max, initial);
        slider.valueProperty().addListener((obs, oldV, newV) -> {
            if (isUpdating) return;
            onChange.accept(newV.doubleValue());
        });
        slider.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                slider.setValue(defaultVal);
            }
        });
        return slider;
    }

    private void resetColorAdjustments() {
        isUpdating = true;
        config.setBrightness(0);
        config.setContrast(0);
        config.setSaturation(0);
        brightnessCtrl.setValue(0);
        contrastCtrl.setValue(0);
        saturationCtrl.setValue(0);
        isUpdating = false;
        triggerUpdate();
    }

    private void resetAllSettings() {
        config.copyFrom(new PixelConfig());
        syncUIFromConfig();
        triggerUpdate();
        notifyStatus("すべての変換設定を初期値に戻しました");
    }

    private String formatSignedInt(int v) {
        return v > 0 ? ("+" + v) : String.valueOf(v);
    }

    private static int fxColorToRgb(Color c) {
        int r = (int) Math.round(c.getRed() * 255);
        int g = (int) Math.round(c.getGreen() * 255);
        int b = (int) Math.round(c.getBlue() * 255);
        return (r << 16) | (g << 8) | b;
    }

    private static Color rgbToFxColor(int rgb) {
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    private void triggerUpdate() {
        syncConfigToTargetLayer();
        if (autoApplyCheck.isSelected() && onConfigChangedListener != null) {
            onConfigChangedListener.run();
        }
    }

    private void syncConfigToTargetLayer() {
        if (targetLayer != null) {
            targetLayer.setPixelConfig(config);
        }
    }

    public void setTargetLayer(ImageLayer layer) {
        this.targetLayer = layer;
        isUpdating = true;
        if (layer == null) {
            targetLayerLabel.setText("対象: レイヤーなし");
            layerPixelToggle.setDisable(true);
            layerPixelToggle.setSelected(true);
            layerPixelToggle.setText("Pixel化: ON");
        } else {
            targetLayerLabel.setText("対象: " + layer.getName());
            layerPixelToggle.setDisable(false);
            layerPixelToggle.setSelected(layer.isPixelateEnabled());
            layerPixelToggle.setText(layer.isPixelateEnabled() ? "Pixel化: ON" : "Pixel化: OFF");
            config.copyFrom(layer.getPixelConfig());
        }
        isUpdating = false;
        syncUIFromConfig();
        updateCardsEnabledState();
    }

    private void updateCardsEnabledState() {
        boolean enabled = (targetLayer == null || targetLayer.isPixelateEnabled());
        cardsContainer.setDisable(!enabled);
        cardsContainer.setOpacity(enabled ? 1.0 : 0.48);
    }

    private void notifyStatus(String msg) {
        if (onStatusMessage != null) onStatusMessage.accept(msg);
    }

    public boolean isAutoApplySelected() { return autoApplyCheck.isSelected(); }
    public void setAutoApplySelected(boolean selected) { autoApplyCheck.setSelected(selected); }

    public void setOnConfigChangedListener(Runnable listener) { this.onConfigChangedListener = listener; }
    public void setOnLayerPixelateToggled(Consumer<Boolean> listener) { this.onLayerPixelateToggled = listener; }
    private VBox buildDetailedEffectCard() {
        VBox card = createCard("エフェクト（詳細設定）", null);

        ComboBox<String> fxCombo = new ComboBox<>();
        fxCombo.getItems().addAll(
            "CRT走査線",
            "ブルーム発光",
            "グレイン (粒子ノイズ)",
            "色収差 (RGBズレ)",
            "境界グロー (ネオン発光)",
            "紙質感 (ヴィンテージ)",
            "ドロップシャドウ"
        );
        fxCombo.setValue("CRT走査線");
        fxCombo.setMaxWidth(Double.MAX_VALUE);

        // 1. CRT走査線
        NumericSliderControl crtStrength = NumericSliderControl.forInt("走査線の濃さ", 10, 95, 35, 35, "%", v -> {});
        NumericSliderControl crtPitch = NumericSliderControl.forInt("間隔 (ピッチ)", 2, 8, 2, 2, "px", v -> {});
        VBox crtBox = new VBox(7, crtStrength, crtPitch);

        // 2. ブルーム発光
        NumericSliderControl bloomThresh = NumericSliderControl.forInt("発光しきい値", 60, 245, 165, 165, "", v -> {});
        NumericSliderControl bloomStr = NumericSliderControl.forInt("発光強度", 10, 140, 55, 55, "%", v -> {});
        NumericSliderControl bloomRad = NumericSliderControl.forInt("ぼかし半径", 1, 14, 5, 5, "px", v -> {});
        VBox bloomBox = new VBox(7, bloomThresh, bloomStr, bloomRad);

        // 3. グレイン
        NumericSliderControl grainStr = NumericSliderControl.forInt("ノイズ強度", 4, 64, 16, 16, "", v -> {});
        NumericSliderControl grainSeed = NumericSliderControl.forInt("シード値", 1, 999, 42, 42, "", v -> {});
        VBox grainBox = new VBox(7, grainStr, grainSeed);

        // 4. 色収差
        NumericSliderControl chromaShift = NumericSliderControl.forInt("RGBズレ幅", 1, 20, 4, 4, "px", v -> {});
        VBox chromaBox = new VBox(7, chromaShift);

        // 5. 境界グロー
        ColorPicker glowColor = new ColorPicker(Color.web("#38BDF8"));
        glowColor.setMaxWidth(Double.MAX_VALUE);
        HBox glowColorRow = new HBox(8, makeMinLabel("発光色:"), glowColor);
        glowColorRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(glowColor, Priority.ALWAYS);
        NumericSliderControl glowRad = NumericSliderControl.forInt("広がり半径", 1, 16, 6, 6, "px", v -> {});
        NumericSliderControl glowStr = NumericSliderControl.forInt("発光強度", 15, 140, 90, 90, "%", v -> {});
        VBox glowBox = new VBox(7, glowColorRow, glowRad, glowStr);

        // 6. 紙質感
        NumericSliderControl paperStr = NumericSliderControl.forInt("質感の強さ", 20, 180, 100, 100, "%", v -> {});
        VBox paperBox = new VBox(7, paperStr);

        // 7. ドロップシャドウ
        ColorPicker shadowColor = new ColorPicker(Color.BLACK);
        shadowColor.setMaxWidth(Double.MAX_VALUE);
        HBox shadowColorRow = new HBox(8, makeMinLabel("影の色:"), shadowColor);
        shadowColorRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(shadowColor, Priority.ALWAYS);
        NumericSliderControl shOffX = NumericSliderControl.forInt("横オフセット (X)", -20, 20, 6, 6, "px", v -> {});
        NumericSliderControl shOffY = NumericSliderControl.forInt("縦オフセット (Y)", -20, 20, 6, 6, "px", v -> {});
        NumericSliderControl shBlur = NumericSliderControl.forInt("ぼかし半径", 0, 14, 4, 4, "px", v -> {});
        NumericSliderControl shOp = NumericSliderControl.forInt("影の濃さ", 10, 100, 55, 55, "%", v -> {});
        VBox shadowBox = new VBox(7, shadowColorRow, shOffX, shOffY, shBlur, shOp);

        VBox[] boxes = {crtBox, bloomBox, grainBox, chromaBox, glowBox, paperBox, shadowBox};
        Runnable syncFxBox = () -> {
            int idx = fxCombo.getSelectionModel().getSelectedIndex();
            for (int i = 0; i < boxes.length; i++) {
                boolean show = (i == idx);
                boxes[i].setVisible(show);
                boxes[i].setManaged(show);
            }
        };
        fxCombo.setOnAction(e -> syncFxBox.run());
        syncFxBox.run();

        Button applyFxBtn = new Button("選択レイヤーにエフェクト適用");
        applyFxBtn.setGraphic(Icons.create(Icons.SPARKLES, 14));
        applyFxBtn.getStyleClass().add("primary-button");
        applyFxBtn.setMaxWidth(Double.MAX_VALUE);
        applyFxBtn.setTooltip(new Tooltip("現在の詳細パラメータで選択中のレイヤーにエフェクトを適用します（Undo可能）"));
        applyFxBtn.setOnAction(e -> {
            if (onApplyDetailedEffect == null) return;
            int idx = fxCombo.getSelectionModel().getSelectedIndex();
            EffectRequest req = switch (idx) {
                case 0 -> new EffectRequest("CRT", crtStrength.getValue() / 100.0, (int) Math.round(crtPitch.getValue()), 0, 0, null);
                case 1 -> new EffectRequest("BLOOM", bloomStr.getValue() / 100.0, (int) Math.round(bloomThresh.getValue()), (int) Math.round(bloomRad.getValue()), 0, null);
                case 2 -> new EffectRequest("GRAIN", grainStr.getValue(), (int) Math.round(grainSeed.getValue()), 0, 0, null);
                case 3 -> new EffectRequest("CHROMA", 1.0, (int) Math.round(chromaShift.getValue()), 0, 0, null);
                case 4 -> new EffectRequest("GLOW", glowStr.getValue() / 100.0, (int) Math.round(glowRad.getValue()), 0, 0, glowColor.getValue());
                case 5 -> new EffectRequest("PAPER", paperStr.getValue() / 100.0, 0, 0, 0, null);
                case 6 -> new EffectRequest("SHADOW", shOp.getValue() / 100.0, (int) Math.round(shOffX.getValue()), (int) Math.round(shOffY.getValue()), (int) Math.round(shBlur.getValue()), shadowColor.getValue());
                default -> null;
            };
            if (req != null) onApplyDetailedEffect.accept(req);
        });

        Label hint = new Label("※ 適用後にやり直したい場合は「戻す (Ctrl+Z)」で元に戻せます");
        hint.getStyleClass().add("hint-label");
        hint.setWrapText(true);

        card.getChildren().addAll(fxCombo, crtBox, bloomBox, grainBox, chromaBox, glowBox, paperBox, shadowBox, applyFxBtn, hint);
        return card;
    }

    private Label makeMinLabel(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("field-label");
        l.setMinWidth(Region.USE_PREF_SIZE);
        return l;
    }

    public void setOnApplyToAllLayers(Runnable listener) { this.onApplyToAllLayers = listener; }
    public void setOnApplyDetailedEffect(Consumer<EffectRequest> listener) { this.onApplyDetailedEffect = listener; }
    public void setOnSwatchPickColor(Consumer<Color> listener) { this.onSwatchPickColor = listener; }
    public void setOnStatusMessage(Consumer<String> listener) { this.onStatusMessage = listener; }
}
