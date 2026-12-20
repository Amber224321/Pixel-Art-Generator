package com.pixelart.model;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.*;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

/**
 * ユーザーの変換設定プリセットを Preferences に永続化するストア。
 */
public class PresetStore {

    private final Preferences rootNode;

    public PresetStore() {
        this.rootNode = Preferences.userNodeForPackage(PresetStore.class).node("user_presets");
    }

    public List<String> listPresetNames() {
        try {
            String[] keys = rootNode.keys();
            List<String> list = new ArrayList<>(Arrays.asList(keys));
            Collections.sort(list);
            return list;
        } catch (BackingStoreException e) {
            return List.of();
        }
    }

    public void savePreset(String name, PixelConfig config) {
        if (name == null || name.isBlank() || config == null) return;
        Properties props = new Properties();
        props.setProperty("resolutionMode", config.getResolutionMode().name());
        props.setProperty("blockSize", String.valueOf(config.getBlockSize()));
        props.setProperty("targetWidth", String.valueOf(config.getTargetWidth()));
        props.setProperty("targetHeight", String.valueOf(config.getTargetHeight()));
        props.setProperty("samplingMode", config.getSamplingMode().name());
        props.setProperty("paletteType", config.getPaletteType().name());
        props.setProperty("presetPalette", config.getPresetPalette().name());
        props.setProperty("kMeansColors", String.valueOf(config.getKMeansColors()));
        props.setProperty("customPaletteColors", config.getCustomPaletteColors().stream()
            .map(c -> String.format("%06X", c & 0xFFFFFF))
            .collect(Collectors.joining(",")));
        props.setProperty("disabledPaletteIndices", config.getDisabledPaletteIndices().stream()
            .map(String::valueOf)
            .collect(Collectors.joining(",")));
        props.setProperty("ditherType", config.getDitherType().name());
        props.setProperty("ditherStrength", String.valueOf(config.getDitherStrength()));
        props.setProperty("edgeEnhance", String.valueOf(config.getEdgeEnhance()));
        props.setProperty("outlineEnabled", String.valueOf(config.isOutlineEnabled()));
        props.setProperty("outlineColor", String.format("%06X", config.getOutlineColor() & 0xFFFFFF));
        props.setProperty("outlineDiagonal", String.valueOf(config.isOutlineDiagonal()));
        props.setProperty("bgRemovalEnabled", String.valueOf(config.isBgRemovalEnabled()));
        props.setProperty("bgRemovalAutoCorner", String.valueOf(config.isBgRemovalAutoCorner()));
        props.setProperty("bgRemovalColor", String.format("%06X", config.getBgRemovalColor() & 0xFFFFFF));
        props.setProperty("bgRemovalTolerance", String.valueOf(config.getBgRemovalTolerance()));
        props.setProperty("autoTrimEnabled", String.valueOf(config.isAutoTrimEnabled()));
        props.setProperty("brightness", String.valueOf(config.getBrightness()));
        props.setProperty("contrast", String.valueOf(config.getContrast()));
        props.setProperty("saturation", String.valueOf(config.getSaturation()));

        try (StringWriter sw = new StringWriter()) {
            props.store(sw, null);
            rootNode.put(name.trim(), sw.toString());
        } catch (Exception ignored) {
        }
    }

    public PixelConfig loadPreset(String name) {
        if (name == null || name.isBlank()) return null;
        String raw = rootNode.get(name, null);
        if (raw == null) return null;

        Properties props = new Properties();
        try (StringReader sr = new StringReader(raw)) {
            props.load(sr);
        } catch (Exception e) {
            return null;
        }

        PixelConfig c = new PixelConfig();
        try {
            c.setResolutionMode(PixelConfig.ResolutionMode.valueOf(props.getProperty("resolutionMode", "BLOCK_SIZE")));
        } catch (Exception ignored) {}
        c.setBlockSize(parseInt(props.getProperty("blockSize"), 16));
        c.setTargetWidth(parseInt(props.getProperty("targetWidth"), 64));
        c.setTargetHeight(parseInt(props.getProperty("targetHeight"), 64));
        try {
            c.setSamplingMode(PixelConfig.SamplingMode.valueOf(props.getProperty("samplingMode", "AREA_AVERAGE")));
        } catch (Exception ignored) {}
        try {
            c.setPaletteType(PixelConfig.PaletteType.valueOf(props.getProperty("paletteType", "PRESET")));
        } catch (Exception ignored) {}
        try {
            c.setPresetPalette(ColorPalette.Preset.valueOf(props.getProperty("presetPalette", "GAMEBOY")));
        } catch (Exception ignored) {}
        c.setKMeansColors(parseInt(props.getProperty("kMeansColors"), 16));

        String customStr = props.getProperty("customPaletteColors", "");
        if (!customStr.isBlank()) {
            List<Integer> list = new ArrayList<>();
            for (String token : customStr.split(",")) {
                try {
                    list.add(Integer.parseInt(token.trim(), 16) & 0xFFFFFF);
                } catch (Exception ignored) {}
            }
            if (!list.isEmpty()) c.setCustomPaletteColors(list);
        }

        String disabledStr = props.getProperty("disabledPaletteIndices", "");
        Set<Integer> disabled = new HashSet<>();
        if (!disabledStr.isBlank()) {
            for (String token : disabledStr.split(",")) {
                try {
                    disabled.add(Integer.parseInt(token.trim()));
                } catch (Exception ignored) {}
            }
        }
        c.setDisabledPaletteIndices(disabled);

        try {
            c.setDitherType(PixelConfig.DitherType.valueOf(props.getProperty("ditherType", "NONE")));
        } catch (Exception ignored) {}
        c.setDitherStrength(parseDouble(props.getProperty("ditherStrength"), 1.0));
        c.setEdgeEnhance(parseDouble(props.getProperty("edgeEnhance"), 0.0));
        c.setOutlineEnabled(Boolean.parseBoolean(props.getProperty("outlineEnabled", "false")));
        c.setOutlineColor(parseHex(props.getProperty("outlineColor"), 0x111118));
        c.setOutlineDiagonal(Boolean.parseBoolean(props.getProperty("outlineDiagonal", "false")));
        c.setBgRemovalEnabled(Boolean.parseBoolean(props.getProperty("bgRemovalEnabled", "false")));
        c.setBgRemovalAutoCorner(Boolean.parseBoolean(props.getProperty("bgRemovalAutoCorner", "true")));
        c.setBgRemovalColor(parseHex(props.getProperty("bgRemovalColor"), 0xFFFFFF));
        c.setBgRemovalTolerance(parseInt(props.getProperty("bgRemovalTolerance"), 24));
        c.setAutoTrimEnabled(Boolean.parseBoolean(props.getProperty("autoTrimEnabled", "false")));
        c.setBrightness(parseDouble(props.getProperty("brightness"), 0.0));
        c.setContrast(parseDouble(props.getProperty("contrast"), 0.0));
        c.setSaturation(parseDouble(props.getProperty("saturation"), 0.0));
        return c;
    }

    public void deletePreset(String name) {
        if (name == null || name.isBlank()) return;
        rootNode.remove(name);
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private double parseDouble(String s, double def) {
        try { return Double.parseDouble(s); } catch (Exception e) { return def; }
    }

    private int parseHex(String s, int def) {
        try { return Integer.parseInt(s.trim(), 16) & 0xFFFFFF; } catch (Exception e) { return def; }
    }
}
