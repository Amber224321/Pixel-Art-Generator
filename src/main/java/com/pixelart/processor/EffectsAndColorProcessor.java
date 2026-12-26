package com.pixelart.processor;

import com.pixelart.model.ImageLayer;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.*;

/**
 * エフェクトタブ・カラータブ用の高速画像処理ユーティリティ。
 * CRT走査線 / ブルーム発光 / グレイン / 色収差 / 境界グロー / 紙質感 / ドロップシャドウ /
 * 色置換 / パレット自動抽出 / グラデーションマップ / グラデーション描画 を提供します。
 */
public final class EffectsAndColorProcessor {

    private EffectsAndColorProcessor() {}

    /** 1. CRT走査線 */
    public static BufferedImage applyCrtScanlines(BufferedImage src) {
        return applyCrtScanlines(src, 0.35, 2);
    }

    public static BufferedImage applyCrtScanlines(BufferedImage src, double intensity, int pitch) {
        BufferedImage out = ImageLayer.copyImage(src);
        int w = out.getWidth(), h = out.getHeight();
        int[] data = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        int step = Math.max(2, Math.min(8, pitch));
        double factor = 1.0 - Math.max(0.05, Math.min(0.95, intensity));
        double factorB = Math.min(1.0, factor + 0.04);
        for (int y = 0; y < h; y++) {
            if (y % step == step - 1) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int p = data[row + x];
                    int a = (p >>> 24) & 0xFF;
                    if (a == 0) continue;
                    int r = (int) (((p >>> 16) & 0xFF) * factor);
                    int g = (int) (((p >>> 8) & 0xFF) * factor);
                    int b = (int) ((p & 0xFF) * factorB);
                    data[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
        return out;
    }

    /** 2. ブルーム発光（明るい部分をふんわり発光） */
    public static BufferedImage applyBloom(BufferedImage src) {
        int rad = Math.max(2, Math.min(8, Math.min(src.getWidth(), src.getHeight()) / 60));
        return applyBloom(src, 165, 0.55, rad);
    }

    public static BufferedImage applyBloom(BufferedImage src, int lumThreshold, double intensity, int radius) {
        BufferedImage out = ImageLayer.copyImage(src);
        int w = out.getWidth(), h = out.getHeight();
        int[] srcData = ((DataBufferInt) ImageLayer.ensureIntArgb(src).getRaster().getDataBuffer()).getData();
        int[] bright = new int[srcData.length];
        int th = Math.max(40, Math.min(250, lumThreshold));

        for (int i = 0; i < srcData.length; i++) {
            int p = srcData[i];
            int a = (p >>> 24) & 0xFF;
            if (a < 20) continue;
            int r = (p >>> 16) & 0xFF, g = (p >>> 8) & 0xFF, b = p & 0xFF;
            int lum = (r * 299 + g * 587 + b * 114) / 1000;
            if (lum > th) {
                bright[i] = p;
            }
        }

        int rad = Math.max(1, Math.min(16, radius));
        int[] blurred = boxBlurArgb(bright, w, h, rad);
        int[] dst = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        double str = Math.max(0.05, Math.min(1.5, intensity));

        for (int i = 0; i < dst.length; i++) {
            int base = dst[i];
            int glow = blurred[i];
            int ga = (glow >>> 24) & 0xFF;
            if (ga == 0) continue;
            int ba = (base >>> 24) & 0xFF;
            double f = (ga / 255.0) * str;
            int r = clamp((int) (((base >>> 16) & 0xFF) + ((glow >>> 16) & 0xFF) * f));
            int g = clamp((int) (((base >>> 8) & 0xFF) + ((glow >>> 8) & 0xFF) * f));
            int b = clamp((int) ((base & 0xFF) + (glow & 0xFF) * f));
            int a = Math.max(ba, clamp((int) (ga * Math.min(1.0, str * 1.1))));
            dst[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    /** 3. グレイン（レトロフィルムノイズ） */
    public static BufferedImage applyGrain(BufferedImage src) {
        return applyGrain(src, 16, 42L);
    }

    public static BufferedImage applyGrain(BufferedImage src, int strength, long seed) {
        BufferedImage out = ImageLayer.copyImage(src);
        int[] data = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        Random rnd = new Random(seed);
        int s = Math.max(2, Math.min(80, strength));
        int span = s * 2 + 1;
        for (int i = 0; i < data.length; i++) {
            int p = data[i];
            int a = (p >>> 24) & 0xFF;
            if (a == 0) continue;
            int n = rnd.nextInt(span) - s;
            int r = clamp(((p >>> 16) & 0xFF) + n);
            int g = clamp(((p >>> 8) & 0xFF) + n);
            int b = clamp((p & 0xFF) + n);
            data[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    /** 4. 色収差（RGBズレ） */
    public static BufferedImage applyChromaticAberration(BufferedImage src) {
        int shift = Math.max(2, Math.min(10, src.getWidth() / 120));
        return applyChromaticAberration(src, shift);
    }

    public static BufferedImage applyChromaticAberration(BufferedImage src, int shiftPx) {
        BufferedImage in = ImageLayer.ensureIntArgb(src);
        int w = in.getWidth(), h = in.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] s = ((DataBufferInt) in.getRaster().getDataBuffer()).getData();
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        int shift = Math.max(1, Math.min(24, shiftPx));

        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int p = s[row + x];
                int a = (p >>> 24) & 0xFF;
                int xr = Math.min(w - 1, x + shift);
                int xb = Math.max(0, x - shift);
                int pr = s[row + xr];
                int pb = s[row + xb];
                int outA = Math.max(a, Math.max((pr >>> 24) & 0xFF, (pb >>> 24) & 0xFF));
                if (outA == 0) continue;
                int r = (pr >>> 16) & 0xFF;
                int g = (p >>> 8) & 0xFF;
                int b = pb & 0xFF;
                d[row + x] = (outA << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    /** 5. 境界グロー（透過エッジにネオン発光） */
    public static BufferedImage applyEdgeGlow(BufferedImage src, Color glowColor) {
        int rad = Math.max(2, Math.min(10, Math.min(src.getWidth(), src.getHeight()) / 50));
        return applyEdgeGlow(src, glowColor, rad, 0.9);
    }

    public static BufferedImage applyEdgeGlow(BufferedImage src, Color glowColor, int radius, double intensity) {
        BufferedImage in = ImageLayer.ensureIntArgb(src);
        int w = in.getWidth(), h = in.getHeight();
        int[] s = ((DataBufferInt) in.getRaster().getDataBuffer()).getData();
        int gr = glowColor != null ? glowColor.getRed() : 56;
        int gg = glowColor != null ? glowColor.getGreen() : 189;
        int gb = glowColor != null ? glowColor.getBlue() : 248;

        int[] mask = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            int a = (s[i] >>> 24) & 0xFF;
            if (a > 20) mask[i] = (a << 24) | (gr << 16) | (gg << 8) | gb;
        }
        int rad = Math.max(1, Math.min(18, radius));
        int[] blurred = boxBlurArgb(mask, w, h, rad);
        double str = Math.max(0.1, Math.min(1.5, intensity));

        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < d.length; i++) {
            int base = s[i];
            int ba = (base >>> 24) & 0xFF;
            if (ba >= 245) {
                d[i] = base;
            } else {
                int gl = blurred[i];
                int ga = (gl >>> 24) & 0xFF;
                if (ba == 0) {
                    d[i] = (clamp((int) (ga * str)) << 24) | (gr << 16) | (gg << 8) | gb;
                } else {
                    d[i] = base;
                }
            }
        }
        return out;
    }

    /** 6. 紙質感（ヴィンテージペーパー風） */
    public static BufferedImage applyPaperTexture(BufferedImage src) {
        return applyPaperTexture(src, 1.0);
    }

    public static BufferedImage applyPaperTexture(BufferedImage src, double intensity) {
        BufferedImage out = ImageLayer.copyImage(src);
        int w = out.getWidth(), h = out.getHeight();
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        Random rnd = new Random(777L);
        double str = Math.max(0.1, Math.min(2.0, intensity));
        int grainRange = Math.max(2, (int) Math.round(7 * str));
        int warmR = (int) Math.round(6 * str);
        int warmG = (int) Math.round(2 * str);
        int warmB = (int) Math.round(-6 * str);
        for (int y = 0; y < h; y++) {
            int fiber = ((y % 7 == 0) ? (int) Math.round(5 * str) : 0);
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int p = d[row + x];
                int a = (p >>> 24) & 0xFF;
                if (a == 0) continue;
                int grain = rnd.nextInt(grainRange * 2 + 1) - grainRange + fiber;
                int r = clamp(((p >>> 16) & 0xFF) + grain + warmR);
                int g = clamp(((p >>> 8) & 0xFF) + grain + warmG);
                int b = clamp((p & 0xFF) + grain + warmB);
                d[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    /** 7. ドロップシャドウ（透過要素の後ろに立体影） */
    public static BufferedImage applyDropShadow(BufferedImage src) {
        int off = Math.max(3, Math.min(14, Math.min(src.getWidth(), src.getHeight()) / 45));
        return applyDropShadow(src, Color.BLACK, off, off, Math.max(2, off / 2), 0.55);
    }

    public static BufferedImage applyDropShadow(BufferedImage src, Color shadowColor, int offsetX, int offsetY, int blurRadius, double opacity) {
        BufferedImage in = ImageLayer.ensureIntArgb(src);
        int w = in.getWidth(), h = in.getHeight();
        int[] s = ((DataBufferInt) in.getRaster().getDataBuffer()).getData();
        int[] shadow = new int[s.length];
        int sr = shadowColor != null ? shadowColor.getRed() : 0;
        int sg = shadowColor != null ? shadowColor.getGreen() : 0;
        int sb = shadowColor != null ? shadowColor.getBlue() : 0;
        int rgb = (sr << 16) | (sg << 8) | sb;
        double op = Math.max(0.05, Math.min(1.0, opacity));

        for (int y = 0; y < h; y++) {
            int sy = y - offsetY;
            if (sy < 0 || sy >= h) continue;
            for (int x = 0; x < w; x++) {
                int sx = x - offsetX;
                if (sx < 0 || sx >= w) continue;
                int a = (s[sy * w + sx] >>> 24) & 0xFF;
                if (a > 10) {
                    shadow[y * w + x] = (clamp((int) (a * op)) << 24) | rgb;
                }
            }
        }
        if (blurRadius > 0) {
            shadow = boxBlurArgb(shadow, w, h, Math.min(16, blurRadius));
        }

        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        System.arraycopy(shadow, 0, d, 0, d.length);
        Graphics2D g = out.createGraphics();
        g.drawImage(in, 0, 0, null);
        g.dispose();
        return out;
    }

    /** カラー置換（特定色を別色へ一括置換） */
    public static BufferedImage replaceColor(BufferedImage src, int targetRgb, int newRgb, int tolerancePct) {
        BufferedImage out = ImageLayer.copyImage(src);
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        int tr = (targetRgb >>> 16) & 0xFF, tg = (targetRgb >>> 8) & 0xFF, tb = targetRgb & 0xFF;
        double maxDist = (Math.max(0, Math.min(100, tolerancePct)) / 100.0) * 441.673;
        int nr = (newRgb >>> 16) & 0xFF, ng = (newRgb >>> 8) & 0xFF, nb = newRgb & 0xFF;

        for (int i = 0; i < d.length; i++) {
            int p = d[i];
            int a = (p >>> 24) & 0xFF;
            if (a == 0) continue;
            int dr = ((p >>> 16) & 0xFF) - tr;
            int dg = ((p >>> 8) & 0xFF) - tg;
            int db = (p & 0xFF) - tb;
            if (Math.sqrt(dr * dr + dg * dg + db * db) <= maxDist) {
                d[i] = (a << 24) | (nr << 16) | (ng << 8) | nb;
            }
        }
        return out;
    }

    /** 画像から代表的な使用色パレットを自動抽出（最大maxColors色） */
    public static List<Integer> extractPalette(BufferedImage src, int maxColors) {
        BufferedImage in = ImageLayer.ensureIntArgb(src);
        int[] d = ((DataBufferInt) in.getRaster().getDataBuffer()).getData();
        int step = Math.max(1, d.length / 20000);
        Map<Integer, Integer> freq = new HashMap<>();
        for (int i = 0; i < d.length; i += step) {
            int p = d[i];
            if (((p >>> 24) & 0xFF) < 64) continue;
            // 量子化して代表色を集計
            int r = ((p >>> 16) & 0xF8);
            int g = ((p >>> 8) & 0xF8);
            int b = (p & 0xF8);
            int key = (r << 16) | (g << 8) | b;
            freq.merge(key, 1, Integer::sum);
        }
        List<Map.Entry<Integer, Integer>> sorted = new ArrayList<>(freq.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        List<Integer> palette = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : sorted) {
            int rgb = e.getKey();
            boolean tooClose = false;
            for (int existing : palette) {
                int dr = ((rgb >>> 16) & 0xFF) - ((existing >>> 16) & 0xFF);
                int dg = ((rgb >>> 8) & 0xFF) - ((existing >>> 8) & 0xFF);
                int db = (rgb & 0xFF) - (existing & 0xFF);
                if (dr * dr + dg * dg + db * db < 900) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) {
                palette.add(rgb);
                if (palette.size() >= maxColors) break;
            }
        }
        return palette;
    }

    /** グラデーションマップ（輝度を2色グラデーションへマッピング） */
    public static BufferedImage applyGradientMap(BufferedImage src, int darkRgb, int lightRgb) {
        BufferedImage out = ImageLayer.copyImage(src);
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        int r0 = (darkRgb >>> 16) & 0xFF, g0 = (darkRgb >>> 8) & 0xFF, b0 = darkRgb & 0xFF;
        int r1 = (lightRgb >>> 16) & 0xFF, g1 = (lightRgb >>> 8) & 0xFF, b1 = lightRgb & 0xFF;

        for (int i = 0; i < d.length; i++) {
            int p = d[i];
            int a = (p >>> 24) & 0xFF;
            if (a == 0) continue;
            double lum = (((p >>> 16) & 0xFF) * 0.299 + ((p >>> 8) & 0xFF) * 0.587 + (p & 0xFF) * 0.114) / 255.0;
            int r = clamp((int) Math.round(r0 + (r1 - r0) * lum));
            int g = clamp((int) Math.round(g0 + (g1 - g0) * lum));
            int b = clamp((int) Math.round(b0 + (b1 - b0) * lum));
            d[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    /** 通常／ディザーグラデーション描画 */
    public static void drawGradient(BufferedImage img, int x0, int y0, int x1, int y1,
                                    int rgbStart, int rgbEnd, boolean dither, boolean[][] selectionMask) {
        int w = img.getWidth(), h = img.getHeight();
        int[] d = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        double dx = x1 - x0, dy = y1 - y0;
        double lenSq = Math.max(1.0, dx * dx + dy * dy);
        int r0 = (rgbStart >>> 16) & 0xFF, g0 = (rgbStart >>> 8) & 0xFF, b0 = rgbStart & 0xFF;
        int r1 = (rgbEnd >>> 16) & 0xFF, g1 = (rgbEnd >>> 8) & 0xFF, b1 = rgbEnd & 0xFF;
        int[][] bayer4 = {
            {0, 8, 2, 10},
            {12, 4, 14, 6},
            {3, 11, 1, 9},
            {15, 7, 13, 5}
        };

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (selectionMask != null && !selectionMask[y][x]) continue;
                double t = ((x - x0) * dx + (y - y0) * dy) / lenSq;
                t = Math.max(0.0, Math.min(1.0, t));
                if (dither) {
                    double threshold = (bayer4[y & 3][x & 3] + 0.5) / 16.0;
                    boolean pickEnd = t > threshold;
                    d[y * w + x] = (0xFF << 24) | (pickEnd ? (rgbEnd & 0xFFFFFF) : (rgbStart & 0xFFFFFF));
                } else {
                    int r = clamp((int) Math.round(r0 + (r1 - r0) * t));
                    int g = clamp((int) Math.round(g0 + (g1 - g0) * t));
                    int b = clamp((int) Math.round(b0 + (b1 - b0) * t));
                    d[y * w + x] = (0xFF << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
    }

    private static int[] boxBlurArgb(int[] src, int w, int h, int radius) {
        // Rust ネイティブコア（並列処理）が利用可能なら優先使用
        if (NativeCore.isAvailable()) {
            int[] nativeOut = NativeCore.tryBoxBlurArgb(src, w, h, radius);
            if (nativeOut != null && nativeOut.length == src.length) {
                return nativeOut;
            }
        }
        return boxBlurArgbJava(src, w, h, radius);
    }

    public static int[] boxBlurArgbJava(int[] src, int w, int h, int radius) {
        int[] tmp = new int[src.length];
        int[] dst = new int[src.length];
        int span = radius * 2 + 1;
        // 横パス
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = src[row + Math.max(0, Math.min(w - 1, k))];
                sa += (p >>> 24) & 0xFF; sr += (p >>> 16) & 0xFF; sg += (p >>> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[row + x] = ((sa / span) << 24) | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
                int pOut = src[row + Math.max(0, x - radius)];
                int pIn = src[row + Math.min(w - 1, x + radius + 1)];
                sa += ((pIn >>> 24) & 0xFF) - ((pOut >>> 24) & 0xFF);
                sr += ((pIn >>> 16) & 0xFF) - ((pOut >>> 16) & 0xFF);
                sg += ((pIn >>> 8) & 0xFF) - ((pOut >>> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        // 縦パス
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = tmp[Math.max(0, Math.min(h - 1, k)) * w + x];
                sa += (p >>> 24) & 0xFF; sr += (p >>> 16) & 0xFF; sg += (p >>> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = ((sa / span) << 24) | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
                int pOut = tmp[Math.max(0, y - radius) * w + x];
                int pIn = tmp[Math.min(h - 1, y + radius + 1) * w + x];
                sa += ((pIn >>> 24) & 0xFF) - ((pOut >>> 24) & 0xFF);
                sr += ((pIn >>> 16) & 0xFF) - ((pOut >>> 16) & 0xFF);
                sg += ((pIn >>> 8) & 0xFF) - ((pOut >>> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        return dst;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}
