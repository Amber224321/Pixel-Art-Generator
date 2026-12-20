package com.pixelart.model;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lospec (.hex), JASC-PAL (.pal), GIMP (.gpl) および自由形式のHEXテキストから
 * カラーパレットを抽出するパーサー。
 */
public final class PaletteParser {

    private static final Pattern HEX_PATTERN = Pattern.compile("#?([0-9a-fA-F]{6})\\b");
    private static final Pattern RGB_LINE_PATTERN = Pattern.compile("^\\s*(\\d{1,3})\\s+(\\d{1,3})\\s+(\\d{1,3})(?:\\s.*)?$");

    private PaletteParser() {}

    public static List<Integer> parseFile(File file) throws IOException {
        String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        String name = file.getName().toLowerCase();
        if (name.endsWith(".pal") || name.endsWith(".gpl")) {
            List<Integer> rgbColors = parseRgbLines(content);
            if (!rgbColors.isEmpty()) {
                return rgbColors;
            }
        }
        return parseText(content);
    }

    public static List<Integer> parseText(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        LinkedHashSet<Integer> colors = new LinkedHashSet<>();

        // まずHEX表記を探索
        Matcher matcher = HEX_PATTERN.matcher(text);
        while (matcher.find()) {
            int rgb = Integer.parseInt(matcher.group(1), 16) & 0xFFFFFF;
            colors.add(rgb);
        }

        // HEXが見つからない場合は RGB 3数値形式 (JASC-PAL / GPL) を試行
        if (colors.isEmpty()) {
            colors.addAll(parseRgbLines(text));
        }

        return new ArrayList<>(colors);
    }

    private static List<Integer> parseRgbLines(String content) {
        LinkedHashSet<Integer> colors = new LinkedHashSet<>();
        String[] lines = content.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("JASC-PAL") || trimmed.startsWith("GIMP")) {
                continue;
            }
            Matcher m = RGB_LINE_PATTERN.matcher(trimmed);
            if (m.matches()) {
                int r = Integer.parseInt(m.group(1));
                int g = Integer.parseInt(m.group(2));
                int b = Integer.parseInt(m.group(3));
                if (r <= 255 && g <= 255 && b <= 255) {
                    colors.add((r << 16) | (g << 8) | b);
                }
            }
        }
        return new ArrayList<>(colors);
    }

    public static String formatAsHexText(List<Integer> colors) {
        if (colors == null || colors.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < colors.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(String.format("#%06X", colors.get(i) & 0xFFFFFF));
        }
        return sb.toString();
    }
}
