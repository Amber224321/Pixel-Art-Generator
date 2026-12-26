package com.pixelart.processor;

import com.pixelart.model.ColorPalette;
import com.pixelart.model.PixelConfig;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class PixelConverter {

    /**
     * ソース画像を PixelConfig の設定に従ってドット絵に変換します。
     */
    public static BufferedImage convert(BufferedImage source, PixelConfig config) {
        if (source == null || config == null) {
            return null;
        }

        int origW = source.getWidth();
        int origH = source.getHeight();

        // 1. アスペクト比を維持したグリッドサイズの計算
        int gridW;
        int gridH;
        switch (config.getResolutionMode()) {
            case FIXED_WIDTH -> {
                gridW = Math.max(1, config.getTargetWidth());
                gridH = Math.max(1, (int) Math.round((double) origH * gridW / origW));
            }
            case FIXED_HEIGHT -> {
                gridH = Math.max(1, config.getTargetHeight());
                gridW = Math.max(1, (int) Math.round((double) origW * gridH / origH));
            }
            default -> {
                int blockSize = config.getBlockSize();
                gridW = Math.max(1, Math.round((float) origW / blockSize));
                gridH = Math.max(1, Math.round((float) origH / blockSize));
            }
        }

        // 2. ダウンサンプリング
        BufferedImage downscaled = switch (config.getSamplingMode()) {
            case AREA_AVERAGE -> areaAverageScale(source, gridW, gridH);
            case MEDIAN -> medianScale(source, gridW, gridH);
            case MODE -> modeScale(source, gridW, gridH);
            case LANCZOS -> lanczosScale(source, gridW, gridH);
            default -> nearestNeighborScale(source, gridW, gridH);
        };

        // 3. 背景透過 (クロマキー / 四隅自動検出)
        BufferedImage keyed = config.isBgRemovalEnabled()
            ? removeBackground(downscaled, config)
            : downscaled;

        // 4. 画質調整 (明るさ・コントラスト・彩度)
        BufferedImage adjusted = adjustColorProperties(keyed, config.getBrightness(), config.getContrast(), config.getSaturation());

        // 5. 輪郭強調 (Sobel)
        BufferedImage enhanced = EdgeEnhancer.enhanceEdges(adjusted, config.getEdgeEnhance());

        // 6. パレット決定
        ColorPalette palette = resolvePalette(enhanced, config);

        // 7. ディザリング & 減色量子化
        BufferedImage result = (palette != null)
            ? DitherProcessor.applyDithering(enhanced, palette, config.getDitherType(), config.getDitherStrength())
            : enhanced;

        // 8. 1px アウトライン生成
        if (config.isOutlineEnabled()) {
            result = applyOutline(result, config.getOutlineColor(), config.isOutlineDiagonal());
        }

        // 9. 透明余白の自動トリミング
        if (config.isAutoTrimEnabled()) {
            result = trimTransparentEdges(result);
        }

        return result;
    }

    private static ColorPalette resolvePalette(BufferedImage image, PixelConfig config) {
        switch (config.getPaletteType()) {
            case PRESET -> {
                int[] raw = config.getPresetPalette().getColors();
                return filterDisabledColors(raw, config.getDisabledPaletteIndices());
            }
            case CUSTOM -> {
                List<Integer> custom = config.getCustomPaletteColors();
                if (custom == null || custom.isEmpty()) return null;
                int[] raw = custom.stream().mapToInt(Integer::intValue).toArray();
                return filterDisabledColors(raw, config.getDisabledPaletteIndices());
            }
            case K_MEANS -> {
                return KMeansQuantizer.extractPalette(image, config.getKMeansColors());
            }
            default -> {
                return null;
            }
        }
    }

    private static ColorPalette filterDisabledColors(int[] colors, Set<Integer> disabledIndices) {
        if (disabledIndices == null || disabledIndices.isEmpty()) {
            return new ColorPalette(colors);
        }
        List<Integer> active = new ArrayList<>();
        for (int i = 0; i < colors.length; i++) {
            if (!disabledIndices.contains(i)) {
                active.add(colors[i]);
            }
        }
        if (active.isEmpty()) {
            return new ColorPalette(colors); // 全無効は回避
        }
        return new ColorPalette(active);
    }

    /**
     * 背景透過処理（四隅自動検出または指定色との距離で透過）
     */
    private static BufferedImage removeBackground(BufferedImage src, PixelConfig config) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        int keyRgb;
        if (config.isBgRemovalAutoCorner()) {
            // 四隅の不透明ピクセルから代表背景色を取得
            keyRgb = detectCornerBackgroundColor(src);
        } else {
            keyRgb = config.getBgRemovalColor();
        }

        int kr = (keyRgb >> 16) & 0xFF;
        int kg = (keyRgb >> 8) & 0xFF;
        int kb = keyRgb & 0xFF;
        // Redmean最大距離は約765。tolerance 0～100 を距離閾値にマップ
        double threshold = (config.getBgRemovalTolerance() / 100.0) * 320.0;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = src.getRGB(x, y);
                int a = (argb >> 24) & 0xFF;
                if (a < 10) {
                    dest.setRGB(x, y, 0);
                    continue;
                }
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                double dist = ColorPalette.calculateRedmeanDistance(r, g, b, kr, kg, kb);
                if (dist <= threshold) {
                    dest.setRGB(x, y, 0);
                } else {
                    dest.setRGB(x, y, argb);
                }
            }
        }
        return dest;
    }

    private static int detectCornerBackgroundColor(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[][] corners = {{0, 0}, {w - 1, 0}, {0, h - 1}, {w - 1, h - 1}};
        long sumR = 0, sumG = 0, sumB = 0;
        int count = 0;
        for (int[] pt : corners) {
            int argb = src.getRGB(pt[0], pt[1]);
            if (((argb >> 24) & 0xFF) >= 128) {
                sumR += (argb >> 16) & 0xFF;
                sumG += (argb >> 8) & 0xFF;
                sumB += argb & 0xFF;
                count++;
            }
        }
        if (count == 0) return 0xFFFFFF;
        return ((int) (sumR / count) << 16) | ((int) (sumG / count) << 8) | (int) (sumB / count);
    }

    /**
     * 透過画像の輪郭外周に1pxのアウトラインを生成します。
     */
    private static BufferedImage applyOutline(BufferedImage src, int outlineRgb, boolean includeDiagonal) {
        int w = src.getWidth();
        int h = src.getHeight();
        int outW = w + 2;
        int outH = h + 2;
        BufferedImage dest = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);

        // 中央に元画像を配置
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                dest.setRGB(x + 1, y + 1, src.getRGB(x, y));
            }
        }

        int outlineArgb = (0xFF << 24) | (outlineRgb & 0xFFFFFF);
        int[][] dirs4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[][] dirs8 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
        int[][] dirs = includeDiagonal ? dirs8 : dirs4;

        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                int sx = x - 1;
                int sy = y - 1;
                boolean isOpaque = (sx >= 0 && sx < w && sy >= 0 && sy < h && (((src.getRGB(sx, sy) >> 24) & 0xFF) >= 128));
                if (isOpaque) continue;

                boolean touchesOpaque = false;
                for (int[] d : dirs) {
                    int nx = sx + d[0];
                    int ny = sy + d[1];
                    if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                        if (((src.getRGB(nx, ny) >> 24) & 0xFF) >= 128) {
                            touchesOpaque = true;
                            break;
                        }
                    }
                }
                if (touchesOpaque) {
                    dest.setRGB(x, y, outlineArgb);
                }
            }
        }
        return dest;
    }

    /**
     * 透明な外周余白を自動トリミングします。
     */
    private static BufferedImage trimTransparentEdges(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((src.getRGB(x, y) >> 24) & 0xFF) >= 10) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return src; // 全透明ならそのまま返す
        }
        int newW = maxX - minX + 1;
        int newH = maxY - minY + 1;
        if (newW == w && newH == h) {
            return src;
        }

        BufferedImage cropped = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < newH; y++) {
            for (int x = 0; x < newW; x++) {
                cropped.setRGB(x, y, src.getRGB(minX + x, minY + y));
            }
        }
        return cropped;
    }

    private static BufferedImage nearestNeighborScale(BufferedImage src, int targetW, int targetH) {
        BufferedImage dest = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        int srcW = src.getWidth();
        int srcH = src.getHeight();

        for (int y = 0; y < targetH; y++) {
            int srcY = Math.min(srcH - 1, (int) (((double) y / targetH) * srcH));
            for (int x = 0; x < targetW; x++) {
                int srcX = Math.min(srcW - 1, (int) (((double) x / targetW) * srcW));
                dest.setRGB(x, y, src.getRGB(srcX, srcY));
            }
        }
        return dest;
    }

    private static BufferedImage toBufferedImage(int[] data, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] dst = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(data, 0, dst, 0, Math.min(data.length, dst.length));
        return img;
    }

    private static int[] extractIntArgb(BufferedImage src) {
        BufferedImage argb = com.pixelart.model.ImageLayer.ensureIntArgb(src);
        return ((java.awt.image.DataBufferInt) argb.getRaster().getDataBuffer()).getData();
    }

    public static BufferedImage areaAverageScale(BufferedImage src, int targetW, int targetH) {
        if (NativeCore.isAvailable()) {
            int[] out = NativeCore.tryAreaAverageScale(extractIntArgb(src), src.getWidth(), src.getHeight(), targetW, targetH);
            if (out != null && out.length == targetW * targetH) return toBufferedImage(out, targetW, targetH);
        }
        return areaAverageScaleJava(src, targetW, targetH);
    }

    public static BufferedImage areaAverageScaleJava(BufferedImage src, int targetW, int targetH) {
        BufferedImage dest = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        int srcW = src.getWidth();
        int srcH = src.getHeight();

        double blockW = (double) srcW / targetW;
        double blockH = (double) srcH / targetH;

        for (int y = 0; y < targetH; y++) {
            int startY = (int) (y * blockH);
            int endY = Math.min(srcH, (int) ((y + 1) * blockH));

            for (int x = 0; x < targetW; x++) {
                int startX = (int) (x * blockW);
                int endX = Math.min(srcW, (int) ((x + 1) * blockW));

                long sumA = 0, sumR = 0, sumG = 0, sumB = 0;
                int count = 0;

                for (int py = startY; py < endY; py++) {
                    for (int px = startX; px < endX; px++) {
                        int argb = src.getRGB(px, py);
                        sumA += (argb >> 24) & 0xFF;
                        sumR += (argb >> 16) & 0xFF;
                        sumG += (argb >> 8) & 0xFF;
                        sumB += argb & 0xFF;
                        count++;
                    }
                }

                if (count > 0) {
                    int avgA = (int) (sumA / count);
                    int avgR = (int) (sumR / count);
                    int avgG = (int) (sumG / count);
                    int avgB = (int) (sumB / count);
                    dest.setRGB(x, y, (avgA << 24) | (avgR << 16) | (avgG << 8) | avgB);
                } else {
                    dest.setRGB(x, y, src.getRGB(Math.min(srcW - 1, startX), Math.min(srcH - 1, startY)));
                }
            }
        }
        return dest;
    }

    /**
     * メディアン（中央値）サンプリング：
     * ブロック内の中間色混ざりを防ぎ、線画や輪郭を滲ませずに縮小します。
     */
    public static BufferedImage medianScale(BufferedImage src, int targetW, int targetH) {
        if (NativeCore.isAvailable()) {
            int[] out = NativeCore.tryMedianScale(extractIntArgb(src), src.getWidth(), src.getHeight(), targetW, targetH);
            if (out != null && out.length == targetW * targetH) return toBufferedImage(out, targetW, targetH);
        }
        return medianScaleJava(src, targetW, targetH);
    }

    public static BufferedImage medianScaleJava(BufferedImage src, int targetW, int targetH) {
        BufferedImage dest = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        double blockW = (double) srcW / targetW;
        double blockH = (double) srcH / targetH;

        int maxBlock = Math.max(4, (int) Math.ceil(blockW) * (int) Math.ceil(blockH));
        int[] aArr = new int[maxBlock];
        int[] rArr = new int[maxBlock];
        int[] gArr = new int[maxBlock];
        int[] bArr = new int[maxBlock];

        for (int y = 0; y < targetH; y++) {
            int startY = (int) (y * blockH);
            int endY = Math.min(srcH, Math.max(startY + 1, (int) ((y + 1) * blockH)));
            for (int x = 0; x < targetW; x++) {
                int startX = (int) (x * blockW);
                int endX = Math.min(srcW, Math.max(startX + 1, (int) ((x + 1) * blockW)));

                // 極端に大きいブロックは等間隔サンプリングで高速化
                int stepY = Math.max(1, (endY - startY) / 16);
                int stepX = Math.max(1, (endX - startX) / 16);
                int count = 0;
                for (int py = startY; py < endY; py += stepY) {
                    for (int px = startX; px < endX; px += stepX) {
                        if (count >= maxBlock) break;
                        int argb = src.getRGB(px, py);
                        aArr[count] = (argb >>> 24) & 0xFF;
                        rArr[count] = (argb >>> 16) & 0xFF;
                        gArr[count] = (argb >>> 8) & 0xFF;
                        bArr[count] = argb & 0xFF;
                        count++;
                    }
                }
                if (count > 0) {
                    java.util.Arrays.sort(aArr, 0, count);
                    java.util.Arrays.sort(rArr, 0, count);
                    java.util.Arrays.sort(gArr, 0, count);
                    java.util.Arrays.sort(bArr, 0, count);
                    int mid = count / 2;
                    dest.setRGB(x, y, (aArr[mid] << 24) | (rArr[mid] << 16) | (gArr[mid] << 8) | bArr[mid]);
                } else {
                    dest.setRGB(x, y, src.getRGB(Math.min(srcW - 1, startX), Math.min(srcH - 1, startY)));
                }
            }
        }
        return dest;
    }

    /**
     * 最頻色（モード）サンプリング：
     * ブロック内で最も多く出現する代表色を採用します。アニメ塗りやフラット画に最適。
     */
    private static BufferedImage modeScale(BufferedImage src, int targetW, int targetH) {
        BufferedImage dest = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        double blockW = (double) srcW / targetW;
        double blockH = (double) srcH / targetH;

        java.util.HashMap<Integer, int[]> buckets = new java.util.HashMap<>();

        for (int y = 0; y < targetH; y++) {
            int startY = (int) (y * blockH);
            int endY = Math.min(srcH, Math.max(startY + 1, (int) ((y + 1) * blockH)));
            for (int x = 0; x < targetW; x++) {
                int startX = (int) (x * blockW);
                int endX = Math.min(srcW, Math.max(startX + 1, (int) ((x + 1) * blockW)));

                buckets.clear();
                int stepY = Math.max(1, (endY - startY) / 16);
                int stepX = Math.max(1, (endX - startX) / 16);
                int transparentCount = 0;
                int totalCount = 0;

                for (int py = startY; py < endY; py += stepY) {
                    for (int px = startX; px < endX; px += stepX) {
                        int argb = src.getRGB(px, py);
                        totalCount++;
                        int a = (argb >>> 24) & 0xFF;
                        if (a < 128) {
                            transparentCount++;
                            continue;
                        }
                        int r = (argb >>> 16) & 0xFF;
                        int g = (argb >>> 8) & 0xFF;
                        int b = argb & 0xFF;
                        // 5bit量子化バケットで近似色をグループ化
                        int key = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
                        int[] acc = buckets.get(key);
                        if (acc == null) {
                            acc = new int[]{1, r, g, b};
                            buckets.put(key, acc);
                        } else {
                            acc[0]++;
                            acc[1] += r;
                            acc[2] += g;
                            acc[3] += b;
                        }
                    }
                }

                if (totalCount == 0 || transparentCount > totalCount / 2 || buckets.isEmpty()) {
                    dest.setRGB(x, y, 0);
                } else {
                    int[] best = null;
                    for (int[] acc : buckets.values()) {
                        if (best == null || acc[0] > best[0]) best = acc;
                    }
                    int r = best[1] / best[0];
                    int g = best[2] / best[0];
                    int b = best[3] / best[0];
                    dest.setRGB(x, y, (0xFF << 24) | (r << 16) | (g << 8) | b);
                }
            }
        }
        return dest;
    }

    /**
     * Lanczos-2 分離可能リサンプリング：
     * 写真や細密イラストのディテールとエッジのキレを残して高精細に縮小します。
     */
    public static BufferedImage lanczosScale(BufferedImage src, int targetW, int targetH) {
        if (NativeCore.isAvailable()) {
            int[] out = NativeCore.tryLanczosScale(extractIntArgb(src), src.getWidth(), src.getHeight(), targetW, targetH);
            if (out != null && out.length == targetW * targetH) return toBufferedImage(out, targetW, targetH);
        }
        return lanczosScaleJava(src, targetW, targetH);
    }

    public static BufferedImage lanczosScaleJava(BufferedImage src, int targetW, int targetH) {
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        double radius = 2.0;

        // 水平パス (srcW x srcH -> targetW x srcH)
        BufferedImage temp = new BufferedImage(targetW, srcH, BufferedImage.TYPE_INT_ARGB);
        double scaleX = (double) srcW / targetW;
        double supportX = Math.max(radius, radius * scaleX);
        double filterScaleX = Math.max(1.0, scaleX);

        for (int x = 0; x < targetW; x++) {
            double center = (x + 0.5) * scaleX - 0.5;
            int left = Math.max(0, (int) Math.floor(center - supportX));
            int right = Math.min(srcW - 1, (int) Math.ceil(center + supportX));
            int len = right - left + 1;
            double[] weights = new double[len];
            double wSum = 0;
            for (int i = 0; i < len; i++) {
                double w = lanczosKernel((left + i - center) / filterScaleX, radius);
                weights[i] = w;
                wSum += w;
            }
            if (wSum == 0) wSum = 1.0;

            for (int y = 0; y < srcH; y++) {
                double a = 0, r = 0, g = 0, b = 0;
                for (int i = 0; i < len; i++) {
                    int argb = src.getRGB(left + i, y);
                    double w = weights[i];
                    a += ((argb >>> 24) & 0xFF) * w;
                    r += ((argb >>> 16) & 0xFF) * w;
                    g += ((argb >>> 8) & 0xFF) * w;
                    b += (argb & 0xFF) * w;
                }
                int ia = Math.max(0, Math.min(255, (int) Math.round(a / wSum)));
                int ir = Math.max(0, Math.min(255, (int) Math.round(r / wSum)));
                int ig = Math.max(0, Math.min(255, (int) Math.round(g / wSum)));
                int ib = Math.max(0, Math.min(255, (int) Math.round(b / wSum)));
                temp.setRGB(x, y, (ia << 24) | (ir << 16) | (ig << 8) | ib);
            }
        }

        // 垂直パス (targetW x srcH -> targetW x targetH)
        BufferedImage dest = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        double scaleY = (double) srcH / targetH;
        double supportY = Math.max(radius, radius * scaleY);
        double filterScaleY = Math.max(1.0, scaleY);

        for (int y = 0; y < targetH; y++) {
            double center = (y + 0.5) * scaleY - 0.5;
            int top = Math.max(0, (int) Math.floor(center - supportY));
            int bottom = Math.min(srcH - 1, (int) Math.ceil(center + supportY));
            int len = bottom - top + 1;
            double[] weights = new double[len];
            double wSum = 0;
            for (int i = 0; i < len; i++) {
                double w = lanczosKernel((top + i - center) / filterScaleY, radius);
                weights[i] = w;
                wSum += w;
            }
            if (wSum == 0) wSum = 1.0;

            for (int x = 0; x < targetW; x++) {
                double a = 0, r = 0, g = 0, b = 0;
                for (int i = 0; i < len; i++) {
                    int argb = temp.getRGB(x, top + i);
                    double w = weights[i];
                    a += ((argb >>> 24) & 0xFF) * w;
                    r += ((argb >>> 16) & 0xFF) * w;
                    g += ((argb >>> 8) & 0xFF) * w;
                    b += (argb & 0xFF) * w;
                }
                int ia = Math.max(0, Math.min(255, (int) Math.round(a / wSum)));
                int ir = Math.max(0, Math.min(255, (int) Math.round(r / wSum)));
                int ig = Math.max(0, Math.min(255, (int) Math.round(g / wSum)));
                int ib = Math.max(0, Math.min(255, (int) Math.round(b / wSum)));
                dest.setRGB(x, y, (ia << 24) | (ir << 16) | (ig << 8) | ib);
            }
        }
        return dest;
    }

    private static double lanczosKernel(double x, double a) {
        if (Math.abs(x) < 1e-7) return 1.0;
        if (Math.abs(x) >= a) return 0.0;
        double px = Math.PI * x;
        return (Math.sin(px) / px) * (Math.sin(px / a) / (px / a));
    }

    private static BufferedImage adjustColorProperties(BufferedImage src, double brightness, double contrast, double saturation) {
        if (Math.abs(brightness) < 0.01 && Math.abs(contrast) < 0.01 && Math.abs(saturation) < 0.01) {
            return src;
        }

        int width = src.getWidth();
        int height = src.getHeight();
        BufferedImage dest = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        double bOffset = brightness * 2.55;
        double cFactor = (259.0 * (contrast + 255.0)) / (255.0 * (259.0 - contrast));
        double sFactor = (saturation + 100.0) / 100.0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = src.getRGB(x, y);
                int a = (argb >> 24) & 0xFF;
                if (a < 10) {
                    dest.setRGB(x, y, 0);
                    continue;
                }

                double r = (argb >> 16) & 0xFF;
                double g = (argb >> 8) & 0xFF;
                double b = argb & 0xFF;

                r += bOffset;
                g += bOffset;
                b += bOffset;

                r = cFactor * (r - 128.0) + 128.0;
                g = cFactor * (g - 128.0) + 128.0;
                b = cFactor * (b - 128.0) + 128.0;

                double gray = 0.299 * r + 0.587 * g + 0.114 * b;
                r = gray + sFactor * (r - gray);
                g = gray + sFactor * (g - gray);
                b = gray + sFactor * (b - gray);

                int finalR = Math.min(255, Math.max(0, (int) Math.round(r)));
                int finalG = Math.min(255, Math.max(0, (int) Math.round(g)));
                int finalB = Math.min(255, Math.max(0, (int) Math.round(b)));

                dest.setRGB(x, y, (a << 24) | (finalR << 16) | (finalG << 8) | finalB);
            }
        }

        return dest;
    }
}
