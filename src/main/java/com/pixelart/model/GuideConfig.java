package com.pixelart.model;

/**
 * ガイド・定規・オニオンスキン・タイルプレビュー・ナビゲーターの設定モデル。
 */
public class GuideConfig {

    private boolean showRuler = false;
    private boolean showCustomGrid = false;
    private int customGridSize = 16; // 8, 16, 32, 64, 任意
    private boolean showCenterLines = false;
    private boolean showRuleOfThirds = false;
    private boolean showOnionSkin = false;
    private boolean showTilePreview = false;
    private boolean showNavigator = false;

    public boolean isShowRuler() { return showRuler; }
    public void setShowRuler(boolean showRuler) { this.showRuler = showRuler; }

    public boolean isShowCustomGrid() { return showCustomGrid; }
    public void setShowCustomGrid(boolean showCustomGrid) { this.showCustomGrid = showCustomGrid; }

    public int getCustomGridSize() { return customGridSize; }
    public void setCustomGridSize(int size) { this.customGridSize = Math.max(2, Math.min(256, size)); }

    public boolean isShowCenterLines() { return showCenterLines; }
    public void setShowCenterLines(boolean showCenterLines) { this.showCenterLines = showCenterLines; }

    public boolean isShowRuleOfThirds() { return showRuleOfThirds; }
    public void setShowRuleOfThirds(boolean showRuleOfThirds) { this.showRuleOfThirds = showRuleOfThirds; }

    public boolean isShowOnionSkin() { return showOnionSkin; }
    public void setShowOnionSkin(boolean showOnionSkin) { this.showOnionSkin = showOnionSkin; }

    public boolean isShowTilePreview() { return showTilePreview; }
    public void setShowTilePreview(boolean showTilePreview) { this.showTilePreview = showTilePreview; }

    public boolean isShowNavigator() { return showNavigator; }
    public void setShowNavigator(boolean showNavigator) { this.showNavigator = showNavigator; }
}
