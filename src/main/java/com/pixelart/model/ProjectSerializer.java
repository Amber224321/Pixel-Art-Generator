package com.pixelart.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * プロジェクトファイル (.pag = ZIPコンテナ) の保存・読み込みを行うクラス。
 * 全レイヤー画像 + ImageEditConfig + PixelConfig を非破壊で丸ごと保存できます。
 */
public final class ProjectSerializer {

    private ProjectSerializer() {}

    public static void save(File file, DocumentModel doc, ImageEditConfig editCfg, PixelConfig pixelCfg) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            Properties meta = new Properties();
            meta.setProperty("width", String.valueOf(doc.getWidth()));
            meta.setProperty("height", String.valueOf(doc.getHeight()));
            meta.setProperty("activeLayer", String.valueOf(doc.getActiveLayerIndex()));
            meta.setProperty("layerCount", String.valueOf(doc.getLayers().size()));

            List<ImageLayer> layers = doc.getLayers();
            for (int i = 0; i < layers.size(); i++) {
                ImageLayer l = layers.get(i);
                meta.setProperty("layer." + i + ".name", l.getName());
                meta.setProperty("layer." + i + ".visible", String.valueOf(l.isVisible()));
                meta.setProperty("layer." + i + ".locked", String.valueOf(l.isLocked()));
                meta.setProperty("layer." + i + ".opacity", String.valueOf(l.getOpacity()));
                meta.setProperty("layer." + i + ".blend", l.getBlendMode().name());
                meta.setProperty("layer." + i + ".animRole", l.getAnimRole().name());
                meta.setProperty("layer." + i + ".pixelateEnabled", String.valueOf(l.isPixelateEnabled()));
                PixelConfig lpc = l.getPixelConfig();
                String lp = "layer." + i + ".px.";
                meta.setProperty(lp + "resMode", lpc.getResolutionMode().name());
                meta.setProperty(lp + "blockSize", String.valueOf(lpc.getBlockSize()));
                meta.setProperty(lp + "targetW", String.valueOf(lpc.getTargetWidth()));
                meta.setProperty(lp + "targetH", String.valueOf(lpc.getTargetHeight()));
                meta.setProperty(lp + "sampling", lpc.getSamplingMode().name());
                meta.setProperty(lp + "paletteType", lpc.getPaletteType().name());
                meta.setProperty(lp + "preset", lpc.getPresetPalette().name());
                meta.setProperty(lp + "kMeans", String.valueOf(lpc.getKMeansColors()));
                meta.setProperty(lp + "dither", lpc.getDitherType().name());
                meta.setProperty(lp + "ditherStrength", String.valueOf(lpc.getDitherStrength()));
                meta.setProperty(lp + "edge", String.valueOf(lpc.getEdgeEnhance()));
                meta.setProperty(lp + "outline", String.valueOf(lpc.isOutlineEnabled()));
                meta.setProperty(lp + "outlineColor", String.format("%06X", lpc.getOutlineColor()));
                meta.setProperty(lp + "brightness", String.valueOf(lpc.getBrightness()));
                meta.setProperty(lp + "contrast", String.valueOf(lpc.getContrast()));
                meta.setProperty(lp + "saturation", String.valueOf(lpc.getSaturation()));
            }

            // ImageEditConfig
            meta.setProperty("edit.pixelateEnabled", String.valueOf(editCfg.isPixelateEnabled()));
            meta.setProperty("edit.rotation90", String.valueOf(editCfg.getRotation90()));
            meta.setProperty("edit.fineAngle", String.valueOf(editCfg.getFineAngle()));
            meta.setProperty("edit.flipH", String.valueOf(editCfg.isFlipHorizontal()));
            meta.setProperty("edit.flipV", String.valueOf(editCfg.isFlipVertical()));
            meta.setProperty("edit.exposure", String.valueOf(editCfg.getExposure()));
            meta.setProperty("edit.gamma", String.valueOf(editCfg.getGamma()));
            meta.setProperty("edit.shadows", String.valueOf(editCfg.getShadows()));
            meta.setProperty("edit.highlights", String.valueOf(editCfg.getHighlights()));
            meta.setProperty("edit.hueShift", String.valueOf(editCfg.getHueShift()));
            meta.setProperty("edit.temperature", String.valueOf(editCfg.getTemperature()));
            meta.setProperty("edit.tint", String.valueOf(editCfg.getTint()));
            meta.setProperty("edit.posterize", String.valueOf(editCfg.getPosterizeLevels()));
            meta.setProperty("edit.colorEffect", editCfg.getColorEffect().name());
            meta.setProperty("edit.denoise", String.valueOf(editCfg.getDenoiseStrength()));
            meta.setProperty("edit.sharpen", String.valueOf(editCfg.getSharpenStrength()));
            meta.setProperty("edit.blur", String.valueOf(editCfg.getGaussianBlur()));
            meta.setProperty("edit.vignette", String.valueOf(editCfg.getVignetteStrength()));
            meta.setProperty("edit.chromatic", String.valueOf(editCfg.getChromaticAberration()));
            meta.setProperty("edit.scanline", String.valueOf(editCfg.getScanlineStrength()));

            // PixelConfig
            meta.setProperty("px.resMode", pixelCfg.getResolutionMode().name());
            meta.setProperty("px.blockSize", String.valueOf(pixelCfg.getBlockSize()));
            meta.setProperty("px.targetW", String.valueOf(pixelCfg.getTargetWidth()));
            meta.setProperty("px.targetH", String.valueOf(pixelCfg.getTargetHeight()));
            meta.setProperty("px.sampling", pixelCfg.getSamplingMode().name());
            meta.setProperty("px.paletteType", pixelCfg.getPaletteType().name());
            meta.setProperty("px.preset", pixelCfg.getPresetPalette().name());
            meta.setProperty("px.kMeans", String.valueOf(pixelCfg.getKMeansColors()));
            meta.setProperty("px.dither", pixelCfg.getDitherType().name());
            meta.setProperty("px.ditherStrength", String.valueOf(pixelCfg.getDitherStrength()));
            meta.setProperty("px.edge", String.valueOf(pixelCfg.getEdgeEnhance()));
            meta.setProperty("px.outline", String.valueOf(pixelCfg.isOutlineEnabled()));
            meta.setProperty("px.outlineColor", String.format("%06X", pixelCfg.getOutlineColor()));
            meta.setProperty("px.outlineDiag", String.valueOf(pixelCfg.isOutlineDiagonal()));
            meta.setProperty("px.bgRemove", String.valueOf(pixelCfg.isBgRemovalEnabled()));
            meta.setProperty("px.bgAuto", String.valueOf(pixelCfg.isBgRemovalAutoCorner()));
            meta.setProperty("px.bgColor", String.format("%06X", pixelCfg.getBgRemovalColor()));
            meta.setProperty("px.bgTol", String.valueOf(pixelCfg.getBgRemovalTolerance()));
            meta.setProperty("px.autoTrim", String.valueOf(pixelCfg.isAutoTrimEnabled()));
            meta.setProperty("px.brightness", String.valueOf(pixelCfg.getBrightness()));
            meta.setProperty("px.contrast", String.valueOf(pixelCfg.getContrast()));
            meta.setProperty("px.saturation", String.valueOf(pixelCfg.getSaturation()));

            zos.putNextEntry(new ZipEntry("project.properties"));
            StringWriter sw = new StringWriter();
            meta.store(sw, "Pixel Art Studio Project");
            zos.write(sw.toString().getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            for (int i = 0; i < layers.size(); i++) {
                zos.putNextEntry(new ZipEntry("layer_" + i + ".png"));
                ImageIO.write(layers.get(i).getImage(), "png", zos);
                zos.closeEntry();
            }
        }
    }

    public static void load(File file, DocumentModel doc, ImageEditConfig editCfg, PixelConfig pixelCfg) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry metaEntry = zip.getEntry("project.properties");
            if (metaEntry == null) throw new IOException("無効なプロジェクトファイルです");

            Properties meta = new Properties();
            try (InputStream is = zip.getInputStream(metaEntry)) {
                meta.load(new InputStreamReader(is, StandardCharsets.UTF_8));
            }

            int w = Integer.parseInt(meta.getProperty("width", "1"));
            int h = Integer.parseInt(meta.getProperty("height", "1"));
            int count = Integer.parseInt(meta.getProperty("layerCount", "0"));
            int activeIdx = Integer.parseInt(meta.getProperty("activeLayer", "0"));

            List<ImageLayer> loadedLayers = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ZipEntry le = zip.getEntry("layer_" + i + ".png");
                if (le == null) continue;
                try (InputStream is = zip.getInputStream(le)) {
                    BufferedImage img = ImageIO.read(is);
                    if (img != null) {
                        ImageLayer layer = new ImageLayer(meta.getProperty("layer." + i + ".name", "Layer " + i), img);
                        layer.setVisible(Boolean.parseBoolean(meta.getProperty("layer." + i + ".visible", "true")));
                        layer.setLocked(Boolean.parseBoolean(meta.getProperty("layer." + i + ".locked", "false")));
                        layer.setOpacity(Double.parseDouble(meta.getProperty("layer." + i + ".opacity", "1.0")));
                        try {
                            layer.setBlendMode(ImageLayer.BlendMode.valueOf(meta.getProperty("layer." + i + ".blend", "NORMAL")));
                        } catch (Exception ignored) {}
                        try {
                            layer.setAnimRole(ImageLayer.AnimRole.valueOf(meta.getProperty("layer." + i + ".animRole", "FRAME")));
                        } catch (Exception ignored) {}
                        if (meta.containsKey("layer." + i + ".pixelateEnabled")) {
                            layer.setPixelateEnabled(Boolean.parseBoolean(meta.getProperty("layer." + i + ".pixelateEnabled", "true")));
                        }
                        String lp = "layer." + i + ".px.";
                        if (meta.containsKey(lp + "blockSize")) {
                            PixelConfig lpc = new PixelConfig();
                            try { lpc.setResolutionMode(PixelConfig.ResolutionMode.valueOf(meta.getProperty(lp + "resMode", "BLOCK_SIZE"))); } catch (Exception ignored) {}
                            lpc.setBlockSize(parseInt(meta.getProperty(lp + "blockSize"), 16));
                            lpc.setTargetWidth(parseInt(meta.getProperty(lp + "targetW"), 64));
                            lpc.setTargetHeight(parseInt(meta.getProperty(lp + "targetH"), 64));
                            try { lpc.setSamplingMode(PixelConfig.SamplingMode.valueOf(meta.getProperty(lp + "sampling", "AREA_AVERAGE"))); } catch (Exception ignored) {}
                            try { lpc.setPaletteType(PixelConfig.PaletteType.valueOf(meta.getProperty(lp + "paletteType", "PRESET"))); } catch (Exception ignored) {}
                            try { lpc.setPresetPalette(ColorPalette.Preset.valueOf(meta.getProperty(lp + "preset", "GAMEBOY"))); } catch (Exception ignored) {}
                            lpc.setKMeansColors(parseInt(meta.getProperty(lp + "kMeans"), 16));
                            try { lpc.setDitherType(PixelConfig.DitherType.valueOf(meta.getProperty(lp + "dither", "NONE"))); } catch (Exception ignored) {}
                            lpc.setDitherStrength(parseDouble(meta.getProperty(lp + "ditherStrength"), 1.0));
                            lpc.setEdgeEnhance(parseDouble(meta.getProperty(lp + "edge"), 0.0));
                            lpc.setOutlineEnabled(Boolean.parseBoolean(meta.getProperty(lp + "outline", "false")));
                            lpc.setOutlineColor(parseHex(meta.getProperty(lp + "outlineColor"), 0x111118));
                            lpc.setBrightness(parseDouble(meta.getProperty(lp + "brightness"), 0.0));
                            lpc.setContrast(parseDouble(meta.getProperty(lp + "contrast"), 0.0));
                            lpc.setSaturation(parseDouble(meta.getProperty(lp + "saturation"), 0.0));
                            layer.setPixelConfig(lpc);
                        }
                        loadedLayers.add(layer);
                    }
                }
            }

            if (loadedLayers.isEmpty()) throw new IOException("レイヤー画像が含まれていません");
            doc.replaceAllLayers(w, h, loadedLayers, activeIdx, "プロジェクトを開く: " + file.getName());

            // ImageEditConfig 復元
            editCfg.setPixelateEnabled(Boolean.parseBoolean(meta.getProperty("edit.pixelateEnabled", "true")));
            editCfg.setRotation90(parseInt(meta.getProperty("edit.rotation90"), 0));
            editCfg.setFineAngle(parseDouble(meta.getProperty("edit.fineAngle"), 0.0));
            editCfg.setFlipHorizontal(Boolean.parseBoolean(meta.getProperty("edit.flipH", "false")));
            editCfg.setFlipVertical(Boolean.parseBoolean(meta.getProperty("edit.flipV", "false")));
            editCfg.setExposure(parseDouble(meta.getProperty("edit.exposure"), 0.0));
            editCfg.setGamma(parseDouble(meta.getProperty("edit.gamma"), 1.0));
            editCfg.setShadows(parseDouble(meta.getProperty("edit.shadows"), 0.0));
            editCfg.setHighlights(parseDouble(meta.getProperty("edit.highlights"), 0.0));
            editCfg.setHueShift(parseDouble(meta.getProperty("edit.hueShift"), 0.0));
            editCfg.setTemperature(parseDouble(meta.getProperty("edit.temperature"), 0.0));
            editCfg.setTint(parseDouble(meta.getProperty("edit.tint"), 0.0));
            editCfg.setPosterizeLevels(parseInt(meta.getProperty("edit.posterize"), 0));
            try { editCfg.setColorEffect(ImageEditConfig.ColorEffect.valueOf(meta.getProperty("edit.colorEffect", "NONE"))); } catch (Exception ignored) {}
            editCfg.setDenoiseStrength(parseDouble(meta.getProperty("edit.denoise"), 0.0));
            editCfg.setSharpenStrength(parseDouble(meta.getProperty("edit.sharpen"), 0.0));
            editCfg.setGaussianBlur(parseDouble(meta.getProperty("edit.blur"), 0.0));
            editCfg.setVignetteStrength(parseDouble(meta.getProperty("edit.vignette"), 0.0));
            editCfg.setChromaticAberration(parseDouble(meta.getProperty("edit.chromatic"), 0.0));
            editCfg.setScanlineStrength(parseDouble(meta.getProperty("edit.scanline"), 0.0));

            // PixelConfig 復元
            try { pixelCfg.setResolutionMode(PixelConfig.ResolutionMode.valueOf(meta.getProperty("px.resMode", "BLOCK_SIZE"))); } catch (Exception ignored) {}
            pixelCfg.setBlockSize(parseInt(meta.getProperty("px.blockSize"), 16));
            pixelCfg.setTargetWidth(parseInt(meta.getProperty("px.targetW"), 64));
            pixelCfg.setTargetHeight(parseInt(meta.getProperty("px.targetH"), 64));
            try { pixelCfg.setSamplingMode(PixelConfig.SamplingMode.valueOf(meta.getProperty("px.sampling", "AREA_AVERAGE"))); } catch (Exception ignored) {}
            try { pixelCfg.setPaletteType(PixelConfig.PaletteType.valueOf(meta.getProperty("px.paletteType", "PRESET"))); } catch (Exception ignored) {}
            try { pixelCfg.setPresetPalette(ColorPalette.Preset.valueOf(meta.getProperty("px.preset", "GAMEBOY"))); } catch (Exception ignored) {}
            pixelCfg.setKMeansColors(parseInt(meta.getProperty("px.kMeans"), 16));
            try { pixelCfg.setDitherType(PixelConfig.DitherType.valueOf(meta.getProperty("px.dither", "NONE"))); } catch (Exception ignored) {}
            pixelCfg.setDitherStrength(parseDouble(meta.getProperty("px.ditherStrength"), 1.0));
            pixelCfg.setEdgeEnhance(parseDouble(meta.getProperty("px.edge"), 0.0));
            pixelCfg.setOutlineEnabled(Boolean.parseBoolean(meta.getProperty("px.outline", "false")));
            pixelCfg.setOutlineColor(parseHex(meta.getProperty("px.outlineColor"), 0x111118));
            pixelCfg.setOutlineDiagonal(Boolean.parseBoolean(meta.getProperty("px.outlineDiag", "false")));
            pixelCfg.setBgRemovalEnabled(Boolean.parseBoolean(meta.getProperty("px.bgRemove", "false")));
            pixelCfg.setBgRemovalAutoCorner(Boolean.parseBoolean(meta.getProperty("px.bgAuto", "true")));
            pixelCfg.setBgRemovalColor(parseHex(meta.getProperty("px.bgColor"), 0xFFFFFF));
            pixelCfg.setBgRemovalTolerance(parseInt(meta.getProperty("px.bgTol"), 24));
            pixelCfg.setAutoTrimEnabled(Boolean.parseBoolean(meta.getProperty("px.autoTrim", "false")));
            pixelCfg.setBrightness(parseDouble(meta.getProperty("px.brightness"), 0.0));
            pixelCfg.setContrast(parseDouble(meta.getProperty("px.contrast"), 0.0));
            pixelCfg.setSaturation(parseDouble(meta.getProperty("px.saturation"), 0.0));
        }
    }

    private static int parseInt(String s, int def) { try { return Integer.parseInt(s); } catch (Exception e) { return def; } }
    private static double parseDouble(String s, double def) { try { return Double.parseDouble(s); } catch (Exception e) { return def; } }
    private static int parseHex(String s, int def) { try { return Integer.parseInt(s.trim(), 16) & 0xFFFFFF; } catch (Exception e) { return def; } }
}
