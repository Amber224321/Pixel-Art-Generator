package com.pixelart.ui;

import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

public class MenuBarView extends MenuBar {

    public interface FileActionListener {
        void onOpenFileRequest();

        void onOpenProject();

        void onSaveProject();

        void onExportOriginalSize();

        void onExportScaledSize(int scaleFactor);

        void onExportFormat(String format);

        void onOpenBatchConvert();

        void onOpenSpriteSheet();

        void onOpenGifExport();
    }

    public interface EditActionListener {
        void onUndo();

        void onRedo();

        void onPasteFromClipboard();

        void onCopyToClipboard();

        void onDeleteSelection();

        void onInvertSelection();

        void onClearSelection();

        void onOpenResizeDialog();

        void onClearRetouch();
    }

    public interface ViewActionListener {
        void onFitToScreen();

        void onToggleAutoFit(boolean enabled);

        void onResetZoom();

        void onZoomIn();

        void onZoomOut();

        void onToggleGrid(boolean show);

        void onChangeDisplayMode(CanvasView.DisplayMode mode);
    }

    private FileActionListener fileListener;
    private EditActionListener editListener;
    private ViewActionListener viewListener;
    private Consumer<ThemeManager.Theme> themeChangeListener;

    private final MenuItem undoItem;
    private final MenuItem redoItem;
    private final CheckMenuItem gridMenuItem;
    private final CheckMenuItem autoFitMenuItem;
    private final Map<ThemeManager.Theme, RadioMenuItem> themeMenuItems = new EnumMap<>(ThemeManager.Theme.class);
    private final Map<CanvasView.DisplayMode, RadioMenuItem> modeMenuItems = new EnumMap<>(
            CanvasView.DisplayMode.class);

    public MenuBarView(Stage primaryStage) {
        // --- ファイルメニュー ---
        Menu fileMenu = new Menu("ファイル");

        MenuItem openItem = new MenuItem("画像を開く...");
        openItem.setAccelerator(new KeyCodeCombination(KeyCode.O, KeyCombination.CONTROL_DOWN));
        openItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onOpenFileRequest();
        });

        MenuItem openProjItem = new MenuItem("プロジェクトを開く (.pag)...");
        openProjItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onOpenProject();
        });

        MenuItem saveProjItem = new MenuItem("プロジェクトを保存 (.pag)...");
        saveProjItem.setAccelerator(
                new KeyCodeCombination(KeyCode.P, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN));
        saveProjItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onSaveProject();
        });

        MenuItem export1x = new MenuItem("PNG で保存 (1:1 原寸)");
        export1x.setAccelerator(new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN));
        export1x.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportOriginalSize();
        });

        Menu exportMenu = new Menu("形式・倍率を選んでエクスポート");
        MenuItem export4x = new MenuItem("PNG 4倍 拡大保存 (4x)");
        export4x.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportScaledSize(4);
        });
        MenuItem export8x = new MenuItem("PNG 8倍 拡大保存 (8x)");
        export8x.setAccelerator(
                new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN));
        export8x.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportScaledSize(8);
        });
        MenuItem export16x = new MenuItem("PNG 16倍 拡大保存 (16x)");
        export16x.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportScaledSize(16);
        });
        MenuItem export32x = new MenuItem("PNG 32倍 拡大保存 (32x)");
        export32x.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportScaledSize(32);
        });
        MenuItem exportJpg = new MenuItem("JPEG で保存 (.jpg)");
        exportJpg.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportFormat("JPG");
        });
        MenuItem exportBmp = new MenuItem("BMP で保存 (.bmp)");
        exportBmp.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportFormat("BMP");
        });
        MenuItem exportIco = new MenuItem("Windows アイコン (.ico)");
        exportIco.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onExportFormat("ICO");
        });
        exportMenu.getItems().addAll(export4x, export8x, export16x, export32x, new SeparatorMenuItem(), exportJpg,
                exportBmp, exportIco);

        MenuItem batchItem = new MenuItem("バッチ一括変換...");
        batchItem.setAccelerator(
                new KeyCodeCombination(KeyCode.B, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN));
        batchItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onOpenBatchConvert();
        });

        MenuItem spriteItem = new MenuItem("スプライトシート 分割・結合...");
        spriteItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onOpenSpriteSheet();
        });

        MenuItem gifItem = new MenuItem("GIF アニメーション書き出し...");
        gifItem.setAccelerator(
                new KeyCodeCombination(KeyCode.G, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN));
        gifItem.setOnAction(e -> {
            if (fileListener != null)
                fileListener.onOpenGifExport();
        });

        MenuItem exitItem = new MenuItem("終了");
        exitItem.setAccelerator(new KeyCodeCombination(KeyCode.Q, KeyCombination.CONTROL_DOWN));
        exitItem.setOnAction(e -> primaryStage.close());

        fileMenu.getItems().addAll(
                openItem, openProjItem, saveProjItem,
                new SeparatorMenuItem(),
                export1x, exportMenu,
                new SeparatorMenuItem(),
                batchItem, spriteItem, gifItem,
                new SeparatorMenuItem(),
                exitItem);

        // --- 編集メニュー ---
        Menu editMenu = new Menu("編集");

        undoItem = new MenuItem("元に戻す");
        undoItem.setAccelerator(new KeyCodeCombination(KeyCode.Z, KeyCombination.CONTROL_DOWN));
        undoItem.setDisable(true);
        undoItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onUndo();
        });

        redoItem = new MenuItem("やり直す");
        redoItem.setAccelerator(new KeyCodeCombination(KeyCode.Y, KeyCombination.CONTROL_DOWN));
        redoItem.setDisable(true);
        redoItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onRedo();
        });

        MenuItem pasteItem = new MenuItem("クリップボードから画像を貼付");
        pasteItem.setAccelerator(new KeyCodeCombination(KeyCode.V, KeyCombination.CONTROL_DOWN));
        pasteItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onPasteFromClipboard();
        });

        MenuItem copyItem = new MenuItem("画像をクリップボードにコピー");
        copyItem.setAccelerator(new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_DOWN));
        copyItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onCopyToClipboard();
        });

        MenuItem delSelItem = new MenuItem("選択範囲を透過削除");
        delSelItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onDeleteSelection();
        });

        MenuItem invSelItem = new MenuItem("選択範囲を反転");
        invSelItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onInvertSelection();
        });

        MenuItem clrSelItem = new MenuItem("選択解除");
        clrSelItem.setAccelerator(new KeyCodeCombination(KeyCode.D, KeyCombination.CONTROL_DOWN));
        clrSelItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onClearSelection();
        });

        MenuItem resizeItem = new MenuItem("画像リサイズ / キャンバス拡張...");
        resizeItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onOpenResizeDialog();
        });

        MenuItem clearRetouchItem = new MenuItem("ドット絵レタッチをすべて消去");
        clearRetouchItem.setOnAction(e -> {
            if (editListener != null)
                editListener.onClearRetouch();
        });

        editMenu.getItems().addAll(
                undoItem, redoItem,
                new SeparatorMenuItem(),
                pasteItem, copyItem,
                new SeparatorMenuItem(),
                delSelItem, invSelItem, clrSelItem,
                new SeparatorMenuItem(),
                resizeItem, clearRetouchItem);

        // --- 表示メニュー ---
        Menu viewMenu = new Menu("表示");

        ToggleGroup modeGroup = new ToggleGroup();
        RadioMenuItem modePixel = createModeMenuItem("結果を表示", CanvasView.DisplayMode.PIXEL, modeGroup, KeyCode.DIGIT1);
        RadioMenuItem modeSplit = createModeMenuItem("左右スプリット比較", CanvasView.DisplayMode.SPLIT, modeGroup,
                KeyCode.DIGIT2);
        RadioMenuItem modeOriginal = createModeMenuItem("元画像を表示", CanvasView.DisplayMode.ORIGINAL, modeGroup,
                KeyCode.DIGIT3);
        modePixel.setSelected(true);

        gridMenuItem = new CheckMenuItem("ピクセルグリッドを表示");
        gridMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.G, KeyCombination.CONTROL_DOWN));
        gridMenuItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onToggleGrid(gridMenuItem.isSelected());
        });

        MenuItem fitItem = new MenuItem("画面にフィット");
        fitItem.setAccelerator(new KeyCodeCombination(KeyCode.DIGIT0, KeyCombination.CONTROL_DOWN));
        fitItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onFitToScreen();
        });

        autoFitMenuItem = new CheckMenuItem("常に画面にフィット (自動)");
        autoFitMenuItem.setAccelerator(new KeyCodeCombination(KeyCode.DIGIT0, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN));
        autoFitMenuItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onToggleAutoFit(autoFitMenuItem.isSelected());
        });

        MenuItem resetZoomItem = new MenuItem("100% 原寸表示");
        resetZoomItem.setAccelerator(new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN));
        resetZoomItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onResetZoom();
        });

        MenuItem zoomInItem = new MenuItem("拡大");
        zoomInItem.setAccelerator(new KeyCodeCombination(KeyCode.PLUS, KeyCombination.CONTROL_DOWN));
        zoomInItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onZoomIn();
        });

        MenuItem zoomOutItem = new MenuItem("縮小");
        zoomOutItem.setAccelerator(new KeyCodeCombination(KeyCode.MINUS, KeyCombination.CONTROL_DOWN));
        zoomOutItem.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onZoomOut();
        });

        viewMenu.getItems().addAll(
                modePixel, modeSplit, modeOriginal,
                new SeparatorMenuItem(),
                gridMenuItem,
                new SeparatorMenuItem(),
                fitItem, autoFitMenuItem, resetZoomItem, zoomInItem, zoomOutItem);

        // --- テーマメニュー ---
        Menu themeMenu = new Menu("テーマ");
        ToggleGroup themeGroup = new ToggleGroup();

        for (ThemeManager.Theme theme : ThemeManager.Theme.values()) {
            RadioMenuItem item = new RadioMenuItem(theme.getDisplayName());
            item.setToggleGroup(themeGroup);
            if (theme == ThemeManager.Theme.MODERN_DARK)
                item.setSelected(true);
            item.setOnAction(e -> {
                if (themeChangeListener != null)
                    themeChangeListener.accept(theme);
            });
            themeMenuItems.put(theme, item);
            themeMenu.getItems().add(item);
        }

        // --- ヘルプメニュー ---
        Menu helpMenu = new Menu("ヘルプ");
        MenuItem aboutItem = new MenuItem("バージョン情報・ショートカット");
        aboutItem.setOnAction(e -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("バージョン情報");
            alert.setHeaderText("Pixel Art Studio — 画像編集 & ドット絵スタジオ v3.0");
            alert.setContentText(
                    "オフライン動作のハイブリッド画像編集＆ドット絵変換スタジオ\n\n" +
                            "ツールショートカット:\n" +
                            "・V: パン  /  C: クロップ  /  M: 矩形選択  /  W: マジックワンド\n" +
                            "・B: ペン・ブラシ  /  E: 消しゴム  /  F: 塗りつぶし  /  I: スポイト\n" +
                            "・U: 図形  /  T: テキスト挿入\n\n" +
                            "操作ショートカット:\n" +
                            "・Enter: クロップ確定  /  Delete: 選択範囲を透過削除  /  Esc: 選択解除\n" +
                            "・Ctrl+O: 開く  /  Ctrl+S: 保存  /  Ctrl+V: 貼付  /  Ctrl+C: コピー\n" +
                            "・Ctrl+Z / Ctrl+Y: 元に戻す・やり直す  /  Ctrl+G: グリッド");
            alert.showAndWait();
        });
        helpMenu.getItems().add(aboutItem);

        getMenus().addAll(fileMenu, editMenu, viewMenu, themeMenu, helpMenu);
    }

    private RadioMenuItem createModeMenuItem(String label, CanvasView.DisplayMode mode, ToggleGroup group,
            KeyCode shortcut) {
        RadioMenuItem item = new RadioMenuItem(label);
        item.setToggleGroup(group);
        item.setAccelerator(new KeyCodeCombination(shortcut, KeyCombination.ALT_DOWN));
        item.setOnAction(e -> {
            if (viewListener != null)
                viewListener.onChangeDisplayMode(mode);
        });
        modeMenuItems.put(mode, item);
        return item;
    }

    public void updateUndoRedoState(boolean canUndo, boolean canRedo) {
        undoItem.setDisable(!canUndo);
        redoItem.setDisable(!canRedo);
    }

    public void setSelectedTheme(ThemeManager.Theme theme) {
        RadioMenuItem item = themeMenuItems.get(theme);
        if (item != null)
            item.setSelected(true);
    }

    public void setSelectedDisplayMode(CanvasView.DisplayMode mode) {
        RadioMenuItem item = modeMenuItems.get(mode);
        if (item != null)
            item.setSelected(true);
    }

    public void setGridSelected(boolean selected) {
        gridMenuItem.setSelected(selected);
    }

    public void setAutoFitSelected(boolean selected) {
        autoFitMenuItem.setSelected(selected);
    }

    public void setFileActionListener(FileActionListener listener) {
        this.fileListener = listener;
    }

    public void setEditActionListener(EditActionListener listener) {
        this.editListener = listener;
    }

    public void setViewActionListener(ViewActionListener listener) {
        this.viewListener = listener;
    }

    public void setThemeChangeListener(Consumer<ThemeManager.Theme> listener) {
        this.themeChangeListener = listener;
    }
}
