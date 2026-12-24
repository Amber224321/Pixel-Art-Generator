package com.pixelart.model;

/**
 * ペン・ブラシ・消しゴム共通のペイント設定モデル。
 */
public class BrushSettings {

    public enum BrushType {
        HARD_ROUND("ペン (丸)"),
        SQUARE("四角ペン"),
        SOFT_ROUND("ソフトブラシ"),
        SPRAY("スプレー"),
        DITHER("ディザブラシ"),
        DODGE("覆い焼き (明るく)"),
        BURN("焼き込み (暗く)"),
        REPLACE_COLOR("色置換 (透過外)");

        private final String label;
        BrushType(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum SymmetryMode {
        NONE("対称: OFF"),
        HORIZONTAL("左右対称"),
        VERTICAL("上下対称"),
        QUAD("4方向対称");

        private final String label;
        SymmetryMode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private BrushType brushType = BrushType.HARD_ROUND;
    private int size = 1;            // 1 ～ 64 px
    private int opacity = 100;       // 1 ～ 100 %
    private int hardness = 50;       // 0 ～ 100 % (ソフトブラシ用)
    private SymmetryMode symmetry = SymmetryMode.NONE;

    public BrushSettings() {}

    public BrushType getBrushType() { return brushType; }
    public void setBrushType(BrushType brushType) { this.brushType = brushType != null ? brushType : BrushType.HARD_ROUND; }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = Math.max(1, Math.min(64, size)); }

    public int getOpacity() { return opacity; }
    public void setOpacity(int opacity) { this.opacity = Math.max(1, Math.min(100, opacity)); }

    public int getHardness() { return hardness; }
    public void setHardness(int hardness) { this.hardness = Math.max(0, Math.min(100, hardness)); }

    public SymmetryMode getSymmetry() { return symmetry; }
    public void setSymmetry(SymmetryMode symmetry) { this.symmetry = symmetry != null ? symmetry : SymmetryMode.NONE; }
}
