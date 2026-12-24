package com.pixelart.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * キャンバス左端に配置するスリムな編集・レタッチツールバー。
 */
public class RetouchToolbarView extends VBox {

    public enum ToolMode {
        PAN("移動 / パン (V)"),
        MOVE_LAYER("レイヤー移動 (L)"),
        CROP("クロップ / 切り抜き (C)"),
        SELECT_RECT("矩形選択 (M)"),
        LASSO_SELECT("なげなわ選択"),
        MAGIC_WAND("マジックワンド自動選択 (W)"),
        COLOR_SELECT("色域選択"),
        PEN("ペン / ブラシ (B)"),
        ERASER("消しゴム (E)"),
        BUCKET("塗りつぶし (F)"),
        GRADIENT("グラデーション (G)"),
        EYEDROPPER("スポイト (I)"),
        SHAPE("図形描画 (U)"),
        TEXT("テキストスタンプ (T)");

        private final String label;
        ToolMode(String label) { this.label = label; }
        public String getLabel() { return label; }
    }

    private final Map<ToolMode, ToggleButton> toolButtons = new EnumMap<>(ToolMode.class);
    private final ToggleGroup toolGroup = new ToggleGroup();
    private final ColorPicker colorPicker;
    private final Button undoBtn;
    private final Button redoBtn;
    private boolean syncingTool = false;
    private boolean syncingColor = false;

    private Consumer<ToolMode> onToolChanged;
    private Consumer<Color> onColorChanged;
    private Runnable onUndo;
    private Runnable onRedo;

    public RetouchToolbarView() {
        setSpacing(4);
        setPadding(new Insets(8, 5, 8, 5));
        setAlignment(Pos.TOP_CENTER);
        getStyleClass().add("retouch-toolbar");

        addToolButton(toolGroup, ToolMode.PAN, Icons.HAND, "移動 / パン (V)\n※他のツール時も中・右ドラッグで移動可");
        addToolButton(toolGroup, ToolMode.CROP, Icons.CROP, "クロップ / 切り抜き (C)\nドラッグで枠指定 → Enterまたは確定で切抜き");
        addToolButton(toolGroup, ToolMode.SELECT_RECT, Icons.SELECT_RECT, "矩形選択 (M)\n選択後 Delete で透過削除");
        addToolButton(toolGroup, ToolMode.MAGIC_WAND, Icons.MAGIC_WAND, "マジックワンド (W)\n連結する近似色を選択 → Delete で背景透過");

        toolButtons.get(ToolMode.PAN).setSelected(true);

        Separator sep1 = new Separator();
        sep1.setMaxWidth(28);

        colorPicker = new ColorPicker(Color.web("#111118"));
        colorPicker.getStyleClass().add("compact-color-picker");
        colorPicker.setPrefSize(36, 30);
        colorPicker.setMaxWidth(36);
        colorPicker.setTooltip(new Tooltip("描画色を選択"));
        colorPicker.setOnAction(e -> {
            if (!syncingColor && onColorChanged != null) {
                onColorChanged.accept(colorPicker.getValue());
            }
        });

        Separator sep2 = new Separator();
        sep2.setMaxWidth(28);

        undoBtn = new Button();
        undoBtn.setGraphic(Icons.create(Icons.UNDO, 15));
        undoBtn.getStyleClass().add("retouch-action-btn");
        undoBtn.setTooltip(new Tooltip("元に戻す (Ctrl+Z)"));
        undoBtn.setDisable(true);
        undoBtn.setOnAction(e -> { if (onUndo != null) onUndo.run(); });

        redoBtn = new Button();
        redoBtn.setGraphic(Icons.create(Icons.REDO, 15));
        redoBtn.getStyleClass().add("retouch-action-btn");
        redoBtn.setTooltip(new Tooltip("やり直す (Ctrl+Y)"));
        redoBtn.setDisable(true);
        redoBtn.setOnAction(e -> { if (onRedo != null) onRedo.run(); });

        getChildren().addAll(
            toolButtons.get(ToolMode.PAN),
            toolButtons.get(ToolMode.CROP),
            toolButtons.get(ToolMode.SELECT_RECT),
            toolButtons.get(ToolMode.MAGIC_WAND),
            sep1,
            colorPicker,
            sep2,
            undoBtn,
            redoBtn
        );
    }

    private void addToolButton(ToggleGroup group, ToolMode mode, String iconPath, String tooltip) {
        ToggleButton btn = new ToggleButton();
        btn.setToggleGroup(group);
        btn.setGraphic(Icons.create(iconPath, 15));
        btn.getStyleClass().add("retouch-tool-btn");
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
    }

    public void syncSelectedTool(ToolMode mode) {
        syncingTool = true;
        ToggleButton btn = toolButtons.get(mode);
        if (btn != null) {
            btn.setSelected(true);
        } else {
            toolGroup.selectToggle(null);
        }
        syncingTool = false;
    }

    public void selectTool(ToolMode mode) {
        syncSelectedTool(mode);
        if (onToolChanged != null) {
            onToolChanged.accept(mode);
        }
    }

    public void setDrawColor(Color color) {
        if (color == null) return;
        syncingColor = true;
        colorPicker.setValue(color);
        syncingColor = false;
    }

    public Color getDrawColor() {
        return colorPicker.getValue();
    }

    public void updateUndoRedoState(boolean canUndo, boolean canRedo) {
        undoBtn.setDisable(!canUndo);
        redoBtn.setDisable(!canRedo);
    }

    public void setOnToolChanged(Consumer<ToolMode> c) { this.onToolChanged = c; }
    public void setOnColorChanged(Consumer<Color> c) { this.onColorChanged = c; }
    public void setOnUndo(Runnable r) { this.onUndo = r; }
    public void setOnRedo(Runnable r) { this.onRedo = r; }
}
