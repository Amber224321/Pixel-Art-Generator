package com.pixelart.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.DoubleConsumer;

/**
 * 「項目ラベル + [◀] [数字手入力] [▶] + スライダー」を一体化した再利用コントロール。
 * ダブルクリックで初期値リセット、テキスト欄での上下キー増減にも対応。
 */
public class NumericSliderControl extends VBox {

    private final Label titleLabel;
    private final Slider slider;
    private final Button decBtn;
    private final TextField valueField;
    private final Button incBtn;
    private final Label unitLabel;

    private double min;
    private double max;
    private final double step;
    private final double defaultValue;
    private final boolean integerMode;
    private final DoubleConsumer onChange;
    private double currentValue;
    private boolean syncing = false;

    public static NumericSliderControl forInt(String label, int min, int max, int initial, int defaultVal, String unit, DoubleConsumer onChange) {
        return new NumericSliderControl(label, min, max, 1.0, initial, defaultVal, unit, true, onChange);
    }

    public static NumericSliderControl forDouble(String label, double min, double max, double step, double initial, double defaultVal, String unit, DoubleConsumer onChange) {
        return new NumericSliderControl(label, min, max, step, initial, defaultVal, unit, false, onChange);
    }

    private NumericSliderControl(String label, double min, double max, double step, double initial, double defaultVal,
                                 String unit, boolean integerMode, DoubleConsumer onChange) {
        super(4);
        this.min = min;
        this.max = max;
        this.step = step;
        this.defaultValue = defaultVal;
        this.integerMode = integerMode;
        this.onChange = onChange;
        this.currentValue = snap(clamp(initial));

        titleLabel = new Label(label);
        titleLabel.getStyleClass().add("field-label");
        titleLabel.setMinWidth(Region.USE_PREF_SIZE);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        decBtn = new Button("◀");
        decBtn.getStyleClass().addAll("step-arrow-btn", "step-arrow-left");
        decBtn.setFocusTraversable(false);
        decBtn.setOnAction(e -> setValue(currentValue - step, true));

        valueField = new TextField(formatValue(currentValue));
        valueField.getStyleClass().add("numeric-value-field");
        valueField.setPrefWidth(integerMode ? 46 : 52);
        valueField.setMaxWidth(integerMode ? 46 : 52);
        valueField.setOnAction(e -> commitText());
        valueField.focusedProperty().addListener((obs, wasF, isF) -> {
            if (!isF) commitText();
        });
        valueField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.UP) {
                setValue(currentValue + step, true);
                e.consume();
            } else if (e.getCode() == KeyCode.DOWN) {
                setValue(currentValue - step, true);
                e.consume();
            }
        });

        incBtn = new Button("▶");
        incBtn.getStyleClass().addAll("step-arrow-btn", "step-arrow-right");
        incBtn.setFocusTraversable(false);
        incBtn.setOnAction(e -> setValue(currentValue + step, true));

        HBox stepperBox = new HBox(0, decBtn, valueField, incBtn);
        stepperBox.setAlignment(Pos.CENTER);

        unitLabel = new Label(unit != null ? unit : "");
        unitLabel.getStyleClass().add("unit-label");
        unitLabel.setMinWidth(Region.USE_PREF_SIZE);
        if (unit == null || unit.isEmpty()) {
            unitLabel.setVisible(false);
            unitLabel.setManaged(false);
        }

        HBox header = new HBox(5, titleLabel, spacer, stepperBox, unitLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        slider = new Slider(min, max, currentValue);
        slider.setBlockIncrement(step);
        slider.setTooltip(new Tooltip("ダブルクリックで初期値に戻す"));
        slider.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                setValue(defaultValue, true);
            }
        });

        slider.valueProperty().addListener((obs, oldV, newV) -> {
            if (syncing || newV == null) return;
            double v = snap(clamp(newV.doubleValue()));
            if (Math.abs(v - currentValue) < 1e-7) return;
            syncing = true;
            currentValue = v;
            valueField.setText(formatValue(v));
            syncing = false;
            if (this.onChange != null) this.onChange.accept(v);
        });

        getChildren().addAll(header, slider);
    }

    private void commitText() {
        String text = valueField.getText();
        if (text == null || text.isBlank()) {
            valueField.setText(formatValue(currentValue));
            return;
        }
        try {
            double parsed = Double.parseDouble(text.trim());
            setValue(parsed, true);
        } catch (NumberFormatException ex) {
            valueField.setText(formatValue(currentValue));
        }
    }

    private String formatValue(double val) {
        if (integerMode) return String.valueOf((int) Math.round(val));
        if (step >= 0.1) return String.format("%.1f", val);
        return String.format("%.2f", val);
    }

    private double clamp(double v) {
        return Math.max(min, Math.min(max, v));
    }

    private double snap(double v) {
        if (integerMode) return Math.round(v);
        return Math.round(v / step) * step;
    }

    public void setValue(double val) {
        setValue(val, false);
    }

    public void setValue(double val, boolean fireCallback) {
        double clamped = snap(clamp(val));
        syncing = true;
        currentValue = clamped;
        slider.setValue(clamped);
        valueField.setText(formatValue(clamped));
        syncing = false;
        if (fireCallback && onChange != null) {
            onChange.accept(clamped);
        }
    }

    public void setRangeAndValue(String newTitle, double newMin, double newMax, double val) {
        syncing = true;
        if (newTitle != null) titleLabel.setText(newTitle);
        this.min = newMin;
        this.max = newMax;
        slider.setMin(newMin);
        slider.setMax(newMax);
        double clamped = snap(Math.max(newMin, Math.min(newMax, val)));
        currentValue = clamped;
        slider.setValue(clamped);
        valueField.setText(formatValue(clamped));
        syncing = false;
    }

    public double getValue() {
        return currentValue;
    }
}
