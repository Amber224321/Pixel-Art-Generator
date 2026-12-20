package com.pixelart.model;

/**
 * 元画像（Pixel化前）に対する非破壊の画像編集・色調補正・フィルター設定。
 * すべての初期値が「処理なし」になっており、変更された項目だけ高速に適用されます。
 */
public class ImageEditConfig {

    public enum ColorEffect {
        NONE("なし"),
        GRAYSCALE("モノクロ"),
        SEPIA("セピア"),
        INVERT("色反転");

        private final String label;
        ColorEffect(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    // Pixel化 ON / OFF（ハイブリッド切替）
    private boolean pixelateEnabled = true;

    // 変形（回転・反転・傾き）
    private int rotation90 = 0;         // 0, 90, 180, 270
    private double fineAngle = 0.0;     // -45.0 ～ +45.0 (傾き補正)
    private boolean flipHorizontal = false;
    private boolean flipVertical = false;

    // 色調補正
    private double exposure = 0.0;      // -100 ～ +100
    private double gamma = 1.0;         // 0.2 ～ 3.0
    private double shadows = 0.0;       // -100 ～ +100
    private double highlights = 0.0;    // -100 ～ +100
    private double hueShift = 0.0;      // -180 ～ +180
    private double temperature = 0.0;   // -100 ～ +100
    private double tint = 0.0;          // -100 ～ +100
    private int posterizeLevels = 0;    // 0 = OFF, 2 ～ 32
    private ColorEffect colorEffect = ColorEffect.NONE;

    // フィルター
    private double denoiseStrength = 0.0;    // 0 ～ 100 (エッジ保持平滑化)
    private double sharpenStrength = 0.0;    // 0 ～ 100 (アンシャープマスク)
    private double gaussianBlur = 0.0;       // 0 ～ 12 (px)
    private double vignetteStrength = 0.0;   // 0 ～ 100
    private double chromaticAberration = 0.0;// 0 ～ 10 (px)
    private double scanlineStrength = 0.0;   // 0 ～ 100

    public ImageEditConfig() {}

    public ImageEditConfig copy() {
        ImageEditConfig c = new ImageEditConfig();
        c.pixelateEnabled = this.pixelateEnabled;
        c.rotation90 = this.rotation90;
        c.fineAngle = this.fineAngle;
        c.flipHorizontal = this.flipHorizontal;
        c.flipVertical = this.flipVertical;
        c.exposure = this.exposure;
        c.gamma = this.gamma;
        c.shadows = this.shadows;
        c.highlights = this.highlights;
        c.hueShift = this.hueShift;
        c.temperature = this.temperature;
        c.tint = this.tint;
        c.posterizeLevels = this.posterizeLevels;
        c.colorEffect = this.colorEffect;
        c.denoiseStrength = this.denoiseStrength;
        c.sharpenStrength = this.sharpenStrength;
        c.gaussianBlur = this.gaussianBlur;
        c.vignetteStrength = this.vignetteStrength;
        c.chromaticAberration = this.chromaticAberration;
        c.scanlineStrength = this.scanlineStrength;
        return c;
    }

    public void copyFrom(ImageEditConfig o) {
        if (o == null) return;
        this.pixelateEnabled = o.pixelateEnabled;
        this.rotation90 = o.rotation90;
        this.fineAngle = o.fineAngle;
        this.flipHorizontal = o.flipHorizontal;
        this.flipVertical = o.flipVertical;
        this.exposure = o.exposure;
        this.gamma = o.gamma;
        this.shadows = o.shadows;
        this.highlights = o.highlights;
        this.hueShift = o.hueShift;
        this.temperature = o.temperature;
        this.tint = o.tint;
        this.posterizeLevels = o.posterizeLevels;
        this.colorEffect = o.colorEffect;
        this.denoiseStrength = o.denoiseStrength;
        this.sharpenStrength = o.sharpenStrength;
        this.gaussianBlur = o.gaussianBlur;
        this.vignetteStrength = o.vignetteStrength;
        this.chromaticAberration = o.chromaticAberration;
        this.scanlineStrength = o.scanlineStrength;
    }

    public boolean hasGeometryTransform() {
        return rotation90 != 0 || Math.abs(fineAngle) > 0.05 || flipHorizontal || flipVertical;
    }

    public boolean hasColorAdjustments() {
        return Math.abs(exposure) > 0.05 || Math.abs(gamma - 1.0) > 0.01
            || Math.abs(shadows) > 0.05 || Math.abs(highlights) > 0.05
            || Math.abs(hueShift) > 0.05 || Math.abs(temperature) > 0.05
            || Math.abs(tint) > 0.05 || posterizeLevels >= 2
            || colorEffect != ColorEffect.NONE;
    }

    public boolean hasFilters() {
        return denoiseStrength > 0.5 || sharpenStrength > 0.5 || gaussianBlur > 0.1
            || vignetteStrength > 0.5 || chromaticAberration > 0.1 || scanlineStrength > 0.5;
    }

    // Getters & Setters
    public boolean isPixelateEnabled() { return pixelateEnabled; }
    public void setPixelateEnabled(boolean v) { this.pixelateEnabled = v; }

    public int getRotation90() { return rotation90; }
    public void setRotation90(int deg) { this.rotation90 = ((deg % 360) + 360) % 360; }

    public double getFineAngle() { return fineAngle; }
    public void setFineAngle(double deg) { this.fineAngle = Math.max(-45.0, Math.min(45.0, deg)); }

    public boolean isFlipHorizontal() { return flipHorizontal; }
    public void setFlipHorizontal(boolean v) { this.flipHorizontal = v; }

    public boolean isFlipVertical() { return flipVertical; }
    public void setFlipVertical(boolean v) { this.flipVertical = v; }

    public double getExposure() { return exposure; }
    public void setExposure(double v) { this.exposure = Math.max(-100.0, Math.min(100.0, v)); }

    public double getGamma() { return gamma; }
    public void setGamma(double v) { this.gamma = Math.max(0.2, Math.min(3.0, v)); }

    public double getShadows() { return shadows; }
    public void setShadows(double v) { this.shadows = Math.max(-100.0, Math.min(100.0, v)); }

    public double getHighlights() { return highlights; }
    public void setHighlights(double v) { this.highlights = Math.max(-100.0, Math.min(100.0, v)); }

    public double getHueShift() { return hueShift; }
    public void setHueShift(double v) { this.hueShift = Math.max(-180.0, Math.min(180.0, v)); }

    public double getTemperature() { return temperature; }
    public void setTemperature(double v) { this.temperature = Math.max(-100.0, Math.min(100.0, v)); }

    public double getTint() { return tint; }
    public void setTint(double v) { this.tint = Math.max(-100.0, Math.min(100.0, v)); }

    public int getPosterizeLevels() { return posterizeLevels; }
    public void setPosterizeLevels(int v) { this.posterizeLevels = (v < 2) ? 0 : Math.min(32, v); }

    public ColorEffect getColorEffect() { return colorEffect; }
    public void setColorEffect(ColorEffect v) { this.colorEffect = v != null ? v : ColorEffect.NONE; }

    public double getDenoiseStrength() { return denoiseStrength; }
    public void setDenoiseStrength(double v) { this.denoiseStrength = Math.max(0.0, Math.min(100.0, v)); }

    public double getSharpenStrength() { return sharpenStrength; }
    public void setSharpenStrength(double v) { this.sharpenStrength = Math.max(0.0, Math.min(100.0, v)); }

    public double getGaussianBlur() { return gaussianBlur; }
    public void setGaussianBlur(double v) { this.gaussianBlur = Math.max(0.0, Math.min(12.0, v)); }

    public double getVignetteStrength() { return vignetteStrength; }
    public void setVignetteStrength(double v) { this.vignetteStrength = Math.max(0.0, Math.min(100.0, v)); }

    public double getChromaticAberration() { return chromaticAberration; }
    public void setChromaticAberration(double v) { this.chromaticAberration = Math.max(0.0, Math.min(10.0, v)); }

    public double getScanlineStrength() { return scanlineStrength; }
    public void setScanlineStrength(double v) { this.scanlineStrength = Math.max(0.0, Math.min(100.0, v)); }
}
