package com.pixelart.processor;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * アニメーションGIF用のシームレスループ・エフェクトレイヤー（全10種）を生成するジェネレーター。
 */
public final class EffectLayerGenerator {

    public enum EffectType {
        RAIN("雨 (Rain)"),
        SNOW("雪 (Snow)"),
        CLOUDS("流れる雲 (Clouds)"),
        MIST("薄霧 / モヤ (Mist)"),
        PETALS("花びら / 落ち葉 (Petals)"),
        EMBERS("火の粉 / ホタル (Embers)"),
        BUBBLES("泡 / 水中バブル (Bubbles)"),
        SPARKLE("キラキラ (Sparkle)"),
        SPEED_LINES("スピード線 / 集中線"),
        SCANLINE_GLITCH("走査線 / グリッチ");

        private final String displayName;
        EffectType(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum Region {
        FULL("画面全体"),
        TOP_HALF("上半分のみ (空・雲向け)"),
        BOTTOM_HALF("下半分のみ (霧・火の粉向け)");

        private final String displayName;
        Region(String displayName) { this.displayName = displayName; }
        @Override public String toString() { return displayName; }
    }

    public static final class EffectParams {
        public EffectType type = EffectType.RAIN;
        public int frameCount = 4;        // 2 ～ 12
        public int density = 50;          // 10 ～ 100
        public int angleDeg = -15;        // -60 ～ +60
        public boolean directionRight = true; // 雲・霧・横スピード線の向き
        public boolean radialSpeedLines = true; // スピード線：集中線 or 横線
        public int lengthPct = 50;        // 10 ～ 100 (線の長さ)
        public int sizePct = 50;          // 10 ～ 100 (太さ・粒の大きさ)
        public int opacityPct = 80;       // 10 ～ 100
        public Region region = Region.FULL;
        public boolean twoToneCloud = true;
        public Color color = new Color(224, 242, 254);
        public long seed = 101L;
    }

    private EffectLayerGenerator() {}

    public static List<BufferedImage> generate(EffectParams p, int width, int height) {
        int frames = Math.max(2, Math.min(24, p.frameCount));
        int w = Math.max(1, width);
        int h = Math.max(1, height);

        return switch (p.type) {
            case RAIN -> generateRain(w, h, frames, p);
            case SNOW -> generateSnow(w, h, frames, p);
            case CLOUDS -> generateClouds(w, h, frames, p);
            case MIST -> generateMist(w, h, frames, p);
            case PETALS -> generatePetals(w, h, frames, p);
            case EMBERS -> generateEmbers(w, h, frames, p);
            case BUBBLES -> generateBubbles(w, h, frames, p);
            case SPARKLE -> generateSparkle(w, h, frames, p);
            case SPEED_LINES -> generateSpeedLines(w, h, frames, p);
            case SCANLINE_GLITCH -> generateScanlineGlitch(w, h, frames, p);
        };
    }

    private static int[] regionBoundsY(int h, Region region) {
        return switch (region) {
            case TOP_HALF -> new int[]{0, Math.max(1, h / 2)};
            case BOTTOM_HALF -> new int[]{h / 2, h};
            default -> new int[]{0, h};
        };
    }

    private static Color withAlpha(Color c, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    // 1. 雨 (角度・長さ・太さ・不透明度・エリア対応)
    private static List<BufferedImage> generateRain(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int dropCount = Math.max(10, (w * rh) / Math.max(600, 12500 - p.density * 110));
        double[] bx = new double[dropCount];
        double[] by = new double[dropCount];
        double[] lenMul = new double[dropCount];
        double[] alphaMul = new double[dropCount];

        for (int i = 0; i < dropCount; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = rand.nextDouble() * rh;
            lenMul[i] = 0.65 + rand.nextDouble() * 0.7;
            alphaMul[i] = 0.55 + rand.nextDouble() * 0.45;
        }

        double rad = Math.toRadians(p.angleDeg);
        double sinA = Math.sin(rad);
        double cosA = Math.cos(rad);
        double baseLen = Math.max(4, h * (0.02 + 0.14 * (p.lengthPct / 100.0)));
        float strokeW = (float) Math.max(1.0, (w / 320.0) * (0.5 + 2.5 * (p.sizePct / 100.0)));
        double maxAlpha = 255.0 * (p.opacityPct / 100.0);

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);
            g.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            double phase = (double) f / frames;
            double dyShift = phase * rh;
            double dxShift = dyShift * Math.tan(rad);

            for (int i = 0; i < dropCount; i++) {
                double x = (bx[i] + dxShift) % w;
                if (x < 0) x += w;
                double y = yr[0] + ((by[i] + dyShift) % rh);
                double l = baseLen * lenMul[i];
                double ex = x + sinA * l;
                double ey = y + cosA * l;

                g.setColor(withAlpha(p.color, (int) Math.round(maxAlpha * alphaMul[i])));
                g.drawLine((int) Math.round(x), (int) Math.round(y), (int) Math.round(ex), (int) Math.round(ey));
                if (ey > yr[1]) {
                    g.drawLine((int) Math.round(x), (int) Math.round(y - rh), (int) Math.round(ex), (int) Math.round(ey - rh));
                }
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 2. 雪
    private static List<BufferedImage> generateSnow(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 11);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int count = Math.max(12, (w * rh) / Math.max(700, 14500 - p.density * 125));
        double[] bx = new double[count], by = new double[count], rMul = new double[count], swayP = new double[count];
        for (int i = 0; i < count; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = rand.nextDouble() * rh;
            rMul[i] = 0.55 + rand.nextDouble() * 0.9;
            swayP[i] = rand.nextDouble() * Math.PI * 2;
        }

        double baseR = Math.max(1.2, (w / 140.0) * (0.4 + 1.8 * (p.sizePct / 100.0)));
        double tanA = Math.tan(Math.toRadians(p.angleDeg));
        int alpha = (int) Math.round(230 * (p.opacityPct / 100.0));

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);
            g.setColor(withAlpha(p.color, alpha));

            double phase = (double) f / frames;
            double dy = phase * rh;
            double windDx = dy * tanA;

            for (int i = 0; i < count; i++) {
                double sway = Math.sin(phase * Math.PI * 2 + swayP[i]) * (baseR * 2.2);
                double x = (bx[i] + windDx + sway) % w;
                if (x < 0) x += w;
                double y = yr[0] + ((by[i] + dy) % rh);
                int d = Math.max(2, (int) Math.round(baseR * rMul[i] * 2));
                g.fillOval((int) Math.round(x - d / 2.0), (int) Math.round(y - d / 2.0), d, d);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 3. 流れる雲 (単色 / 2トーン立体影・方向・エリア対応)
    private static List<BufferedImage> generateClouds(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 22);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int cloudCount = Math.max(2, 2 + (p.density / 14));
        double[] bx = new double[cloudCount];
        double[] by = new double[cloudCount];
        double[] cw = new double[cloudCount];
        double[] ch = new double[cloudCount];

        double sizeScale = 0.5 + 1.4 * (p.sizePct / 100.0);
        for (int i = 0; i < cloudCount; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = yr[0] + rand.nextDouble() * Math.max(1, rh * 0.72);
            cw[i] = w * (0.14 + rand.nextDouble() * 0.16) * sizeScale;
            ch[i] = cw[i] * (0.36 + rand.nextDouble() * 0.14);
        }

        int mainAlpha = (int) Math.round(235 * (p.opacityPct / 100.0));
        Color mainCol = withAlpha(p.color, mainAlpha);
        Color shadowCol = new Color(
            Math.max(0, (int) (p.color.getRed() * 0.78)),
            Math.max(0, (int) (p.color.getGreen() * 0.80)),
            Math.max(0, (int) (p.color.getBlue() * 0.86)),
            mainAlpha
        );

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);

            double phase = (double) f / frames;
            double dx = (p.directionRight ? 1.0 : -1.0) * phase * w;

            for (int i = 0; i < cloudCount; i++) {
                double x = (bx[i] + dx) % w;
                if (x < 0) x += w;
                // シームレスラップ用に -w, 0, +w に描画
                drawPuffyCloud(g, x, by[i], cw[i], ch[i], mainCol, shadowCol, p.twoToneCloud);
                if (x + cw[i] > w) {
                    drawPuffyCloud(g, x - w, by[i], cw[i], ch[i], mainCol, shadowCol, p.twoToneCloud);
                }
                if (x - cw[i] < 0) {
                    drawPuffyCloud(g, x + w, by[i], cw[i], ch[i], mainCol, shadowCol, p.twoToneCloud);
                }
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    private static void drawPuffyCloud(Graphics2D g, double x, double y, double cw, double ch,
                                       Color mainCol, Color shadowCol, boolean twoTone) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        int iw = Math.max(8, (int) Math.round(cw));
        int ih = Math.max(4, (int) Math.round(ch));

        if (twoTone) {
            g.setColor(shadowCol);
            int sy = Math.max(2, ih / 6);
            g.fillOval(ix, iy + ih / 3 + sy, (int) (iw * 0.45), (int) (ih * 0.65));
            g.fillOval(ix + (int) (iw * 0.22), iy + sy, (int) (iw * 0.52), (int) (ih * 0.9));
            g.fillOval(ix + (int) (iw * 0.52), iy + ih / 4 + sy, (int) (iw * 0.48), (int) (ih * 0.72));
            g.fillRoundRect(ix + iw / 8, iy + ih / 2 + sy, (int) (iw * 0.76), (int) (ih * 0.48), ih / 2, ih / 2);
        }
        g.setColor(mainCol);
        g.fillOval(ix, iy + ih / 3, (int) (iw * 0.45), (int) (ih * 0.65));
        g.fillOval(ix + (int) (iw * 0.22), iy, (int) (iw * 0.52), (int) (ih * 0.9));
        g.fillOval(ix + (int) (iw * 0.52), iy + ih / 4, (int) (iw * 0.48), (int) (ih * 0.72));
        g.fillRoundRect(ix + iw / 8, iy + ih / 2, (int) (iw * 0.76), (int) (ih * 0.48), ih / 2, ih / 2);
    }

    // 4. 薄霧 / モヤ (Mist)
    private static List<BufferedImage> generateMist(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 33);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int bandCount = Math.max(4, 3 + p.density / 8);
        double[] bx = new double[bandCount], by = new double[bandCount], bw = new double[bandCount], bh = new double[bandCount];
        double sizeMul = 0.5 + 1.3 * (p.sizePct / 100.0);
        for (int i = 0; i < bandCount; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = yr[0] + rand.nextDouble() * rh;
            bw[i] = w * (0.35 + rand.nextDouble() * 0.45) * sizeMul;
            bh[i] = Math.max(6, rh * (0.12 + rand.nextDouble() * 0.18) * sizeMul);
        }

        int alpha = Math.max(12, (int) Math.round(95 * (p.opacityPct / 100.0)));
        Color col = withAlpha(p.color, alpha);

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);
            g.setColor(col);

            double phase = (double) f / frames;
            double dx = (p.directionRight ? 1.0 : -1.0) * phase * w;
            for (int i = 0; i < bandCount; i++) {
                double x = (bx[i] + dx) % w;
                if (x < 0) x += w;
                int ix = (int) Math.round(x), iy = (int) Math.round(by[i] - bh[i] / 2);
                int iw = (int) Math.round(bw[i]), ih = (int) Math.round(bh[i]);
                g.fillOval(ix, iy, iw, ih);
                if (ix + iw > w) g.fillOval(ix - w, iy, iw, ih);
                if (ix < 0) g.fillOval(ix + w, iy, iw, ih);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 5. 花びら / 落ち葉 (Petals)
    private static List<BufferedImage> generatePetals(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 44);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int count = Math.max(10, (w * rh) / Math.max(900, 16000 - p.density * 135));
        double[] bx = new double[count], by = new double[count], sz = new double[count], rotP = new double[count];
        double baseSz = Math.max(3.0, (w / 90.0) * (0.4 + 1.8 * (p.sizePct / 100.0)));
        for (int i = 0; i < count; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = rand.nextDouble() * rh;
            sz[i] = baseSz * (0.65 + rand.nextDouble() * 0.7);
            rotP[i] = rand.nextDouble() * Math.PI * 2;
        }

        double tanA = Math.tan(Math.toRadians(p.angleDeg));
        int alpha = (int) Math.round(235 * (p.opacityPct / 100.0));

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);
            g.setColor(withAlpha(p.color, alpha));

            double phase = (double) f / frames;
            double dy = phase * rh;
            double windDx = dy * tanA;

            for (int i = 0; i < count; i++) {
                double sway = Math.sin(phase * Math.PI * 2 + rotP[i]) * (baseSz * 2.5);
                double x = (bx[i] + windDx + sway) % w;
                if (x < 0) x += w;
                double y = yr[0] + ((by[i] + dy) % rh);
                double angle = phase * Math.PI * 2 + rotP[i];
                int pw = Math.max(3, (int) Math.round(sz[i] * 1.4));
                int ph = Math.max(2, (int) Math.round(sz[i] * 0.75));

                AffineTransform old = g.getTransform();
                g.translate(x, y);
                g.rotate(angle);
                g.fillOval(-pw / 2, -ph / 2, pw, ph);
                g.setTransform(old);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 6. 火の粉 / ホタル (Embers - 下から上へ昇り明滅)
    private static List<BufferedImage> generateEmbers(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 55);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int count = Math.max(10, (w * rh) / Math.max(900, 16000 - p.density * 135));
        double[] bx = new double[count], by = new double[count], sz = new double[count], phOff = new double[count];
        double baseSz = Math.max(2.0, (w / 140.0) * (0.4 + 1.8 * (p.sizePct / 100.0)));
        for (int i = 0; i < count; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = rand.nextDouble() * rh;
            sz[i] = baseSz * (0.6 + rand.nextDouble() * 0.9);
            phOff[i] = rand.nextDouble();
        }

        double maxAlpha = 250.0 * (p.opacityPct / 100.0);
        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);

            double phase = (double) f / frames;
            double dy = phase * rh;

            for (int i = 0; i < count; i++) {
                double pulse = 0.35 + 0.65 * Math.sin(((phase + phOff[i]) % 1.0) * Math.PI);
                double sway = Math.sin(phase * Math.PI * 2 + phOff[i] * 6.28) * (baseSz * 3.0);
                double x = (bx[i] + sway) % w;
                if (x < 0) x += w;
                double y = yr[0] + ((by[i] - dy) % rh + rh) % rh;
                int d = Math.max(2, (int) Math.round(sz[i] * 2));

                // 外側グロウ + 明るい芯
                g.setColor(withAlpha(p.color, (int) Math.round(maxAlpha * 0.35 * pulse)));
                g.fillOval((int) Math.round(x - d), (int) Math.round(y - d), d * 2, d * 2);
                g.setColor(withAlpha(p.color, (int) Math.round(maxAlpha * pulse)));
                g.fillOval((int) Math.round(x - d / 2.0), (int) Math.round(y - d / 2.0), d, d);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 7. 泡 / 水中バブル (Bubbles)
    private static List<BufferedImage> generateBubbles(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 66);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int count = Math.max(8, (w * rh) / Math.max(1100, 18000 - p.density * 145));
        double[] bx = new double[count], by = new double[count], rad = new double[count], swayP = new double[count];
        double baseR = Math.max(2.5, (w / 85.0) * (0.4 + 1.8 * (p.sizePct / 100.0)));
        for (int i = 0; i < count; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = rand.nextDouble() * rh;
            rad[i] = baseR * (0.45 + rand.nextDouble() * 1.1);
            swayP[i] = rand.nextDouble() * Math.PI * 2;
        }

        int ringAlpha = (int) Math.round(220 * (p.opacityPct / 100.0));
        int fillAlpha = (int) Math.round(55 * (p.opacityPct / 100.0));

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);
            g.setStroke(new BasicStroke(Math.max(1.0f, (float) (baseR / 5.0))));

            double phase = (double) f / frames;
            double dy = phase * rh;

            for (int i = 0; i < count; i++) {
                double sway = Math.sin(phase * Math.PI * 2 + swayP[i]) * (rad[i] * 1.6);
                double x = (bx[i] + sway) % w;
                if (x < 0) x += w;
                double y = yr[0] + ((by[i] - dy) % rh + rh) % rh;
                int d = Math.max(4, (int) Math.round(rad[i] * 2));
                int ix = (int) Math.round(x - d / 2.0);
                int iy = (int) Math.round(y - d / 2.0);

                g.setColor(withAlpha(p.color, fillAlpha));
                g.fillOval(ix, iy, d, d);
                g.setColor(withAlpha(p.color, ringAlpha));
                g.drawOval(ix, iy, d, d);
                // 小さなハイライト点
                int hl = Math.max(1, d / 5);
                g.fillOval(ix + d / 4, iy + d / 4, hl, hl);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 8. キラキラ (Sparkle)
    private static List<BufferedImage> generateSparkle(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 77);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int count = Math.max(10, (w * rh) / Math.max(1000, 18000 - p.density * 145));
        double[] bx = new double[count], by = new double[count], sz = new double[count], phOff = new double[count];
        double baseSz = Math.max(3.0, (w / 85.0) * (0.4 + 1.8 * (p.sizePct / 100.0)));
        for (int i = 0; i < count; i++) {
            bx[i] = rand.nextDouble() * w;
            by[i] = yr[0] + rand.nextDouble() * rh;
            sz[i] = baseSz * (0.6 + rand.nextDouble() * 0.8);
            phOff[i] = rand.nextDouble();
        }

        double maxAlpha = 245.0 * (p.opacityPct / 100.0);
        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setClip(0, yr[0], w, rh);

            double phase = (double) f / frames;
            for (int i = 0; i < count; i++) {
                double local = (phase + phOff[i]) % 1.0;
                double pulse = Math.sin(local * Math.PI);
                if (pulse < 0.12) continue;

                int x = (int) Math.round(bx[i]);
                int y = (int) Math.round(by[i]);
                int arm = Math.max(2, (int) Math.round(sz[i] * pulse));
                g.setColor(withAlpha(p.color, (int) Math.round(maxAlpha * pulse)));
                g.setStroke(new BasicStroke(Math.max(1.0f, arm / 5.0f)));
                g.drawLine(x - arm, y, x + arm, y);
                g.drawLine(x, y - arm, x, y + arm);
                int core = Math.max(2, arm / 2);
                g.fillOval(x - core / 2, y - core / 2, core, core);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 9. スピード線 / 集中線 (Speed Lines)
    private static List<BufferedImage> generateSpeedLines(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 88);
        int lineCount = Math.max(12, 10 + p.density);
        float strokeW = (float) Math.max(1.0, (w / 300.0) * (0.5 + 2.5 * (p.sizePct / 100.0)));
        int alpha = (int) Math.round(220 * (p.opacityPct / 100.0));

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(withAlpha(p.color, alpha));

            if (p.radialSpeedLines) {
                double cx = w / 2.0, cy = h / 2.0;
                double maxR = Math.hypot(cx, cy) * 1.05;
                double innerMin = maxR * (0.78 - 0.50 * (p.lengthPct / 100.0));
                for (int i = 0; i < lineCount; i++) {
                    double ang = rand.nextDouble() * Math.PI * 2;
                    double r0 = innerMin + rand.nextDouble() * (maxR * 0.25);
                    g.drawLine(
                        (int) Math.round(cx + Math.cos(ang) * r0),
                        (int) Math.round(cy + Math.sin(ang) * r0),
                        (int) Math.round(cx + Math.cos(ang) * maxR),
                        (int) Math.round(cy + Math.sin(ang) * maxR)
                    );
                }
            } else {
                double baseLen = w * (0.12 + 0.45 * (p.lengthPct / 100.0));
                for (int i = 0; i < lineCount / 2; i++) {
                    int y = rand.nextInt(h);
                    int x = rand.nextInt(w);
                    int l = (int) Math.round(baseLen * (0.5 + rand.nextDouble() * 0.8));
                    int ex = p.directionRight ? x + l : x - l;
                    g.drawLine(x, y, ex, y);
                }
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }

    // 10. 走査線 / グリッチ
    private static List<BufferedImage> generateScanlineGlitch(int w, int h, int frames, EffectParams p) {
        Random rand = new Random(p.seed + 99);
        int[] yr = regionBoundsY(h, p.region);
        int rh = Math.max(1, yr[1] - yr[0]);

        int lineStep = Math.max(2, (int) Math.round((h / 90.0) * (0.6 + 1.4 * (p.sizePct / 100.0))));
        int barCount = Math.max(2, p.density / 10);
        int scanAlpha = Math.max(10, (int) Math.round(70 * (p.opacityPct / 100.0)));
        int barMaxAlpha = (int) Math.round(160 * (p.opacityPct / 100.0));

        List<BufferedImage> result = new ArrayList<>(frames);
        for (int f = 0; f < frames; f++) {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setClip(0, yr[0], w, rh);

            int offset = (f * lineStep) % (lineStep * 2);
            g.setColor(new Color(0, 0, 0, scanAlpha));
            for (int y = yr[0] + offset; y < yr[1]; y += lineStep * 2) {
                g.fillRect(0, y, w, Math.max(1, lineStep / 2));
            }

            for (int b = 0; b < barCount; b++) {
                int y = yr[0] + rand.nextInt(rh);
                int bh = Math.max(1, rand.nextInt(Math.max(2, h / 36)));
                int x = rand.nextInt(w);
                int bw = Math.max(8, rand.nextInt(Math.max(16, w / 2)));
                g.setColor(withAlpha(p.color, Math.max(20, (int) (barMaxAlpha * (0.4 + rand.nextDouble() * 0.6)))));
                g.fillRect(x, y, bw, bh);
            }
            g.dispose();
            result.add(img);
        }
        return result;
    }
}
