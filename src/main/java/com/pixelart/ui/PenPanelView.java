package com.pixelart.ui;

import com.pixelart.model.BrushSettings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 右インスペクター「ペン」タブ：描画系ツール（ペン / 消しゴム / 塗りつぶし / スポイト / 図形 / テキスト）
 * および描画色・ブラシ設定・図形設定をまとめたパネル。
 */
public class PenPanelView extends ScrollPane {

    private final BrushSettings brushSettings;
    private final Map<RetouchToolbarView.ToolMode, ToggleButton> toolButtons = new EnumMap<>(RetouchToolbarView.ToolMode.class);
    private final ToggleGroup toolGroup = new ToggleGroup();

    private final ColorPicker colorPicker;
    private final Label hexLabel;
    private final NumericSliderControl sizeCtrl;
    private final NumericSliderControl opacityCtrl;
    private final NumericSliderControl hardnessCtrl;
    private final ComboBox<BrushSettings.BrushType> typeCombo;
    private final ComboBox<BrushSettings.SymmetryMode> symCombo;
    private final Label hintLabel;

    private Consumer<RetouchToolbarView.ToolMode> onToolChanged;
    private Consumer<Color> onColorChanged;
    private Runnable onBrushSettingsChanged;
    private IntConsumer onShapeStrokeWidthChanged;
    private Consumer<String> onShapeTypeChanged;
    private Consumer<Boolean> onShapeFilledChanged;

    private boolean syncingTool = false;
    private boolean syncingColor = false;

    public PenPanelView(BrushSettings brushSettings) {
        this.brushSettings = brushSettings;
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        getStyleClass().add("inspector-scroll");

        VBox content = new VBox(11);
        content.setPadding(new Insets(11, 13, 16, 13));
        content.getStyleClass().add("inspector-content");

        // --- 1. 描画ツール ---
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
        addToolButton(grid, 2, 0, RetouchToolbarView.ToolMode.BUCKET, Icons.BUCKET, "塗りつぶし", "塗りつぶし (F)\n同色領域を一括塗りつぶし");
        addToolButton(grid, 0, 1, RetouchToolbarView.ToolMode.EYEDROPPER, Icons.EYEDROPPER, "スポイト", "スポイト (I)\nキャンバスから描画色を取得");
        addToolButton(grid, 1, 1, RetouchToolbarView.ToolMode.SHAPE, Icons.SHAPE, "図形", "図形ツール (U)\n直線 / 矩形 / 円を描画");
        addToolButton(grid, 2, 1, RetouchToolbarView.ToolMode.TEXT, Icons.TEXT, "文字", "テキスト挿入 (T)\nクリック位置にテキストレイヤーを追加");

        hintLabel = new Label("ツールを選択してキャンバス上で描画できます");
        hintLabel.getStyleClass().add("hint-label");
        hintLabel.setWrapText(true);
        toolCard.getChildren().addAll(grid, hintLabel);

        // --- 2. 描画色 ---
        VBox colorCard = createCard("描画色", null);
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

        // クイックカラーパレット（ワンクリック色切替）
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

        // --- 3. ブラシ設定 ---
        Button resetBrushBtn = new Button("リセット");
        resetBrushBtn.getStyleClass().add("mini-link-button");
        resetBrushBtn.setTooltip(new Tooltip("ブラシ設定を初期値に戻します"));
        VBox brushCard = createCard("ブラシ設定", resetBrushBtn);

        Label typeLbl = new Label("ブラシ形状");
        typeLbl.getStyleClass().add("field-label");
        typeCombo = new ComboBox<>();
        typeCombo.getItems().addAll(BrushSettings.BrushType.values());
        typeCombo.setValue(brushSettings.getBrushType());
        typeCombo.setMaxWidth(Double.MAX_VALUE);
        typeCombo.setOnAction(e -> {
            if (typeCombo.getValue() != null) {
                brushSettings.setBrushType(typeCombo.getValue());
                updateHardnessState();
                notifyBrushChanged();
            }
        });

        sizeCtrl = NumericSliderControl.forInt("太さ（[ / ] キーでも変更可）", 1, 64, brushSettings.getSize(), 4, "px", v -> {
            brushSettings.setSize((int) Math.round(v));
            notifyBrushChanged();
        });
        opacityCtrl = NumericSliderControl.forInt("不透明度", 1, 100, brushSettings.getOpacity(), 100, "%", v -> {
            brushSettings.setOpacity((int) Math.round(v));
            notifyBrushChanged();
        });
        hardnessCtrl = NumericSliderControl.forInt("硬さ（ソフトブラシ用）", 0, 100, brushSettings.getHardness(), 50, "%", v -> {
            brushSettings.setHardness((int) Math.round(v));
            notifyBrushChanged();
        });
        updateHardnessState();

        Label symLbl = new Label("対称描画（ミラー）");
        symLbl.getStyleClass().add("field-label");
        symCombo = new ComboBox<>();
        symCombo.getItems().addAll(BrushSettings.SymmetryMode.values());
        symCombo.setValue(brushSettings.getSymmetry());
        symCombo.setMaxWidth(Double.MAX_VALUE);
        symCombo.setTooltip(new Tooltip("左右・上下・4方向のミラー対称描画"));
        symCombo.setOnAction(e -> {
            if (symCombo.getValue() != null) {
                brushSettings.setSymmetry(symCombo.getValue());
                notifyBrushChanged();
            }
        });

        resetBrushBtn.setOnAction(e -> {
            brushSettings.setBrushType(BrushSettings.BrushType.HARD_ROUND);
            brushSettings.setSize(4);
            brushSettings.setOpacity(100);
            brushSettings.setHardness(50);
            brushSettings.setSymmetry(BrushSettings.SymmetryMode.NONE);
            typeCombo.setValue(brushSettings.getBrushType());
            sizeCtrl.setValue(4);
            opacityCtrl.setValue(100);
            hardnessCtrl.setValue(50);
            symCombo.setValue(brushSettings.getSymmetry());
            updateHardnessState();
            notifyBrushChanged();
        });

        brushCard.getChildren().addAll(typeLbl, typeCombo, sizeCtrl, opacityCtrl, hardnessCtrl, symLbl, symCombo);

        // --- 4. 図形設定 ---
        VBox shapeCard = createCard("図形設定", null);
        HBox shapeTypeRow = new HBox(8);
        shapeTypeRow.setAlignment(Pos.CENTER_LEFT);
        Label sLbl = new Label("種類:");
        sLbl.getStyleClass().add("field-label");
        sLbl.setMinWidth(Region.USE_PREF_SIZE);
        ComboBox<String> sCombo = new ComboBox<>();
        sCombo.getItems().addAll("矩形", "円・楕円", "直線");
        sCombo.setValue("矩形");
        sCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(sCombo, Priority.ALWAYS);
        sCombo.setOnAction(e -> {
            if (onShapeTypeChanged == null) return;
            String t = switch (sCombo.getValue()) {
                case "円・楕円" -> "OVAL";
                case "直線" -> "LINE";
                default -> "RECT";
            };
            onShapeTypeChanged.accept(t);
        });
        shapeTypeRow.getChildren().addAll(sLbl, sCombo);

        CheckBox fillCheck = new CheckBox("塗りつぶし");
        fillCheck.setOnAction(e -> {
            if (onShapeFilledChanged != null) onShapeFilledChanged.accept(fillCheck.isSelected());
        });

        NumericSliderControl swCtrl = NumericSliderControl.forInt("線幅", 1, 32, 4, 4, "px", v -> {
            if (onShapeStrokeWidthChanged != null) onShapeStrokeWidthChanged.accept((int) Math.round(v));
        });
        shapeCard.getChildren().addAll(shapeTypeRow, fillCheck, swCtrl);

        content.getChildren().addAll(toolCard, colorCard, brushCard, shapeCard);
        setContent(content);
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
        syncingTool = true;
        ToggleButton btn = toolButtons.get(mode);
        if (btn != null) {
            btn.setSelected(true);
        } else {
            toolGroup.selectToggle(null);
        }
        updateHint(mode);
        syncingTool = false;
    }

    private void updateHint(RetouchToolbarView.ToolMode mode) {
        String hint = switch (mode) {
            case PEN -> "ペン描画中：ドラッグで線を描きます（[ / ] で太さ変更）";
            case ERASER -> "消しゴム中：ドラッグで透明化します（[ / ] で太さ変更）";
            case BUCKET -> "塗りつぶし中：クリックした同色領域を一括で塗ります";
            case EYEDROPPER -> "スポイト中：クリックした位置の色を取得しペンに戻ります";
            case SHAPE -> "図形描画中：キャンバス上でドラッグして図形を作成します";
            case TEXT -> "テキスト挿入中：挿入したいキャンバス位置をクリックします";
            default -> "描画ツールを選ぶとキャンバス上でペイントできます";
        };
        hintLabel.setText(hint);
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

    public void setBrushSize(int newSize) {
        int clamped = Math.max(1, Math.min(64, newSize));
        brushSettings.setSize(clamped);
        sizeCtrl.setValue(clamped);
        notifyBrushChanged();
    }

    private void updateHardnessState() {
        boolean isSoft = (brushSettings.getBrushType() == BrushSettings.BrushType.SOFT_ROUND);
        hardnessCtrl.setDisable(!isSoft);
    }

    private void notifyBrushChanged() {
        if (onBrushSettingsChanged != null) onBrushSettingsChanged.run();
    }

    public void setOnToolChanged(Consumer<RetouchToolbarView.ToolMode> c) { this.onToolChanged = c; }
    public void setOnColorChanged(Consumer<Color> c) { this.onColorChanged = c; }
    public void setOnBrushSettingsChanged(Runnable r) { this.onBrushSettingsChanged = r; }
    public void setOnShapeStrokeWidthChanged(IntConsumer c) { this.onShapeStrokeWidthChanged = c; }
    public void setOnShapeTypeChanged(Consumer<String> c) { this.onShapeTypeChanged = c; }
    public void setOnShapeFilledChanged(Consumer<Boolean> c) { this.onShapeFilledChanged = c; }
}
