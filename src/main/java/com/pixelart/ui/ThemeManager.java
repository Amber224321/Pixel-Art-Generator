package com.pixelart.ui;

import javafx.scene.Scene;

import java.net.URL;

public class ThemeManager {
    private static final String BASE_CSS = "/css/base.css";
    private static final String SHARP_CSS = "/css/sharp.css";

    public enum Theme {
        // 角丸テーマ (Rounded)
        MODERN_DARK("モダンダーク", "/css/dark.css", false),
        MODERN_LIGHT("モダンライト", "/css/light.css", false),
        SNES_SUPER("スーパーファミコン", "/css/snes.css", false),
        PICO8_FANTASY("PICO-8 レトロ", "/css/pico8.css", false),

        // 角あり・直角テーマ (Sharp / Square)
        GAME_BOY("ゲームボーイ", "/css/gameboy.css", true),
        NES_FAMICOM("ファミコン (FC/NES)", "/css/nes.css", true),
        PC98_GREEN("PC-98 ターミナル", "/css/pc98.css", true),
        AMBER_CRT("アンバー CRT", "/css/amber_crt.css", true),
        WIN95_CLASSIC("Windows 95", "/css/win95.css", true),
        CYBERPUNK("サイバーパンク", "/css/cyberpunk.css", true);

        private final String displayName;
        private final String cssPath;
        private final boolean sharpCorners;

        Theme(String displayName, String cssPath, boolean sharpCorners) {
            this.displayName = displayName;
            this.cssPath = cssPath;
            this.sharpCorners = sharpCorners;
        }

        public String getDisplayName() { return displayName; }
        public String getCssPath() { return cssPath; }
        public boolean isSharpCorners() { return sharpCorners; }

        @Override
        public String toString() { return displayName; }
    }

    private Theme currentTheme = Theme.MODERN_DARK;

    public void applyTheme(Scene scene, Theme theme) {
        if (scene == null || theme == null) return;
        this.currentTheme = theme;

        scene.getStylesheets().clear();
        addStylesheet(scene, BASE_CSS);
        if (theme.isSharpCorners()) {
            addStylesheet(scene, SHARP_CSS);
        }
        addStylesheet(scene, theme.getCssPath());
    }

    private void addStylesheet(Scene scene, String path) {
        try {
            URL url = getClass().getResource(path);
            if (url != null) {
                scene.getStylesheets().add(url.toExternalForm());
            } else {
                System.err.println("CSSファイルが見つかりません: " + path);
            }
        } catch (Exception e) {
            System.err.println("CSSの読み込みに失敗しました: " + path + " - " + e.getMessage());
        }
    }

    public Theme getCurrentTheme() {
        return currentTheme;
    }
}
