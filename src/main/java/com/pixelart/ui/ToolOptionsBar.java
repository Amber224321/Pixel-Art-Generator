package com.pixelart.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;

import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * 選択中のツールに応じた専用オプションだけを表示するコンテキストバー。
 * 描画系ツールの設定は右インスペクターの「ペン」タブに集約されています。
 */
public class ToolOptionsBar extends HBox {

    private final HBox cropControls = new HBox(8);
    private final CheckBox cropActiveLayerOnlyCheck = new CheckBox("選択レイヤーのみ（他レイヤー維持）");
    private final HBox selectControls = new HBox(8);
    private final HBox wandToleranceBox = new HBox(6);

    private Runnable onApplyCrop;
    private Runnable onCancelCrop;
    private DoubleConsumer onCropAspectChanged;
    private Runnable onDeleteSelection;
    private Runnable onInvertSelection;
    private Runnable onClearSelection;
    private IntConsumer onWandToleranceChanged;

    public ToolOptionsBar() {
        setSpacing(10);
        setPadding(new Insets(5, 12, 5, 12));
        setAlignment(Pos.CENTER_LEFT);
        setMinWidth(0);
        getStyleClass().add("tool-options-bar");

        // --- クロップオプション ---
        cropControls.setAlignment(Pos.CENTER_LEFT);
        Label ratioLbl = new Label("比率:");
        ratioLbl.getStyleClass().add("field-label");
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
        cropActiveLayerOnlyCheck.setTooltip(new Tooltip("ONにすると他のレイヤー（複製レイヤーなど）やキャンバスサイズは変えず、選択中のレイヤーだけ枠外を切り抜きます"));

        Button applyCropBtn = new Button("クロップ確定 (Enter)");
        applyCropBtn.getStyleClass().add("primary-button");
        applyCropBtn.setOnAction(e -> { if (onApplyCrop != null) onApplyCrop.run(); });
        Button cancelCropBtn = new Button("キャンセル");
        cancelCropBtn.getStyleClass().add("toolbar-button");
        cancelCropBtn.setOnAction(e -> { if (onCancelCrop != null) onCancelCrop.run(); });
        cropControls.getChildren().addAll(ratioLbl, ratioCombo, cropActiveLayerOnlyCheck, applyCropBtn, cancelCropBtn);

        // --- 選択 & マジックワンドオプション ---
        selectControls.setAlignment(Pos.CENTER_LEFT);
        wandToleranceBox.setAlignment(Pos.CENTER_LEFT);
        Label tolLbl = new Label("許容度:");
        tolLbl.getStyleClass().add("field-label");
        Slider tolSlider = new Slider(0, 100, 25);
        tolSlider.setPrefWidth(88);
        HBox tolStepper = createInlineIntStepper(0, 100, 25, tolSlider, v -> {
            if (onWandToleranceChanged != null) onWandToleranceChanged.accept(v);
        });
        wandToleranceBox.getChildren().addAll(tolLbl, tolSlider, tolStepper, new Label("%"));

        Button delSelBtn = new Button("選択範囲を透過削除 (Del)");
        delSelBtn.getStyleClass().add("primary-button");
        delSelBtn.setOnAction(e -> { if (onDeleteSelection != null) onDeleteSelection.run(); });
        Button invSelBtn = new Button("選択反転");
        invSelBtn.getStyleClass().add("toolbar-button");
        invSelBtn.setOnAction(e -> { if (onInvertSelection != null) onInvertSelection.run(); });
        Button clrSelBtn = new Button("選択解除 (Esc)");
        clrSelBtn.getStyleClass().add("toolbar-button");
        clrSelBtn.setOnAction(e -> { if (onClearSelection != null) onClearSelection.run(); });
        selectControls.getChildren().addAll(wandToleranceBox, delSelBtn, invSelBtn, clrSelBtn);

        getChildren().addAll(cropControls, selectControls);
        updateForTool(RetouchToolbarView.ToolMode.PAN, true);
    }

    public void updateForTool(RetouchToolbarView.ToolMode mode, boolean pixelateEnabled) {
        boolean isCrop = (mode == RetouchToolbarView.ToolMode.CROP);
        boolean isSel = (mode == RetouchToolbarView.ToolMode.SELECT_RECT || mode == RetouchToolbarView.ToolMode.MAGIC_WAND);
        setGroupVisible(cropControls, isCrop);
        setGroupVisible(selectControls, isSel);
        setGroupVisible(wandToleranceBox, mode == RetouchToolbarView.ToolMode.MAGIC_WAND);

        boolean anyVisible = isCrop || isSel;
        setVisible(anyVisible);
        setManaged(anyVisible);
    }

    private HBox createInlineIntStepper(int min, int max, int initial, Slider slider, IntConsumer onChange) {
        final int[] val = {initial};
        final boolean[] syncing = {false};

        Button dec = new Button("◀");
        dec.getStyleClass().addAll("step-arrow-btn", "step-arrow-left");
        dec.setFocusTraversable(false);

        TextField field = new TextField(String.valueOf(initial));
        field.getStyleClass().add("numeric-value-field");
        field.setPrefWidth(40);
        field.setMaxWidth(40);

        Button inc = new Button("▶");
        inc.getStyleClass().addAll("step-arrow-btn", "step-arrow-right");
        inc.setFocusTraversable(false);

        IntConsumer applyVal = next -> {
            int clamped = Math.max(min, Math.min(max, next));
            syncing[0] = true;
            val[0] = clamped;
            slider.setValue(clamped);
            field.setText(String.valueOf(clamped));
            syncing[0] = false;
            onChange.accept(clamped);
        };

        dec.setOnAction(e -> applyVal.accept(val[0] - 1));
        inc.setOnAction(e -> applyVal.accept(val[0] + 1));

        Runnable commit = () -> {
            try {
                applyVal.accept(Integer.parseInt(field.getText().trim()));
            } catch (Exception ignored) {
                field.setText(String.valueOf(val[0]));
            }
        };
        field.setOnAction(e -> commit.run());
        field.focusedProperty().addListener((o, wasF, isF) -> { if (!isF) commit.run(); });

        slider.valueProperty().addListener((o, ov, nv) -> {
            if (syncing[0] || nv == null) return;
            int iv = (int) Math.round(nv.doubleValue());
            if (iv == val[0]) return;
            syncing[0] = true;
            val[0] = iv;
            field.setText(String.valueOf(iv));
            syncing[0] = false;
            onChange.accept(iv);
        });

        HBox box = new HBox(0, dec, field, inc);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private void setGroupVisible(javafx.scene.Node n, boolean v) {
        n.setVisible(v);
        n.setManaged(v);
    }

    public boolean isCropActiveLayerOnly() {
        return cropActiveLayerOnlyCheck.isSelected();
    }

    public void setOnApplyCrop(Runnable r) { this.onApplyCrop = r; }
    public void setOnCancelCrop(Runnable r) { this.onCancelCrop = r; }
    public void setOnCropAspectChanged(DoubleConsumer c) { this.onCropAspectChanged = c; }
    public void setOnDeleteSelection(Runnable r) { this.onDeleteSelection = r; }
    public void setOnInvertSelection(Runnable r) { this.onInvertSelection = r; }
    public void setOnClearSelection(Runnable r) { this.onClearSelection = r; }
    public void setOnWandToleranceChanged(IntConsumer c) { this.onWandToleranceChanged = c; }
}
