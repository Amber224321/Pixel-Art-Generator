package com.pixelart.processor;

import com.pixelart.model.ImageEditConfig;
import com.pixelart.model.ImageLayer;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * 元画像に対する高速・非破壊の画像編集エンジン。
 * DataBufferInt 配列への直接アクセスと「未変更ステージの完全スキップ」により
 * 編集を行わない場合のオーバーヘッドをゼロに抑えています。
 */
public final class ImageEditProcessor {

    private ImageEditProcessor() {}

    /**
     * ジオメトリ変形 + 色調補正 + フィルターを順に適用します。
     */
    public static BufferedImage process(BufferedImage source, ImageEditConfig cfg) {
        if (source == null) return null;
        if (cfg == null) return source;

        BufferedImage current = ImageLayer.ensureIntArgb(source);

        // 1. 回転・反転・傾き補正
        if (cfg.hasGeometryTransform()) {
            current = applyGeometry(current, cfg);
        }

        // 2. 色調補正（1パス高速処理）
        if (cfg.hasColorAdjustments()) {
            current = applyColorAdjustments(current, cfg);
        }

        // 3. フィルター（有効なものだけ実行）
        if (cfg.hasFilters()) {
            if (cfg.getDenoiseStrength() > 0.5) {
                current = applyEdgePreservingDenoise(current, cfg.getDenoiseStrength() / 100.0);
            }
            if (cfg.getGaussianBlur() > 0.1) {
                current = applyFastBlur(current, (int) Math.max(1, Math.round(cfg.getGaussianBlur())));
            }
            if (cfg.getSharpenStrength() > 0.5) {
                current = applySharpen(current, cfg.getSharpenStrength() / 100.0);
            }
            if (cfg.getChromaticAberration() > 0.1) {
                current = applyChromaticAberration(current, (int) Math.max(1, Math.round(cfg.getChromaticAberration())));
            }
            if (cfg.getVignetteStrength() > 0.5) {
                current = applyVignette(current, cfg.getVignetteStrength() / 100.0);
            }
            if (cfg.getScanlineStrength() > 0.5) {
                current = applyScanlines(current, cfg.getScanlineStrength() / 100.0);
            }
        }

        return current;
    }

    /**
     * 通常画像編集モード（Pixel化OFF時）にも明るさ・コントラスト・彩度を適用するための高速ヘルパー。
     */
    public static BufferedImage applyBasicBCS(BufferedImage src, double brightness, double contrast, double saturation) {
        if (src == null) return null;
        if (Math.abs(brightness) < 0.05 && Math.abs(contrast) < 0.05 && Math.abs(saturation) < 0.05) {
            return src;
        }
        BufferedImage argbSrc = ImageLayer.ensureIntArgb(src);
        int w = argbSrc.getWidth();
        int h = argbSrc.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        int[] in = ((DataBufferInt) argbSrc.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        double bOffset = brightness * 2.55;
        double cFactor = (259.0 * (contrast + 255.0)) / (255.0 * (259.0 - contrast));
        double sFactor = (saturation + 100.0) / 100.0;

        for (int i = 0; i < in.length; i++) {
            int p = in[i];
            int a = (p >>> 24) & 0xFF;
            if (a == 0) { out[i] = 0; continue; }

            double r = ((p >>> 16) & 0xFF) + bOffset;
            double g = ((p >>> 8) & 0xFF) + bOffset;
            double b = (p & 0xFF) + bOffset;

            r = cFactor * (r - 128.0) + 128.0;
            g = cFactor * (g - 128.0) + 128.0;
            b = cFactor * (b - 128.0) + 128.0;

            double gray = 0.299 * r + 0.587 * g + 0.114 * b;
            r = gray + sFactor * (r - gray);
            g = gray + sFactor * (g - gray);
            b = gray + sFactor * (b - gray);

            out[i] = (a << 24) | (clamp((int) Math.round(r)) << 16) | (clamp((int) Math.round(g)) << 8) | clamp((int) Math.round(b));
        }
        return dest;
    }

    private static BufferedImage applyGeometry(BufferedImage src, ImageEditConfig cfg) {
        int w = src.getWidth();
        int h = src.getHeight();
        double totalDeg = cfg.getRotation90() + cfg.getFineAngle();
        double rad = Math.toRadians(totalDeg);

        double sin = Math.abs(Math.sin(rad));
        double cos = Math.abs(Math.cos(rad));
        int newW = Math.max(1, (int) Math.round(w * cos + h * sin));
        int newH = Math.max(1, (int) Math.round(w * sin + h * cos));

        BufferedImage dest = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dest.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        AffineTransform tx = new AffineTransform();
        tx.translate(newW / 2.0, newH / 2.0);
        if (Math.abs(totalDeg) > 0.01) {
            tx.rotate(rad);
        }
        double sx = cfg.isFlipHorizontal() ? -1.0 : 1.0;
        double sy = cfg.isFlipVertical() ? -1.0 : 1.0;
        if (sx < 0 || sy < 0) {
            tx.scale(sx, sy);
        }
        tx.translate(-w / 2.0, -h / 2.0);
        g.drawImage(src, tx, null);
        g.dispose();
        return dest;
    }

    private static BufferedImage applyColorAdjustments(BufferedImage src, ImageEditConfig cfg) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        // 256要素のトーンLUTを事前計算（露光量・ガンマ・シャドウ・ハイライトを O(1) 参照化）
        double expMul = Math.pow(2.0, cfg.getExposure() / 50.0);
        double invGamma = 1.0 / cfg.getGamma();
        double shd = cfg.getShadows() / 100.0;
        double hlt = cfg.getHighlights() / 100.0;

        int[] toneLut = new int[256];
        for (int i = 0; i < 256; i++) {
            double v = (i / 255.0) * expMul;
            v = Math.max(0.0, Math.min(1.0, v));
            v = Math.pow(v, invGamma);
            // シャドウ（暗部ほど効く） & ハイライト（明部ほど効く）
            double shadowWeight = (1.0 - v) * (1.0 - v);
            double highlightWeight = v * v;
            v = v + shd * 0.35 * shadowWeight + hlt * 0.35 * highlightWeight;
            toneLut[i] = clamp((int) Math.round(v * 255.0));
        }

        double temp = cfg.getTemperature() * 0.6;
        double tint = cfg.getTint() * 0.5;
        boolean doHue = Math.abs(cfg.getHueShift()) > 0.05;
        float hueDelta = (float) (cfg.getHueShift() / 360.0);
        int posterize = cfg.getPosterizeLevels();
        ImageEditConfig.ColorEffect effect = cfg.getColorEffect();
        float[] hsb = new float[3];

        for (int i = 0; i < in.length; i++) {
            int p = in[i];
            int a = (p >>> 24) & 0xFF;
            if (a == 0) { out[i] = 0; continue; }

            int r = toneLut[(p >>> 16) & 0xFF];
            int g = toneLut[(p >>> 8) & 0xFF];
            int b = toneLut[p & 0xFF];

            // 色温度 & ティント
            if (temp != 0.0 || tint != 0.0) {
                r = clamp((int) Math.round(r + temp + tint * 0.4));
                g = clamp((int) Math.round(g - tint * 0.6));
                b = clamp((int) Math.round(b - temp + tint * 0.4));
            }

            // 色相シフト
            if (doHue) {
                java.awt.Color.RGBtoHSB(r, g, b, hsb);
                float nh = (hsb[0] + hueDelta) % 1.0f;
                if (nh < 0) nh += 1.0f;
                int rgb = java.awt.Color.HSBtoRGB(nh, hsb[1], hsb[2]);
                r = (rgb >>> 16) & 0xFF;
                g = (rgb >>> 8) & 0xFF;
                b = rgb & 0xFF;
            }

            // ポスタリゼーション
            if (posterize >= 2) {
                double step = 255.0 / (posterize - 1);
                r = clamp((int) (Math.round(r / step) * step));
                g = clamp((int) (Math.round(g / step) * step));
                b = clamp((int) (Math.round(b / step) * step));
            }

            // カラーエフェクト
            if (effect == ImageEditConfig.ColorEffect.GRAYSCALE) {
                int gray = clamp((int) Math.round(0.299 * r + 0.587 * g + 0.114 * b));
                r = g = b = gray;
            } else if (effect == ImageEditConfig.ColorEffect.SEPIA) {
                int nr = clamp((int) Math.round(r * 0.393 + g * 0.769 + b * 0.189));
                int ng = clamp((int) Math.round(r * 0.349 + g * 0.686 + b * 0.168));
                int nb = clamp((int) Math.round(r * 0.272 + g * 0.534 + b * 0.131));
                r = nr; g = ng; b = nb;
            } else if (effect == ImageEditConfig.ColorEffect.INVERT) {
                r = 255 - r;
                g = 255 - g;
                b = 255 - b;
            }

            out[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }

        return dest;
    }

    /**
     * 高速エッジ保持ノイズ除去（3x3 簡易バイラテラルフィルタ）。
     * 輪郭（色差が大きい隣接ピクセル）を保ちつつ平坦領域のノイズを平滑化します。
     */
    public static BufferedImage applyEdgePreservingDenoise(BufferedImage src, double strength) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        if (NativeCore.isAvailable()) {
            int[] nativeOut = NativeCore.tryEdgePreservingDenoise(in, w, h, strength);
            if (nativeOut != null && nativeOut.length == in.length) {
                BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();
                System.arraycopy(nativeOut, 0, out, 0, nativeOut.length);
                return dest;
            }
        }
        return applyEdgePreservingDenoiseJava(src, strength);
    }

    public static BufferedImage applyEdgePreservingDenoiseJava(BufferedImage src, double strength) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        double sigmaColor = 18.0 + strength * 55.0;
        double invTwoSigmaSq = 1.0 / (2.0 * sigmaColor * sigmaColor);

        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int center = in[row + x];
                int ca = (center >>> 24) & 0xFF;
                if (ca == 0) { out[row + x] = 0; continue; }

                int cr = (center >>> 16) & 0xFF;
                int cg = (center >>> 8) & 0xFF;
                int cb = center & 0xFF;

                double sumR = cr, sumG = cg, sumB = cb, wSum = 1.0;

                int y0 = Math.max(0, y - 1), y1 = Math.min(h - 1, y + 1);
                int x0 = Math.max(0, x - 1), x1 = Math.min(w - 1, x + 1);

                for (int ny = y0; ny <= y1; ny++) {
                    int nRow = ny * w;
                    for (int nx = x0; nx <= x1; nx++) {
                        if (nx == x && ny == y) continue;
                        int np = in[nRow + nx];
                        if (((np >>> 24) & 0xFF) < 10) continue;
                        int nr = (np >>> 16) & 0xFF;
                        int ng = (np >>> 8) & 0xFF;
                        int nb = np & 0xFF;
                        int dr = nr - cr, dg = ng - cg, db = nb - cb;
                        double distSq = dr * dr + dg * dg + db * db;
                        double weight = Math.exp(-distSq * invTwoSigmaSq) * strength;
                        sumR += nr * weight;
                        sumG += ng * weight;
                        sumB += nb * weight;
                        wSum += weight;
                    }
                }
                int rr = clamp((int) Math.round(sumR / wSum));
                int rg = clamp((int) Math.round(sumG / wSum));
                int rb = clamp((int) Math.round(sumB / wSum));
                out[row + x] = (ca << 24) | (rr << 16) | (rg << 8) | rb;
            }
        }
        return dest;
    }

    /**
     * 分離可能スライディングウィンドウによる O(N) 高速ガウス近似ぼかし（2パス）。
     */
    public static BufferedImage applyFastBlur(BufferedImage src, int radius) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        if (NativeCore.isAvailable()) {
            int[] nativeOut = NativeCore.tryBoxBlurArgb(in, w, h, radius);
            if (nativeOut != null && nativeOut.length == in.length) {
                BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();
                System.arraycopy(nativeOut, 0, out, 0, nativeOut.length);
                return dest;
            }
        }
        return applyFastBlurJava(src, radius);
    }

    public static BufferedImage applyFastBlurJava(BufferedImage src, int radius) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] tmp = new int[w * h];
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        int div = radius * 2 + 1;

        // 水平パス
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = in[row + Math.max(0, Math.min(w - 1, k))];
                sa += (p >>> 24) & 0xFF;
                sr += (p >>> 16) & 0xFF;
                sg += (p >>> 8) & 0xFF;
                sb += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[row + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int pOut = in[row + Math.max(0, x - radius)];
                int pIn = in[row + Math.min(w - 1, x + radius + 1)];
                sa += ((pIn >>> 24) & 0xFF) - ((pOut >>> 24) & 0xFF);
                sr += ((pIn >>> 16) & 0xFF) - ((pOut >>> 16) & 0xFF);
                sg += ((pIn >>> 8) & 0xFF) - ((pOut >>> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }

        // 垂直パス
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = tmp[Math.max(0, Math.min(h - 1, k)) * w + x];
                sa += (p >>> 24) & 0xFF;
                sr += (p >>> 16) & 0xFF;
                sg += (p >>> 8) & 0xFF;
                sb += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int pOut = tmp[Math.max(0, y - radius) * w + x];
                int pIn = tmp[Math.min(h - 1, y + radius + 1) * w + x];
                sa += ((pIn >>> 24) & 0xFF) - ((pOut >>> 24) & 0xFF);
                sr += ((pIn >>> 16) & 0xFF) - ((pOut >>> 16) & 0xFF);
                sg += ((pIn >>> 8) & 0xFF) - ((pOut >>> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        return dest;
    }

    private static BufferedImage applySharpen(BufferedImage src, double strength) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();
        double amt = strength * 1.4;

        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = in[row + x];
                int a = (c >>> 24) & 0xFF;
                if (a == 0 || x == 0 || x == w - 1 || y == 0 || y == h - 1) {
                    out[row + x] = c;
                    continue;
                }
                int up = in[(y - 1) * w + x];
                int dn = in[(y + 1) * w + x];
                int lt = in[row + x - 1];
                int rt = in[row + x + 1];

                int cr = (c >>> 16) & 0xFF, cg = (c >>> 8) & 0xFF, cb = c & 0xFF;
                int avgR = (((up >>> 16) & 0xFF) + ((dn >>> 16) & 0xFF) + ((lt >>> 16) & 0xFF) + ((rt >>> 16) & 0xFF)) >> 2;
                int avgG = (((up >>> 8) & 0xFF) + ((dn >>> 8) & 0xFF) + ((lt >>> 8) & 0xFF) + ((rt >>> 8) & 0xFF)) >> 2;
                int avgB = ((up & 0xFF) + (dn & 0xFF) + (lt & 0xFF) + (rt & 0xFF)) >> 2;

                int rr = clamp((int) Math.round(cr + (cr - avgR) * amt));
                int rg = clamp((int) Math.round(cg + (cg - avgG) * amt));
                int rb = clamp((int) Math.round(cb + (cb - avgB) * amt));
                out[row + x] = (a << 24) | (rr << 16) | (rg << 8) | rb;
            }
        }
        return dest;
    }

    private static BufferedImage applyChromaticAberration(BufferedImage src, int shift) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int p = in[row + x];
                int a = (p >>> 24) & 0xFF;
                int r = (in[row + Math.max(0, x - shift)] >>> 16) & 0xFF;
                int g = (p >>> 8) & 0xFF;
                int b = in[row + Math.min(w - 1, x + shift)] & 0xFF;
                out[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return dest;
    }

    private static BufferedImage applyVignette(BufferedImage src, double strength) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        double cx = w / 2.0;
        double cy = h / 2.0;
        double maxDistSq = cx * cx + cy * cy;

        for (int y = 0; y < h; y++) {
            double dy = y - cy;
            double dySq = dy * dy;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int p = in[row + x];
                int a = (p >>> 24) & 0xFF;
                if (a == 0) { out[row + x] = 0; continue; }
                double dx = x - cx;
                double distRatio = (dx * dx + dySq) / maxDistSq;
                double factor = Math.max(0.0, 1.0 - distRatio * strength * 0.85);
                int r = clamp((int) Math.round(((p >>> 16) & 0xFF) * factor));
                int g = clamp((int) Math.round(((p >>> 8) & 0xFF) * factor));
                int b = clamp((int) Math.round((p & 0xFF) * factor));
                out[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return dest;
    }

    private static BufferedImage applyScanlines(BufferedImage src, double strength) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dest = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] in = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] out = ((DataBufferInt) dest.getRaster().getDataBuffer()).getData();

        double darken = 1.0 - strength * 0.55;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            boolean darkLine = (y % 2 == 1);
            if (!darkLine) {
                System.arraycopy(in, row, out, row, w);
            } else {
                for (int x = 0; x < w; x++) {
                    int p = in[row + x];
                    int a = (p >>> 24) & 0xFF;
                    int r = (int) (((p >>> 16) & 0xFF) * darken);
                    int g = (int) (((p >>> 8) & 0xFF) * darken);
                    int b = (int) ((p & 0xFF) * darken);
                    out[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
        return dest;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
