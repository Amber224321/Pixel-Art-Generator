package com.pixelart.processor;

import com.pixelart.model.BrushSettings;

import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * ドット絵レタッチ層・通常画像レイヤーの両方で使える高速ブラシ描画エンジン。
 * ペン(丸)・四角ペン・ソフトブラシ・スプレー・ディザブラシ・不透明度・対称描画に対応。
 */
public final class BrushEngine {

    private static final Random RANDOM = new Random();

    @FunctionalInterface
    public interface PixelWriter {
        void write(int x, int y, int r, int g, int b, double alpha, boolean erase);
    }

    private BrushEngine() {}

    /**
     * 2点間を補間しながら、対称モードも考慮してブラシストロークを描画します。
     */
    public static void drawStroke(int x0, int y0, int x1, int y1,
                                  int canvasW, int canvasH,
                                  int rgb, BrushSettings settings,
                                  boolean erase, PixelWriter writer) {
        if (canvasW <= 0 || canvasH <= 0 || settings == null) return;

        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        double baseOpacity = settings.getOpacity() / 100.0;
        int size = settings.getSize();

        // ストローク間隔（大きいブラシでも重くならないようステップを調整）
        double dist = Math.hypot(x1 - x0, y1 - y0);
        double spacing = (settings.getBrushType() == BrushSettings.BrushType.SPRAY)
            ? Math.max(1.0, size * 0.35)
            : Math.max(1.0, size * 0.22);
        int steps = Math.max(1, (int) Math.ceil(dist / spacing));

        for (int i = 0; i <= steps; i++) {
            double t = (steps == 0) ? 0.0 : (double) i / steps;
            int cx = (int) Math.round(x0 + (x1 - x0) * t);
            int cy = (int) Math.round(y0 + (y1 - y0) * t);

            stampWithSymmetry(cx, cy, canvasW, canvasH, r, g, b, baseOpacity, settings, erase, writer);
        }
    }

    private static void stampWithSymmetry(int cx, int cy, int w, int h,
                                          int r, int g, int b, double opacity,
                                          BrushSettings s, boolean erase, PixelWriter writer) {
        stampSingle(cx, cy, w, h, r, g, b, opacity, s, erase, writer);

        int mx = (w - 1) - cx;
        int my = (h - 1) - cy;
        switch (s.getSymmetry()) {
            case HORIZONTAL -> stampSingle(mx, cy, w, h, r, g, b, opacity, s, erase, writer);
            case VERTICAL -> stampSingle(cx, my, w, h, r, g, b, opacity, s, erase, writer);
            case QUAD -> {
                stampSingle(mx, cy, w, h, r, g, b, opacity, s, erase, writer);
                stampSingle(cx, my, w, h, r, g, b, opacity, s, erase, writer);
                stampSingle(mx, my, w, h, r, g, b, opacity, s, erase, writer);
            }
            default -> {}
        }
    }

    private static void stampSingle(int cx, int cy, int w, int h,
                                    int r, int g, int b, double opacity,
                                    BrushSettings s, boolean erase, PixelWriter writer) {
        int size = s.getSize();
        if (size <= 1) {
            if (cx >= 0 && cx < w && cy >= 0 && cy < h) {
                if (s.getBrushType() == BrushSettings.BrushType.DITHER && ((cx + cy) & 1) != 0) {
                    return;
                }
                writer.write(cx, cy, r, g, b, opacity, erase);
            }
            return;
        }

        double radius = size / 2.0;
        int rCeil = (int) Math.ceil(radius);
        int startX = Math.max(0, cx - rCeil);
        int endX = Math.min(w - 1, cx + rCeil);
        int startY = Math.max(0, cy - rCeil);
        int endY = Math.min(h - 1, cy + rCeil);

        BrushSettings.BrushType type = s.getBrushType();

        if (type == BrushSettings.BrushType.SPRAY) {
            int dots = Math.max(3, (int) Math.round(size * size * 0.14));
            for (int k = 0; k < dots; k++) {
                double ang = RANDOM.nextDouble() * Math.PI * 2;
                double rad = Math.sqrt(RANDOM.nextDouble()) * radius;
                int px = (int) Math.round(cx + Math.cos(ang) * rad);
                int py = (int) Math.round(cy + Math.sin(ang) * rad);
                if (px >= 0 && px < w && py >= 0 && py < h) {
                    writer.write(px, py, r, g, b, opacity, erase);
                }
            }
            return;
        }

        double hardness = s.getHardness() / 100.0; // 0.0 (最柔) ～ 1.0 (硬い)
        double innerR = radius * hardness;
        double radSq = radius * radius;

        for (int py = startY; py <= endY; py++) {
            double dy = py - cy;
            for (int px = startX; px <= endX; px++) {
                double dx = px - cx;
                if (type == BrushSettings.BrushType.SQUARE) {
                    if (Math.abs(dx) <= radius && Math.abs(dy) <= radius) {
                        writer.write(px, py, r, g, b, opacity, erase);
                    }
                } else if (type == BrushSettings.BrushType.DITHER) {
                    if (dx * dx + dy * dy <= radSq && ((px + py) & 1) == 0) {
                        writer.write(px, py, r, g, b, opacity, erase);
                    }
                } else if (type == BrushSettings.BrushType.SOFT_ROUND) {
                    double d = Math.hypot(dx, dy);
                    if (d <= radius) {
                        double falloff;
                        if (d <= innerR || radius <= innerR) {
                            falloff = 1.0;
                        } else {
                            double u = (d - innerR) / (radius - innerR);
                            // なめらかなコサイン減衰
                            falloff = 0.5 * (1.0 + Math.cos(u * Math.PI));
                        }
                        double effAlpha = opacity * falloff;
                        if (effAlpha > 0.01) {
                            writer.write(px, py, r, g, b, effAlpha, erase);
                        }
                    }
                } else {
                    // HARD_ROUND
                    if (dx * dx + dy * dy <= radSq) {
                        writer.write(px, py, r, g, b, opacity, erase);
                    }
                }
            }
        }
    }

    /**
     * BufferedImage 上の1ピクセルに対してアルファ合成または半透明消去を行います。
     */
    public static void blendPixelOnImage(BufferedImage img, int x, int y,
                                         int sr, int sg, int sb, double alpha, boolean erase) {
        int dst = img.getRGB(x, y);
        int da = (dst >>> 24) & 0xFF;

        if (erase) {
            if (da == 0) return;
            int newA = (int) Math.round(da * (1.0 - alpha));
            if (newA <= 1) {
                img.setRGB(x, y, 0);
            } else {
                img.setRGB(x, y, (newA << 24) | (dst & 0xFFFFFF));
            }
            return;
        }

        if (alpha >= 0.995 || da == 0) {
            int outA = Math.min(255, Math.max(0, (int) Math.round(alpha * 255.0)));
            img.setRGB(x, y, (outA << 24) | (sr << 16) | (sg << 8) | sb);
            return;
        }

        double dstA = da / 255.0;
        double outA = alpha + dstA * (1.0 - alpha);
        if (outA <= 1e-6) {
            img.setRGB(x, y, 0);
            return;
        }
        int dr = (dst >>> 16) & 0xFF;
        int dg = (dst >>> 8) & 0xFF;
        int db = dst & 0xFF;

        double inv = 1.0 / outA;
        int rr = clamp((int) Math.round((sr * alpha + dr * dstA * (1.0 - alpha)) * inv));
        int rg = clamp((int) Math.round((sg * alpha + dg * dstA * (1.0 - alpha)) * inv));
        int rb = clamp((int) Math.round((sb * alpha + db * dstA * (1.0 - alpha)) * inv));
        int ra = clamp((int) Math.round(outA * 255.0));

        img.setRGB(x, y, (ra << 24) | (rr << 16) | (rg << 8) | rb);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
