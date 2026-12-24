package com.pixelart.model;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * テキスト＆画像スタンプの一覧（最大12件＋ピン留め）をローカルへ永続保存・復元するストア。
 * 保存先: ~/.pixelartgenerator/stamps/
 */
public final class StampStore {

    private static final File STORE_DIR = new File(System.getProperty("user.home"), ".pixelartgenerator/stamps");
    private static final File META_FILE = new File(STORE_DIR, "stamps.properties");

    private StampStore() {}

    public static void saveAll(List<TextStamp> stamps) {
        if (stamps == null) return;
        try {
            if (!STORE_DIR.exists()) STORE_DIR.mkdirs();

            // 古いPNGを掃除
            File[] oldFiles = STORE_DIR.listFiles((d, name) -> name.endsWith(".png"));
            if (oldFiles != null) {
                for (File f : oldFiles) f.delete();
            }

            Properties props = new Properties();
            props.setProperty("count", String.valueOf(stamps.size()));

            for (int i = 0; i < stamps.size(); i++) {
                TextStamp s = stamps.get(i);
                String p = "s." + i + ".";
                props.setProperty(p + "text", s.getText());
                props.setProperty(p + "pixelMode", String.valueOf(s.isPixelMode()));
                props.setProperty(p + "fontFamily", s.getFontFamily() != null ? s.getFontFamily() : "MS Gothic");
                props.setProperty(p + "fontSize", String.valueOf(s.getFontSize()));
                props.setProperty(p + "bold", String.valueOf(s.isBold()));
                props.setProperty(p + "fillColor", colorToHex(s.getFillColor()));
                props.setProperty(p + "strokeColor", colorToHex(s.getStrokeColor()));
                props.setProperty(p + "strokeWidth", String.valueOf(s.getStrokeWidth()));
                props.setProperty(p + "dropShadow", String.valueOf(s.isDropShadow()));
                props.setProperty(p + "threshold", String.valueOf(s.getThreshold()));
                props.setProperty(p + "manuallyEdited", String.valueOf(s.isManuallyEdited()));
                props.setProperty(p + "pinned", String.valueOf(s.isPinned()));

                if (s.getImage() != null) {
                    File imgFile = new File(STORE_DIR, "stamp_" + i + ".png");
                    ImageIO.write(s.getImage(), "png", imgFile);
                }
            }

            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(META_FILE), StandardCharsets.UTF_8)) {
                props.store(w, "Pixel Art Generator Saved Stamps");
            }
        } catch (Exception ignored) {
            // 保存失敗時もアプリ動作は継続
        }
    }

    public static List<TextStamp> loadAll() {
        List<TextStamp> result = new ArrayList<>();
        if (!META_FILE.exists()) return result;

        try {
            Properties props = new Properties();
            try (InputStreamReader r = new InputStreamReader(new FileInputStream(META_FILE), StandardCharsets.UTF_8)) {
                props.load(r);
            }
            int count = parseInt(props.getProperty("count"), 0);
            for (int i = 0; i < count; i++) {
                File imgFile = new File(STORE_DIR, "stamp_" + i + ".png");
                if (!imgFile.exists()) continue;
                BufferedImage img = ImageIO.read(imgFile);
                if (img == null) continue;

                String p = "s." + i + ".";
                TextStamp s = new TextStamp(
                    props.getProperty(p + "text", ""),
                    Boolean.parseBoolean(props.getProperty(p + "pixelMode", "true")),
                    img,
                    props.getProperty(p + "fontFamily", "MS Gothic"),
                    parseInt(props.getProperty(p + "fontSize"), 16),
                    Boolean.parseBoolean(props.getProperty(p + "bold", "true")),
                    hexToColor(props.getProperty(p + "fillColor"), Color.WHITE),
                    hexToColor(props.getProperty(p + "strokeColor"), Color.BLACK),
                    parseInt(props.getProperty(p + "strokeWidth"), 1),
                    Boolean.parseBoolean(props.getProperty(p + "dropShadow", "false")),
                    parseInt(props.getProperty(p + "threshold"), 120),
                    Boolean.parseBoolean(props.getProperty(p + "manuallyEdited", "true"))
                );
                s.setPinned(Boolean.parseBoolean(props.getProperty(p + "pinned", "false")));
                result.add(s);
            }
        } catch (Exception ignored) {}
        return result;
    }

    private static String colorToHex(Color c) {
        if (c == null) return "FFFFFFFF";
        return String.format("%02X%02X%02X%02X", c.getAlpha(), c.getRed(), c.getGreen(), c.getBlue());
    }

    private static Color hexToColor(String hex, Color def) {
        if (hex == null || hex.length() < 6) return def;
        try {
            long val = Long.parseLong(hex.trim(), 16);
            if (hex.length() == 8) {
                return new Color((int) ((val >> 16) & 0xFF), (int) ((val >> 8) & 0xFF), (int) (val & 0xFF), (int) ((val >> 24) & 0xFF));
            }
            return new Color((int) ((val >> 16) & 0xFF), (int) ((val >> 8) & 0xFF), (int) (val & 0xFF));
        } catch (Exception e) {
            return def;
        }
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }
}
