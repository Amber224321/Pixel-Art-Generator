package com.pixelart.ui;

import com.pixelart.model.ImageEditConfig;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/**
 * 右インスペクター「編集」タブ：元画像に対する変形・色調補正・フィルター。
 * 全スライダー項目に手入力＆1ステップ増減矢印ボタンを搭載。
 */
public class ImageEditPanelView extends ScrollPane {

    private final ImageEditConfig config;
    private Runnable onEditChanged;
    private Runnable onResizeDialogRequest;
    private boolean isUpdating = false;

    // 変形
    private NumericSliderControl fineAngleCtrl;
    private ToggleButton flipHBtn;
    private ToggleButton flipVBtn;

    // 色調補正
    private NumericSliderControl exposureCtrl, gammaCtrl, shadowsCtrl, highlightsCtrl;
    private NumericSliderControl hueCtrl, tempCtrl, tintCtrl, posterizeCtrl;
    private ComboBox<ImageEditConfig.ColorEffect> effectCombo;

    // フィルター
    private NumericSliderControl denoiseCtrl, sharpenCtrl, blurCtrl, vignetteCtrl, chromaCtrl, scanlineCtrl;

    public ImageEditPanelView(ImageEditConfig config) {
        this.config = config;
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        getStyleClass().add("inspector-scroll");

        VBox content = new VBox(11);
        content.setPadding(new Insets(11, 13, 16, 13));
        content.getStyleClass().add("inspector-content");

        content.getChildren().addAll(
            buildTransformCard(),
            buildColorToneCard(),
            buildFilterCard()
        );

        setContent(content);
        syncFromConfig();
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

    private VBox buildTransformCard() {
        Button resetBtn = new Button("リセット");
        resetBtn.getStyleClass().add("mini-link-button");
        resetBtn.setOnAction(e -> {
            config.setRotation90(0);
            config.setFineAngle(0);
            config.setFlipHorizontal(false);
            config.setFlipVertical(false);
            syncFromConfig();
            notifyChanged();
        });

        VBox card = createCard("変形 & 構図", resetBtn);

        HBox btnRow = new HBox(5);
        Button rotL = new Button();
        rotL.setGraphic(Icons.create(Icons.ROTATE_LEFT, 14));
        rotL.getStyleClass().add("toolbar-button");
        rotL.setTooltip(new Tooltip("左に90°回転"));
        rotL.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(rotL, Priority.ALWAYS);
        rotL.setOnAction(e -> { config.setRotation90(config.getRotation90() - 90); notifyChanged(); });

        Button rotR = new Button();
        rotR.setGraphic(Icons.create(Icons.ROTATE_RIGHT, 14));
        rotR.getStyleClass().add("toolbar-button");
        rotR.setTooltip(new Tooltip("右に90°回転"));
        rotR.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(rotR, Priority.ALWAYS);
        rotR.setOnAction(e -> { config.setRotation90(config.getRotation90() + 90); notifyChanged(); });

        flipHBtn = new ToggleButton();
        flipHBtn.setGraphic(Icons.create(Icons.FLIP_H, 14));
        flipHBtn.getStyleClass().add("toolbar-toggle");
        flipHBtn.setTooltip(new Tooltip("左右反転"));
        flipHBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(flipHBtn, Priority.ALWAYS);
        flipHBtn.setOnAction(e -> { if (!isUpdating) { config.setFlipHorizontal(flipHBtn.isSelected()); notifyChanged(); } });

        flipVBtn = new ToggleButton();
        flipVBtn.setGraphic(Icons.create(Icons.FLIP_V, 14));
        flipVBtn.getStyleClass().add("toolbar-toggle");
        flipVBtn.setTooltip(new Tooltip("上下反転"));
        flipVBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(flipVBtn, Priority.ALWAYS);
        flipVBtn.setOnAction(e -> { if (!isUpdating) { config.setFlipVertical(flipVBtn.isSelected()); notifyChanged(); } });

        btnRow.getChildren().addAll(rotL, rotR, flipHBtn, flipVBtn);

        fineAngleCtrl = NumericSliderControl.forDouble("傾き補正", -45, 45, 0.5, 0, 0, "°", v -> {
            if (!isUpdating) { config.setFineAngle(v); notifyChanged(); }
        });

        Button resizeBtn = new Button("画像リサイズ / キャンバス拡張...");
        resizeBtn.getStyleClass().add("toolbar-button");
        resizeBtn.setMaxWidth(Double.MAX_VALUE);
        resizeBtn.setOnAction(e -> { if (onResizeDialogRequest != null) onResizeDialogRequest.run(); });

        card.getChildren().addAll(btnRow, fineAngleCtrl, resizeBtn);
        return card;
    }

    private VBox buildColorToneCard() {
        Button resetBtn = new Button("リセット");
        resetBtn.getStyleClass().add("mini-link-button");
        resetBtn.setOnAction(e -> {
            config.setExposure(0);
            config.setGamma(1.0);
            config.setShadows(0);
            config.setHighlights(0);
            config.setHueShift(0);
            config.setTemperature(0);
            config.setTint(0);
            config.setPosterizeLevels(0);
            config.setColorEffect(ImageEditConfig.ColorEffect.NONE);
            syncFromConfig();
            notifyChanged();
        });

        VBox card = createCard("色調補正 & トーン", resetBtn);

        exposureCtrl = NumericSliderControl.forInt("露光量", -100, 100, 0, 0, "", v -> {
            if (!isUpdating) { config.setExposure(v); notifyChanged(); }
        });
        gammaCtrl = NumericSliderControl.forDouble("ガンマ", 0.2, 3.0, 0.05, 1.0, 1.0, "", v -> {
            if (!isUpdating) { config.setGamma(v); notifyChanged(); }
        });
        shadowsCtrl = NumericSliderControl.forInt("シャドウ", -100, 100, 0, 0, "", v -> {
            if (!isUpdating) { config.setShadows(v); notifyChanged(); }
        });
        highlightsCtrl = NumericSliderControl.forInt("ハイライト", -100, 100, 0, 0, "", v -> {
            if (!isUpdating) { config.setHighlights(v); notifyChanged(); }
        });
        hueCtrl = NumericSliderControl.forInt("色相シフト", -180, 180, 0, 0, "°", v -> {
            if (!isUpdating) { config.setHueShift(v); notifyChanged(); }
        });
        tempCtrl = NumericSliderControl.forInt("色温度", -100, 100, 0, 0, "", v -> {
            if (!isUpdating) { config.setTemperature(v); notifyChanged(); }
        });
        tintCtrl = NumericSliderControl.forInt("ティント", -100, 100, 0, 0, "", v -> {
            if (!isUpdating) { config.setTint(v); notifyChanged(); }
        });
        posterizeCtrl = NumericSliderControl.forInt("ポスタリゼーション (0=OFF)", 0, 16, 0, 0, "階調", v -> {
            if (!isUpdating) {
                int iv = (int) Math.round(v);
                config.setPosterizeLevels(iv == 1 ? 2 : iv);
                notifyChanged();
            }
        });

        Label effLbl = new Label("カラーエフェクト");
        effLbl.getStyleClass().add("field-label");
        effectCombo = new ComboBox<>();
        effectCombo.getItems().addAll(ImageEditConfig.ColorEffect.values());
        effectCombo.setMaxWidth(Double.MAX_VALUE);
        effectCombo.setOnAction(e -> {
            if (!isUpdating) {
                config.setColorEffect(effectCombo.getValue());
                notifyChanged();
            }
        });

        card.getChildren().addAll(
            exposureCtrl, gammaCtrl, shadowsCtrl, highlightsCtrl,
            hueCtrl, tempCtrl, tintCtrl, posterizeCtrl,
            effLbl, effectCombo
        );
        return card;
    }

    private VBox buildFilterCard() {
        Button resetBtn = new Button("リセット");
        resetBtn.getStyleClass().add("mini-link-button");
        resetBtn.setOnAction(e -> {
            config.setDenoiseStrength(0);
            config.setSharpenStrength(0);
            config.setGaussianBlur(0);
            config.setVignetteStrength(0);
            config.setChromaticAberration(0);
            config.setScanlineStrength(0);
            syncFromConfig();
            notifyChanged();
        });

        VBox card = createCard("フィルター & 前処理", resetBtn);

        denoiseCtrl = NumericSliderControl.forInt("ノイズ除去 (輪郭保持)", 0, 100, 0, 0, "%", v -> {
            if (!isUpdating) { config.setDenoiseStrength(v); notifyChanged(); }
        });
        sharpenCtrl = NumericSliderControl.forInt("シャープネス", 0, 100, 0, 0, "%", v -> {
            if (!isUpdating) { config.setSharpenStrength(v); notifyChanged(); }
        });
        blurCtrl = NumericSliderControl.forInt("ガウスぼかし", 0, 12, 0, 0, "px", v -> {
            if (!isUpdating) { config.setGaussianBlur(v); notifyChanged(); }
        });
        vignetteCtrl = NumericSliderControl.forInt("ビネット (周辺減光)", 0, 100, 0, 0, "%", v -> {
            if (!isUpdating) { config.setVignetteStrength(v); notifyChanged(); }
        });
        chromaCtrl = NumericSliderControl.forInt("色収差 (RGBズレ)", 0, 10, 0, 0, "px", v -> {
            if (!isUpdating) { config.setChromaticAberration(v); notifyChanged(); }
        });
        scanlineCtrl = NumericSliderControl.forInt("CRTスキャンライン", 0, 100, 0, 0, "%", v -> {
            if (!isUpdating) { config.setScanlineStrength(v); notifyChanged(); }
        });

        Label hint = new Label("※ ノイズ除去はドット絵化前の下処理に効果的です");
        hint.getStyleClass().add("hint-label");

        card.getChildren().addAll(
            denoiseCtrl, sharpenCtrl, blurCtrl, vignetteCtrl, chromaCtrl, scanlineCtrl, hint
        );
        return card;
    }

    public void syncFromConfig() {
        isUpdating = true;
        fineAngleCtrl.setValue(config.getFineAngle());
        flipHBtn.setSelected(config.isFlipHorizontal());
        flipVBtn.setSelected(config.isFlipVertical());

        exposureCtrl.setValue(config.getExposure());
        gammaCtrl.setValue(config.getGamma());
        shadowsCtrl.setValue(config.getShadows());
        highlightsCtrl.setValue(config.getHighlights());
        hueCtrl.setValue(config.getHueShift());
        tempCtrl.setValue(config.getTemperature());
        tintCtrl.setValue(config.getTint());
        posterizeCtrl.setValue(config.getPosterizeLevels());
        effectCombo.setValue(config.getColorEffect());

        denoiseCtrl.setValue(config.getDenoiseStrength());
        sharpenCtrl.setValue(config.getSharpenStrength());
        blurCtrl.setValue(config.getGaussianBlur());
        vignetteCtrl.setValue(config.getVignetteStrength());
        chromaCtrl.setValue(config.getChromaticAberration());
        scanlineCtrl.setValue(config.getScanlineStrength());
        isUpdating = false;
    }

    private void notifyChanged() {
        if (onEditChanged != null) onEditChanged.run();
    }

    public void setOnEditChanged(Runnable r) { this.onEditChanged = r; }
    public void setOnResizeDialogRequest(Runnable r) { this.onResizeDialogRequest = r; }
}
