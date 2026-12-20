package com.pixelart.model;

import java.util.*;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

/**
 * アプリ終了時の設定（PixelConfig / ImageEditConfig / 表示・ウィンドウ状態）を
 * Java Preferences に永続化し、次回起動時に復元するストア。
 */
public final class SettingsPersistence {

    private static final String NODE_NAME = "last_session_settings";

    private SettingsPersistence() {}

    public static void saveConfigs(PixelConfig px, ImageEditConfig ed) {
        Preferences p = Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME);

        // --- PixelConfig ---
        p.put("px.resMode", px.getResolutionMode().name());
        p.putInt("px.blockSize", px.getBlockSize());
        p.putInt("px.targetW", px.getTargetWidth());
        p.putInt("px.targetH", px.getTargetHeight());
        p.put("px.sampling", px.getSamplingMode().name());
        p.put("px.paletteType", px.getPaletteType().name());
        p.put("px.preset", px.getPresetPalette().name());
        p.putInt("px.kMeans", px.getKMeansColors());
        p.put("px.customPalette", px.getCustomPaletteColors().stream()
            .map(c -> String.format("%06X", c & 0xFFFFFF))
            .collect(Collectors.joining(",")));
        p.put("px.disabledIndices", px.getDisabledPaletteIndices().stream()
            .map(String::valueOf)
            .collect(Collectors.joining(",")));
        p.put("px.dither", px.getDitherType().name());
        p.putDouble("px.ditherStrength", px.getDitherStrength());
        p.putDouble("px.edge", px.getEdgeEnhance());
        p.putBoolean("px.outline", px.isOutlineEnabled());
        p.putInt("px.outlineColor", px.getOutlineColor());
        p.putBoolean("px.outlineDiag", px.isOutlineDiagonal());
        p.putBoolean("px.bgRemove", px.isBgRemovalEnabled());
        p.putBoolean("px.bgAutoCorner", px.isBgRemovalAutoCorner());
        p.putInt("px.bgColor", px.getBgRemovalColor());
        p.putInt("px.bgTol", px.getBgRemovalTolerance());
        p.putBoolean("px.autoTrim", px.isAutoTrimEnabled());
        p.putDouble("px.brightness", px.getBrightness());
        p.putDouble("px.contrast", px.getContrast());
        p.putDouble("px.saturation", px.getSaturation());

        // --- ImageEditConfig ---
        p.putBoolean("ed.pixelateEnabled", ed.isPixelateEnabled());
        p.putInt("ed.rotation90", ed.getRotation90());
        p.putDouble("ed.fineAngle", ed.getFineAngle());
        p.putBoolean("ed.flipH", ed.isFlipHorizontal());
        p.putBoolean("ed.flipV", ed.isFlipVertical());
        p.putDouble("ed.exposure", ed.getExposure());
        p.putDouble("ed.gamma", ed.getGamma());
        p.putDouble("ed.shadows", ed.getShadows());
        p.putDouble("ed.highlights", ed.getHighlights());
        p.putDouble("ed.hueShift", ed.getHueShift());
        p.putDouble("ed.temperature", ed.getTemperature());
        p.putDouble("ed.tint", ed.getTint());
        p.putInt("ed.posterize", ed.getPosterizeLevels());
        p.put("ed.colorEffect", ed.getColorEffect().name());
        p.putDouble("ed.denoise", ed.getDenoiseStrength());
        p.putDouble("ed.sharpen", ed.getSharpenStrength());
        p.putDouble("ed.blur", ed.getGaussianBlur());
        p.putDouble("ed.vignette", ed.getVignetteStrength());
        p.putDouble("ed.chromatic", ed.getChromaticAberration());
        p.putDouble("ed.scanline", ed.getScanlineStrength());

        p.putBoolean("has_saved_session", true);
        try {
            p.flush();
        } catch (Exception ignored) {
        }
    }

    public static void loadConfigs(PixelConfig px, ImageEditConfig ed) {
        Preferences p = Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME);
        if (!p.getBoolean("has_saved_session", false)) return;

        // --- PixelConfig ---
        try { px.setResolutionMode(PixelConfig.ResolutionMode.valueOf(p.get("px.resMode", "BLOCK_SIZE"))); } catch (Exception ignored) {}
        px.setBlockSize(p.getInt("px.blockSize", 16));
        px.setTargetWidth(p.getInt("px.targetW", 64));
        px.setTargetHeight(p.getInt("px.targetH", 64));
        try { px.setSamplingMode(PixelConfig.SamplingMode.valueOf(p.get("px.sampling", "AREA_AVERAGE"))); } catch (Exception ignored) {}
        try { px.setPaletteType(PixelConfig.PaletteType.valueOf(p.get("px.paletteType", "PRESET"))); } catch (Exception ignored) {}
        try { px.setPresetPalette(ColorPalette.Preset.valueOf(p.get("px.preset", "GAMEBOY"))); } catch (Exception ignored) {}
        px.setKMeansColors(p.getInt("px.kMeans", 16));

        String customStr = p.get("px.customPalette", "");
        if (!customStr.isBlank()) {
            List<Integer> list = new ArrayList<>();
            for (String token : customStr.split(",")) {
                try { list.add(Integer.parseInt(token.trim(), 16) & 0xFFFFFF); } catch (Exception ignored) {}
            }
            if (!list.isEmpty()) px.setCustomPaletteColors(list);
        }

        String disabledStr = p.get("px.disabledIndices", "");
        Set<Integer> disabled = new HashSet<>();
        if (!disabledStr.isBlank()) {
            for (String token : disabledStr.split(",")) {
                try { disabled.add(Integer.parseInt(token.trim())); } catch (Exception ignored) {}
            }
        }
        px.setDisabledPaletteIndices(disabled);

        try { px.setDitherType(PixelConfig.DitherType.valueOf(p.get("px.dither", "NONE"))); } catch (Exception ignored) {}
        px.setDitherStrength(p.getDouble("px.ditherStrength", 1.0));
        px.setEdgeEnhance(p.getDouble("px.edge", 0.0));
        px.setOutlineEnabled(p.getBoolean("px.outline", false));
        px.setOutlineColor(p.getInt("px.outlineColor", 0x111118));
        px.setOutlineDiagonal(p.getBoolean("px.outlineDiag", false));
        px.setBgRemovalEnabled(p.getBoolean("px.bgRemove", false));
        px.setBgRemovalAutoCorner(p.getBoolean("px.bgAutoCorner", true));
        px.setBgRemovalColor(p.getInt("px.bgColor", 0xFFFFFF));
        px.setBgRemovalTolerance(p.getInt("px.bgTol", 24));
        px.setAutoTrimEnabled(p.getBoolean("px.autoTrim", false));
        px.setBrightness(p.getDouble("px.brightness", 0.0));
        px.setContrast(p.getDouble("px.contrast", 0.0));
        px.setSaturation(p.getDouble("px.saturation", 0.0));

        // --- ImageEditConfig ---
        ed.setPixelateEnabled(p.getBoolean("ed.pixelateEnabled", true));
        ed.setRotation90(p.getInt("ed.rotation90", 0));
        ed.setFineAngle(p.getDouble("ed.fineAngle", 0.0));
        ed.setFlipHorizontal(p.getBoolean("ed.flipH", false));
        ed.setFlipVertical(p.getBoolean("ed.flipV", false));
        ed.setExposure(p.getDouble("ed.exposure", 0.0));
        ed.setGamma(p.getDouble("ed.gamma", 1.0));
        ed.setShadows(p.getDouble("ed.shadows", 0.0));
        ed.setHighlights(p.getDouble("ed.highlights", 0.0));
        ed.setHueShift(p.getDouble("ed.hueShift", 0.0));
        ed.setTemperature(p.getDouble("ed.temperature", 0.0));
        ed.setTint(p.getDouble("ed.tint", 0.0));
        ed.setPosterizeLevels(p.getInt("ed.posterize", 0));
        try { ed.setColorEffect(ImageEditConfig.ColorEffect.valueOf(p.get("ed.colorEffect", "NONE"))); } catch (Exception ignored) {}
        ed.setDenoiseStrength(p.getDouble("ed.denoise", 0.0));
        ed.setSharpenStrength(p.getDouble("ed.sharpen", 0.0));
        ed.setGaussianBlur(p.getDouble("ed.blur", 0.0));
        ed.setVignetteStrength(p.getDouble("ed.vignette", 0.0));
        ed.setChromaticAberration(p.getDouble("ed.chromatic", 0.0));
        ed.setScanlineStrength(p.getDouble("ed.scanline", 0.0));
    }

    public static void saveUiState(boolean showGrid, String displayMode, boolean autoApply, int tabIndex) {
        Preferences p = Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME);
        p.putBoolean("ui.showGrid", showGrid);
        p.put("ui.displayMode", displayMode != null ? displayMode : "PIXEL");
        p.putBoolean("ui.autoApply", autoApply);
        p.putInt("ui.tabIndex", tabIndex);
        try {
            p.flush();
        } catch (Exception ignored) {
        }
    }

    public static boolean getSavedShowGrid() {
        return Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME).getBoolean("ui.showGrid", false);
    }

    public static String getSavedDisplayMode() {
        return Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME).get("ui.displayMode", "PIXEL");
    }

    public static boolean getSavedAutoApply() {
        return Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME).getBoolean("ui.autoApply", true);
    }

    public static int getSavedTabIndex() {
        return Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME).getInt("ui.tabIndex", 1);
    }

    public static void saveWindowBounds(double x, double y, double w, double h, boolean maximized) {
        Preferences p = Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME);
        p.putBoolean("win.maximized", maximized);
        if (!maximized && w >= 600 && h >= 400) {
            p.putDouble("win.x", x);
            p.putDouble("win.y", y);
            p.putDouble("win.w", w);
            p.putDouble("win.h", h);
        }
        try {
            p.flush();
        } catch (Exception ignored) {
        }
    }

    public static double[] getWindowBounds() {
        Preferences p = Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME);
        double w = p.getDouble("win.w", 1280);
        double h = p.getDouble("win.h", 820);
        double x = p.getDouble("win.x", Double.NaN);
        double y = p.getDouble("win.y", Double.NaN);
        return new double[]{x, y, Math.max(960, w), Math.max(620, h)};
    }

    public static boolean isWindowMaximized() {
        return Preferences.userNodeForPackage(SettingsPersistence.class).node(NODE_NAME).getBoolean("win.maximized", false);
    }
}
