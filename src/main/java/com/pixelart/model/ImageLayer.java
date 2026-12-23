package com.pixelart.model;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * マルチレイヤーシステムにおける1枚のレイヤー。
 */
public class ImageLayer {

    public enum BlendMode {
        NORMAL("通常"),
        MULTIPLY("乗算"),
        SCREEN("スクリーン"),
        OVERLAY("オーバーレイ"),
        HARD_LIGHT("ハードライト"),
        ADD("加算"),
        DIFFERENCE("差の絶対値"),
        LIGHTEN("比較 (明)"),
        DARKEN("比較 (暗)");

        private final String displayName;
        BlendMode(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum AnimRole {
        FRAME("アニメ枠 (順再生)"),
        BASE("背景固定 (常に下)"),
        OVERLAY("前景固定 (常に上)");

        private final String displayName;
        AnimRole(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum DelayMode {
        DEFAULT("基本"),
        MULTIPLIER("×倍"),
        FIXED_MS("ms指定");

        private final String displayName;
        DelayMode(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    private String name;
    private BufferedImage image;
    private boolean visible = true;
    private boolean locked = false;
    private double opacity = 1.0; // 0.0 ～ 1.0
    private BlendMode blendMode = BlendMode.NORMAL;
    private AnimRole animRole = AnimRole.FRAME;
    private DelayMode delayMode = DelayMode.DEFAULT;
    private int delayMultiplier = 2; // 1 ～ 20
    private int delayFixedMs = 500;  // 20 ～ 10000
    private boolean pixelateEnabled = true;
    private PixelConfig pixelConfig = new PixelConfig();
    private transient Image cachedThumbnail;
    private transient BufferedImage cachedPixelated;
    private transient boolean pixelDirty = true;

    public ImageLayer(String name, BufferedImage image) {
        this.name = name;
        this.image = ensureIntArgb(image);
    }

    public ImageLayer deepCopy() {
        ImageLayer copy = new ImageLayer(this.name, copyImage(this.image));
        copy.visible = this.visible;
        copy.locked = this.locked;
        copy.opacity = this.opacity;
        copy.blendMode = this.blendMode;
        copy.animRole = this.animRole;
        copy.delayMode = this.delayMode;
        copy.delayMultiplier = this.delayMultiplier;
        copy.delayFixedMs = this.delayFixedMs;
        copy.pixelateEnabled = this.pixelateEnabled;
        copy.pixelConfig = this.pixelConfig != null ? this.pixelConfig.copy() : new PixelConfig();
        return copy;
    }

    public static BufferedImage ensureIntArgb(BufferedImage src) {
        if (src == null) return null;
        if (src.getType() == BufferedImage.TYPE_INT_ARGB) return src;
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    public static BufferedImage copyImage(BufferedImage src) {
        if (src == null) return null;
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public BufferedImage getImage() { return image; }
    public void setImage(BufferedImage image) {
        this.image = ensureIntArgb(image);
        this.cachedThumbnail = null;
        this.cachedPixelated = null;
        this.pixelDirty = true;
    }

    public void invalidateThumbnail() {
        this.cachedThumbnail = null;
        this.cachedPixelated = null;
        this.pixelDirty = true;
    }

    public boolean isPixelateEnabled() { return pixelateEnabled; }
    public void setPixelateEnabled(boolean pixelateEnabled) {
        if (this.pixelateEnabled != pixelateEnabled) {
            this.pixelateEnabled = pixelateEnabled;
            this.pixelDirty = true;
        }
    }

    public PixelConfig getPixelConfig() {
        if (pixelConfig == null) pixelConfig = new PixelConfig();
        return pixelConfig;
    }

    public void setPixelConfig(PixelConfig config) {
        this.pixelConfig = (config != null) ? config.copy() : new PixelConfig();
        this.cachedPixelated = null;
        this.pixelDirty = true;
    }

    public void invalidatePixelCache() {
        this.cachedPixelated = null;
        this.pixelDirty = true;
    }

    public boolean isPixelDirty() { return pixelDirty || cachedPixelated == null; }

    public BufferedImage getCachedPixelated() { return cachedPixelated; }
    public void setCachedPixelated(BufferedImage img) {
        this.cachedPixelated = img;
        this.pixelDirty = false;
    }

    public String getPixelBadgeText() {
        if (!pixelateEnabled) return "生画像";
        PixelConfig c = getPixelConfig();
        return switch (c.getResolutionMode()) {
            case FIXED_WIDTH -> "PX W" + c.getTargetWidth();
            case FIXED_HEIGHT -> "PX H" + c.getTargetHeight();
            default -> "PX " + c.getBlockSize();
        };
    }

    /**
     * レイヤー一覧表示用の軽量サムネイル(最大32x32)をキャッシュ付きで返します。
     */
    public Image getThumbnailFx() {
        if (cachedThumbnail != null) return cachedThumbnail;
        if (image == null) return null;

        int maxDim = 32;
        int sw = image.getWidth();
        int sh = image.getHeight();
        double ratio = Math.min((double) maxDim / sw, (double) maxDim / sh);
        int tw = Math.max(1, (int) Math.round(sw * ratio));
        int th = Math.max(1, (int) Math.round(sh * ratio));

        BufferedImage thumb = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = thumb.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
            (sw <= 64 && sh <= 64) ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, tw, th, null);
        g.dispose();

        cachedThumbnail = SwingFXUtils.toFXImage(thumb, null);
        return cachedThumbnail;
    }

    public boolean isVisible() { return visible; }
    public void setVisible(boolean visible) { this.visible = visible; }

    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }

    public double getOpacity() { return opacity; }
    public void setOpacity(double opacity) { this.opacity = Math.max(0.0, Math.min(1.0, opacity)); }

    public BlendMode getBlendMode() { return blendMode; }
    public void setBlendMode(BlendMode blendMode) { this.blendMode = blendMode != null ? blendMode : BlendMode.NORMAL; }

    public AnimRole getAnimRole() { return animRole; }
    public void setAnimRole(AnimRole animRole) { this.animRole = animRole != null ? animRole : AnimRole.FRAME; }

    public DelayMode getDelayMode() { return delayMode; }
    public void setDelayMode(DelayMode delayMode) { this.delayMode = delayMode != null ? delayMode : DelayMode.DEFAULT; }

    public int getDelayMultiplier() { return delayMultiplier; }
    public void setDelayMultiplier(int mult) { this.delayMultiplier = Math.max(1, Math.min(20, mult)); }

    public int getDelayFixedMs() { return delayFixedMs; }
    public void setDelayFixedMs(int ms) { this.delayFixedMs = Math.max(20, Math.min(10000, ms)); }

    public int computeDelayMs(int baseDelayMs) {
        int base = Math.max(20, baseDelayMs);
        return switch (delayMode) {
            case MULTIPLIER -> Math.min(10000, base * delayMultiplier);
            case FIXED_MS -> delayFixedMs;
            default -> base;
        };
    }

    @Override
    public String toString() {
        return name;
    }
}
