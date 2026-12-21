package com.pixelart.model;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.UUID;

/**
 * テキストスタンプ1件分のデータモデル。
 * ドット文字スタンプ（ピクセル編集済み画像）と通常テキスト（非ピクセル）の両方を保持します。
 */
public class TextStamp {

    private final String id;
    private String text;
    private boolean pixelMode; // true=ドット文字スタンプ, false=通常テキスト（非ピクセル）
    private BufferedImage image; // 透過背景のスタンプ本体画像
    private Image fxImageCache;

    // 再編集用に元パラメータも保持
    private String fontFamily;
    private int fontSize;
    private boolean bold;
    private Color fillColor;
    private Color strokeColor;
    private int strokeWidth;
    private boolean dropShadow;
    private int threshold; // ドット化二値化しきい値 (1..254)
    private boolean manuallyEdited;
    private boolean pinned;

    public TextStamp(String text, boolean pixelMode, BufferedImage image,
                     String fontFamily, int fontSize, boolean bold,
                     Color fillColor, Color strokeColor, int strokeWidth,
                     boolean dropShadow, int threshold, boolean manuallyEdited) {
        this.id = UUID.randomUUID().toString();
        this.text = text != null ? text : "";
        this.pixelMode = pixelMode;
        this.image = copyImage(image);
        this.fontFamily = fontFamily;
        this.fontSize = fontSize;
        this.bold = bold;
        this.fillColor = fillColor;
        this.strokeColor = strokeColor;
        this.strokeWidth = strokeWidth;
        this.dropShadow = dropShadow;
        this.threshold = threshold;
        this.manuallyEdited = manuallyEdited;
        this.pinned = false;
    }

    public static BufferedImage copyImage(BufferedImage src) {
        if (src == null) return null;
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    public String getId() { return id; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text != null ? text : ""; }

    public String getDisplayLabel() {
        String s = text.replace("\n", " ").trim();
        if (s.isEmpty()) return "(無題スタンプ)";
        return s.length() > 12 ? s.substring(0, 12) + "..." : s;
    }

    public boolean isPixelMode() { return pixelMode; }
    public void setPixelMode(boolean pixelMode) { this.pixelMode = pixelMode; }

    public BufferedImage getImage() { return image; }
    public void setImage(BufferedImage image) {
        this.image = copyImage(image);
        this.fxImageCache = null;
    }

    public Image getFxImage() {
        if (fxImageCache == null && image != null) {
            fxImageCache = SwingFXUtils.toFXImage(image, null);
        }
        return fxImageCache;
    }

    public String getFontFamily() { return fontFamily; }
    public void setFontFamily(String fontFamily) { this.fontFamily = fontFamily; }

    public int getFontSize() { return fontSize; }
    public void setFontSize(int fontSize) { this.fontSize = fontSize; }

    public boolean isBold() { return bold; }
    public void setBold(boolean bold) { this.bold = bold; }

    public Color getFillColor() { return fillColor; }
    public void setFillColor(Color fillColor) { this.fillColor = fillColor; }

    public Color getStrokeColor() { return strokeColor; }
    public void setStrokeColor(Color strokeColor) { this.strokeColor = strokeColor; }

    public int getStrokeWidth() { return strokeWidth; }
    public void setStrokeWidth(int strokeWidth) { this.strokeWidth = strokeWidth; }

    public boolean isDropShadow() { return dropShadow; }
    public void setDropShadow(boolean dropShadow) { this.dropShadow = dropShadow; }

    public int getThreshold() { return threshold; }
    public void setThreshold(int threshold) { this.threshold = threshold; }

    public boolean isManuallyEdited() { return manuallyEdited; }
    public void setManuallyEdited(boolean manuallyEdited) { this.manuallyEdited = manuallyEdited; }

    public boolean isPinned() { return pinned; }
    public void setPinned(boolean pinned) { this.pinned = pinned; }
}
