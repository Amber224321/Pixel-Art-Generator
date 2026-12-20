package com.pixelart.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PixelConfig {

    public enum ResolutionMode {
        BLOCK_SIZE("ブロックサイズ"),
        FIXED_WIDTH("幅指定 (px)"),
        FIXED_HEIGHT("高さ指定 (px)");

        private final String displayName;
        ResolutionMode(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum SamplingMode {
        NEAREST_NEIGHBOR("ニアレストネイバー (高速・シャープ)"),
        AREA_AVERAGE("エリアアベレージ (写真向け標準)"),
        MEDIAN("メディアン / 中央値 (線画・滲み防止)"),
        MODE("最頻色 / モード (アニメ塗り・色維持)"),
        LANCZOS("ランチョス (高精細・ディテール重視)");

        private final String displayName;
        SamplingMode(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum PaletteType {
        ORIGINAL("元の色"),
        PRESET("プリセット"),
        K_MEANS("自動抽出"),
        CUSTOM("カスタム");

        private final String displayName;
        PaletteType(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum DitherType {
        NONE("なし"),
        BAYER_4X4("Bayer 4x4 ディザ"),
        BAYER_8X8("Bayer 8x8 ディザ"),
        FLOYD_STEINBERG("Floyd-Steinberg 誤差拡散");

        private final String displayName;
        DitherType(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    // 解像度
    private ResolutionMode resolutionMode = ResolutionMode.BLOCK_SIZE;
    private int blockSize = 16;
    private int targetWidth = 64;
    private int targetHeight = 64;
    private SamplingMode samplingMode = SamplingMode.AREA_AVERAGE;

    // パレット
    private PaletteType paletteType = PaletteType.PRESET;
    private ColorPalette.Preset presetPalette = ColorPalette.Preset.GAMEBOY;
    private int kMeansColors = 16;
    private List<Integer> customPaletteColors = new ArrayList<>(List.of(
        0x140C1C, 0x442434, 0x30346D, 0x4E4A4E,
        0x854C30, 0x346524, 0xD04648, 0x757161,
        0x597DCE, 0xD27D2C, 0x8595A1, 0x6DAA2C,
        0xD2AA99, 0x6DC2CA, 0xDAD45E, 0xDEEED6
    )); // デフォルトは定番の DawnBringer 16
    private Set<Integer> disabledPaletteIndices = new HashSet<>();

    // ディザ・輪郭・アウトライン
    private DitherType ditherType = DitherType.NONE;
    private double ditherStrength = 1.0; // 0.0 ～ 1.0
    private double edgeEnhance = 0.0;    // 0.0 ～ 2.0
    private boolean outlineEnabled = false;
    private int outlineColor = 0x111118;
    private boolean outlineDiagonal = false;

    // 背景透過・トリミング
    private boolean bgRemovalEnabled = false;
    private boolean bgRemovalAutoCorner = true;
    private int bgRemovalColor = 0xFFFFFF;
    private int bgRemovalTolerance = 24; // 0 ～ 100
    private boolean autoTrimEnabled = false;

    // 画質調整
    private double brightness = 0.0;  // -100.0 ～ 100.0
    private double contrast = 0.0;    // -100.0 ～ 100.0
    private double saturation = 0.0;  // -100.0 ～ 100.0

    public PixelConfig() {}

    public PixelConfig copy() {
        PixelConfig c = new PixelConfig();
        c.resolutionMode = this.resolutionMode;
        c.blockSize = this.blockSize;
        c.targetWidth = this.targetWidth;
        c.targetHeight = this.targetHeight;
        c.samplingMode = this.samplingMode;
        c.paletteType = this.paletteType;
        c.presetPalette = this.presetPalette;
        c.kMeansColors = this.kMeansColors;
        c.customPaletteColors = new ArrayList<>(this.customPaletteColors);
        c.disabledPaletteIndices = new HashSet<>(this.disabledPaletteIndices);
        c.ditherType = this.ditherType;
        c.ditherStrength = this.ditherStrength;
        c.edgeEnhance = this.edgeEnhance;
        c.outlineEnabled = this.outlineEnabled;
        c.outlineColor = this.outlineColor;
        c.outlineDiagonal = this.outlineDiagonal;
        c.bgRemovalEnabled = this.bgRemovalEnabled;
        c.bgRemovalAutoCorner = this.bgRemovalAutoCorner;
        c.bgRemovalColor = this.bgRemovalColor;
        c.bgRemovalTolerance = this.bgRemovalTolerance;
        c.autoTrimEnabled = this.autoTrimEnabled;
        c.brightness = this.brightness;
        c.contrast = this.contrast;
        c.saturation = this.saturation;
        return c;
    }

    public void copyFrom(PixelConfig other) {
        if (other == null) return;
        this.resolutionMode = other.resolutionMode;
        this.blockSize = other.blockSize;
        this.targetWidth = other.targetWidth;
        this.targetHeight = other.targetHeight;
        this.samplingMode = other.samplingMode;
        this.paletteType = other.paletteType;
        this.presetPalette = other.presetPalette;
        this.kMeansColors = other.kMeansColors;
        this.customPaletteColors = new ArrayList<>(other.customPaletteColors);
        this.disabledPaletteIndices = new HashSet<>(other.disabledPaletteIndices);
        this.ditherType = other.ditherType;
        this.ditherStrength = other.ditherStrength;
        this.edgeEnhance = other.edgeEnhance;
        this.outlineEnabled = other.outlineEnabled;
        this.outlineColor = other.outlineColor;
        this.outlineDiagonal = other.outlineDiagonal;
        this.bgRemovalEnabled = other.bgRemovalEnabled;
        this.bgRemovalAutoCorner = other.bgRemovalAutoCorner;
        this.bgRemovalColor = other.bgRemovalColor;
        this.bgRemovalTolerance = other.bgRemovalTolerance;
        this.autoTrimEnabled = other.autoTrimEnabled;
        this.brightness = other.brightness;
        this.contrast = other.contrast;
        this.saturation = other.saturation;
    }

    // Getters and Setters
    public ResolutionMode getResolutionMode() { return resolutionMode; }
    public void setResolutionMode(ResolutionMode resolutionMode) { this.resolutionMode = resolutionMode; }

    public int getBlockSize() { return blockSize; }
    public void setBlockSize(int blockSize) { this.blockSize = Math.max(1, Math.min(128, blockSize)); }

    public int getTargetWidth() { return targetWidth; }
    public void setTargetWidth(int targetWidth) { this.targetWidth = Math.max(4, Math.min(512, targetWidth)); }

    public int getTargetHeight() { return targetHeight; }
    public void setTargetHeight(int targetHeight) { this.targetHeight = Math.max(4, Math.min(512, targetHeight)); }

    public SamplingMode getSamplingMode() { return samplingMode; }
    public void setSamplingMode(SamplingMode samplingMode) { this.samplingMode = samplingMode; }

    public PaletteType getPaletteType() { return paletteType; }
    public void setPaletteType(PaletteType paletteType) { this.paletteType = paletteType; }

    public ColorPalette.Preset getPresetPalette() { return presetPalette; }
    public void setPresetPalette(ColorPalette.Preset presetPalette) { this.presetPalette = presetPalette; }

    public int getKMeansColors() { return kMeansColors; }
    public void setKMeansColors(int kMeansColors) { this.kMeansColors = Math.max(2, Math.min(64, kMeansColors)); }

    public List<Integer> getCustomPaletteColors() { return customPaletteColors; }
    public void setCustomPaletteColors(List<Integer> colors) {
        this.customPaletteColors = (colors != null) ? new ArrayList<>(colors) : new ArrayList<>();
    }

    public Set<Integer> getDisabledPaletteIndices() { return disabledPaletteIndices; }
    public void setDisabledPaletteIndices(Set<Integer> indices) {
        this.disabledPaletteIndices = (indices != null) ? new HashSet<>(indices) : new HashSet<>();
    }

    public DitherType getDitherType() { return ditherType; }
    public void setDitherType(DitherType ditherType) { this.ditherType = ditherType; }

    public double getDitherStrength() { return ditherStrength; }
    public void setDitherStrength(double ditherStrength) { this.ditherStrength = Math.max(0.0, Math.min(1.0, ditherStrength)); }

    public double getEdgeEnhance() { return edgeEnhance; }
    public void setEdgeEnhance(double edgeEnhance) { this.edgeEnhance = Math.max(0.0, Math.min(2.0, edgeEnhance)); }

    public boolean isOutlineEnabled() { return outlineEnabled; }
    public void setOutlineEnabled(boolean outlineEnabled) { this.outlineEnabled = outlineEnabled; }

    public int getOutlineColor() { return outlineColor; }
    public void setOutlineColor(int outlineColor) { this.outlineColor = outlineColor & 0xFFFFFF; }

    public boolean isOutlineDiagonal() { return outlineDiagonal; }
    public void setOutlineDiagonal(boolean outlineDiagonal) { this.outlineDiagonal = outlineDiagonal; }

    public boolean isBgRemovalEnabled() { return bgRemovalEnabled; }
    public void setBgRemovalEnabled(boolean bgRemovalEnabled) { this.bgRemovalEnabled = bgRemovalEnabled; }

    public boolean isBgRemovalAutoCorner() { return bgRemovalAutoCorner; }
    public void setBgRemovalAutoCorner(boolean bgRemovalAutoCorner) { this.bgRemovalAutoCorner = bgRemovalAutoCorner; }

    public int getBgRemovalColor() { return bgRemovalColor; }
    public void setBgRemovalColor(int bgRemovalColor) { this.bgRemovalColor = bgRemovalColor & 0xFFFFFF; }

    public int getBgRemovalTolerance() { return bgRemovalTolerance; }
    public void setBgRemovalTolerance(int bgRemovalTolerance) { this.bgRemovalTolerance = Math.max(0, Math.min(100, bgRemovalTolerance)); }

    public boolean isAutoTrimEnabled() { return autoTrimEnabled; }
    public void setAutoTrimEnabled(boolean autoTrimEnabled) { this.autoTrimEnabled = autoTrimEnabled; }

    public double getBrightness() { return brightness; }
    public void setBrightness(double brightness) { this.brightness = Math.max(-100.0, Math.min(100.0, brightness)); }

    public double getContrast() { return contrast; }
    public void setContrast(double contrast) { this.contrast = Math.max(-100.0, Math.min(100.0, contrast)); }

    public double getSaturation() { return saturation; }
    public void setSaturation(double saturation) { this.saturation = Math.max(-100.0, Math.min(100.0, saturation)); }
}
