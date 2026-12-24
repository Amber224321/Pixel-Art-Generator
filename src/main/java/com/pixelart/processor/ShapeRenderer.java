package com.pixelart.processor;

import javafx.scene.canvas.GraphicsContext;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 全18種類の図形を AWT Graphics2D（本描画）および JavaFX GraphicsContext（プレビュー）で
 * 一貫して描画するユーティリティ。
 */
public final class ShapeRenderer {

    public enum ShapeKind {
        LINE("LINE", "直線"),
        ARROW("ARROW", "矢印"),
        DOUBLE_ARROW("DOUBLE_ARROW", "両矢印"),
        RECT("RECT", "矩形"),
        ROUND_RECT("ROUND_RECT", "角丸矩形"),
        OVAL("OVAL", "円・楕円"),
        TRIANGLE("TRIANGLE", "三角形"),
        RIGHT_TRIANGLE("RIGHT_TRIANGLE", "直角三角"),
        DIAMOND("DIAMOND", "ひし形"),
        PENTAGON("PENTAGON", "五角形"),
        HEXAGON("HEXAGON", "六角形"),
        OCTAGON("OCTAGON", "八角形"),
        STAR5("STAR5", "星 (5角)"),
        STAR4("STAR4", "キラ星"),
        HEART("HEART", "ハート"),
        CROSS("CROSS", "十字"),
        SPEECH_BUBBLE("SPEECH_BUBBLE", "吹き出し"),
        CRESCENT("CRESCENT", "三日月");

        private final String code;
        private final String label;

        ShapeKind(String code, String label) {
            this.code = code;
            this.label = label;
        }

        public String getCode() { return code; }
        public String getLabel() { return label; }
        @Override public String toString() { return label; }

        public static ShapeKind fromCode(String code) {
            if (code == null) return RECT;
            for (ShapeKind k : values()) {
                if (k.code.equalsIgnoreCase(code)) return k;
            }
            return RECT;
        }
    }

    private ShapeRenderer() {}

    /**
     * AWT Graphics2D へ図形を本描画します。
     */
    public static void drawAwt(Graphics2D g, String shapeCode, int x0, int y0, int x1, int y1,
                               Color color, int strokeWidth, boolean filled) {
        drawAwt(g, shapeCode, x0, y0, x1, y1, color, strokeWidth, filled, false);
    }

    public static void drawAwt(Graphics2D g, String shapeCode, int x0, int y0, int x1, int y1,
                               Color color, int strokeWidth, boolean filled, boolean pixelArtMode) {
        ShapeKind kind = ShapeKind.fromCode(shapeCode);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
            pixelArtMode ? RenderingHints.VALUE_ANTIALIAS_OFF : RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(color);
        float sw = Math.max(1f, strokeWidth);
        g.setStroke(new BasicStroke(sw,
            pixelArtMode ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_ROUND,
            pixelArtMode ? BasicStroke.JOIN_MITER : BasicStroke.JOIN_ROUND));

        double rx = Math.min(x0, x1);
        double ry = Math.min(y0, y1);
        double rw = Math.max(1, Math.abs(x1 - x0));
        double rh = Math.max(1, Math.abs(y1 - y0));

        switch (kind) {
            case LINE -> g.drawLine(x0, y0, x1, y1);
            case ARROW -> drawArrowAwt(g, x0, y0, x1, y1, sw, false);
            case DOUBLE_ARROW -> drawArrowAwt(g, x0, y0, x1, y1, sw, true);
            case RECT -> {
                if (filled) g.fillRect((int) rx, (int) ry, (int) rw, (int) rh);
                else g.drawRect((int) rx, (int) ry, (int) rw, (int) rh);
            }
            case ROUND_RECT -> {
                double arc = Math.min(rw, rh) * 0.28;
                RoundRectangle2D rr = new RoundRectangle2D.Double(rx, ry, rw, rh, arc, arc);
                if (filled) g.fill(rr); else g.draw(rr);
            }
            case OVAL -> {
                Ellipse2D ov = new Ellipse2D.Double(rx, ry, rw, rh);
                if (filled) g.fill(ov); else g.draw(ov);
            }
            case HEART -> {
                Path2D p = buildHeartPath(rx, ry, rw, rh);
                if (filled) g.fill(p); else g.draw(p);
            }
            case SPEECH_BUBBLE -> {
                Path2D p = buildSpeechBubblePath(rx, ry, rw, rh);
                if (filled) g.fill(p); else g.draw(p);
            }
            case CRESCENT -> {
                Area moon = buildCrescentArea(rx, ry, rw, rh);
                if (filled) g.fill(moon); else g.draw(moon);
            }
            default -> {
                double[][] pts = buildPolygonPoints(kind, rx, ry, rw, rh);
                if (pts != null) {
                    Path2D poly = toPath(pts);
                    if (filled) g.fill(poly); else g.draw(poly);
                }
            }
        }
    }

    /**
     * JavaFX GraphicsContext へ図形のリアルタイムプレビューを描画します。
     */
    public static void drawFx(GraphicsContext g, String shapeCode, double x0, double y0, double x1, double y1,
                              javafx.scene.paint.Color color, double strokeWidth, boolean filled) {
        ShapeKind kind = ShapeKind.fromCode(shapeCode);
        g.setStroke(color);
        g.setFill(color);
        double sw = Math.max(1.5, strokeWidth);
        g.setLineWidth(sw);

        double rx = Math.min(x0, x1);
        double ry = Math.min(y0, y1);
        double rw = Math.max(1, Math.abs(x1 - x0));
        double rh = Math.max(1, Math.abs(y1 - y0));

        switch (kind) {
            case LINE -> g.strokeLine(x0, y0, x1, y1);
            case ARROW -> drawArrowFx(g, x0, y0, x1, y1, sw, false);
            case DOUBLE_ARROW -> drawArrowFx(g, x0, y0, x1, y1, sw, true);
            case RECT -> {
                if (filled) g.fillRect(rx, ry, rw, rh);
                else g.strokeRect(rx, ry, rw, rh);
            }
            case ROUND_RECT -> {
                double arc = Math.min(rw, rh) * 0.28;
                if (filled) g.fillRoundRect(rx, ry, rw, rh, arc, arc);
                else g.strokeRoundRect(rx, ry, rw, rh, arc, arc);
            }
            case OVAL -> {
                if (filled) g.fillOval(rx, ry, rw, rh);
                else g.strokeOval(rx, ry, rw, rh);
            }
            case HEART -> {
                double[][] pts = sampleHeartPoints(rx, ry, rw, rh);
                drawPolygonFx(g, pts, filled);
            }
            case SPEECH_BUBBLE -> {
                double[][] pts = sampleSpeechBubblePoints(rx, ry, rw, rh);
                drawPolygonFx(g, pts, filled);
            }
            case CRESCENT -> {
                double[][] pts = sampleCrescentPoints(rx, ry, rw, rh);
                drawPolygonFx(g, pts, filled);
            }
            default -> {
                double[][] pts = buildPolygonPoints(kind, rx, ry, rw, rh);
                if (pts != null) {
                    drawPolygonFx(g, pts, filled);
                }
            }
        }
    }

    private static void drawPolygonFx(GraphicsContext g, double[][] pts, boolean filled) {
        if (filled) g.fillPolygon(pts[0], pts[1], pts[0].length);
        else g.strokePolygon(pts[0], pts[1], pts[0].length);
    }

    private static Path2D toPath(double[][] pts) {
        Path2D p = new Path2D.Double();
        double[] xs = pts[0], ys = pts[1];
        if (xs.length == 0) return p;
        p.moveTo(xs[0], ys[0]);
        for (int i = 1; i < xs.length; i++) p.lineTo(xs[i], ys[i]);
        p.closePath();
        return p;
    }

    private static double[][] buildPolygonPoints(ShapeKind kind, double x, double y, double w, double h) {
        double cx = x + w / 2.0, cy = y + h / 2.0;
        return switch (kind) {
            case TRIANGLE -> new double[][]{
                {cx, x + w, x},
                {y, y + h, y + h}
            };
            case RIGHT_TRIANGLE -> new double[][]{
                {x, x + w, x},
                {y, y + h, y + h}
            };
            case DIAMOND -> new double[][]{
                {cx, x + w, cx, x},
                {y, cy, y + h, cy}
            };
            case PENTAGON -> regularPolygon(cx, cy, w / 2.0, h / 2.0, 5, -Math.PI / 2.0);
            case HEXAGON -> regularPolygon(cx, cy, w / 2.0, h / 2.0, 6, -Math.PI / 2.0);
            case OCTAGON -> regularPolygon(cx, cy, w / 2.0, h / 2.0, 8, Math.PI / 8.0);
            case STAR5 -> starPolygon(cx, cy, w / 2.0, h / 2.0, 5, 0.42);
            case STAR4 -> starPolygon(cx, cy, w / 2.0, h / 2.0, 4, 0.30);
            case CROSS -> {
                double t1 = 1.0 / 3.0, t2 = 2.0 / 3.0;
                yield new double[][]{
                    {x + w * t1, x + w * t2, x + w * t2, x + w, x + w, x + w * t2, x + w * t2, x + w * t1, x + w * t1, x, x, x + w * t1},
                    {y, y, y + h * t1, y + h * t1, y + h * t2, y + h * t2, y + h, y + h, y + h * t2, y + h * t2, y + h * t1, y + h * t1}
                };
            }
            default -> null;
        };
    }

    private static double[][] regularPolygon(double cx, double cy, double rx, double ry, int sides, double startAngle) {
        double[] xs = new double[sides];
        double[] ys = new double[sides];
        for (int i = 0; i < sides; i++) {
            double a = startAngle + (2.0 * Math.PI * i) / sides;
            xs[i] = cx + Math.cos(a) * rx;
            ys[i] = cy + Math.sin(a) * ry;
        }
        return new double[][]{xs, ys};
    }

    private static double[][] starPolygon(double cx, double cy, double rx, double ry, int points, double innerRatio) {
        int total = points * 2;
        double[] xs = new double[total];
        double[] ys = new double[total];
        for (int i = 0; i < total; i++) {
            double a = -Math.PI / 2.0 + (Math.PI * i) / points;
            double r = (i % 2 == 0) ? 1.0 : innerRatio;
            xs[i] = cx + Math.cos(a) * rx * r;
            ys[i] = cy + Math.sin(a) * ry * r;
        }
        return new double[][]{xs, ys};
    }

    private static Path2D buildHeartPath(double x, double y, double w, double h) {
        Path2D p = new Path2D.Double();
        double cx = x + w / 2.0;
        p.moveTo(cx, y + h);
        p.curveTo(x - w * 0.05, y + h * 0.68, x, y + h * 0.25, x + w * 0.25, y + h * 0.12);
        p.curveTo(x + w * 0.42, y + h * 0.03, cx, y + h * 0.18, cx, y + h * 0.30);
        p.curveTo(cx, y + h * 0.18, x + w * 0.58, y + h * 0.03, x + w * 0.75, y + h * 0.12);
        p.curveTo(x + w, y + h * 0.25, x + w * 1.05, y + h * 0.68, cx, y + h);
        p.closePath();
        return p;
    }

    private static double[][] sampleHeartPoints(double x, double y, double w, double h) {
        int n = 48;
        double[] xs = new double[n];
        double[] ys = new double[n];
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            double t = (2.0 * Math.PI * i) / n;
            double hx = 16.0 * Math.pow(Math.sin(t), 3);
            double hy = -(13.0 * Math.cos(t) - 5.0 * Math.cos(2 * t) - 2.0 * Math.cos(3 * t) - Math.cos(4 * t));
            xs[i] = hx;
            ys[i] = hy;
            if (hx < minX) minX = hx;
            if (hx > maxX) maxX = hx;
            if (hy < minY) minY = hy;
            if (hy > maxY) maxY = hy;
        }
        double spanX = Math.max(1e-5, maxX - minX);
        double spanY = Math.max(1e-5, maxY - minY);
        for (int i = 0; i < n; i++) {
            xs[i] = x + ((xs[i] - minX) / spanX) * w;
            ys[i] = y + ((ys[i] - minY) / spanY) * h;
        }
        return new double[][]{xs, ys};
    }

    private static Path2D buildSpeechBubblePath(double x, double y, double w, double h) {
        double bodyH = h * 0.76;
        double r = Math.min(w, bodyH) * 0.2;
        Path2D p = new Path2D.Double();
        p.moveTo(x + r, y);
        p.lineTo(x + w - r, y);
        p.quadTo(x + w, y, x + w, y + r);
        p.lineTo(x + w, y + bodyH - r);
        p.quadTo(x + w, y + bodyH, x + w - r, y + bodyH);
        p.lineTo(x + w * 0.42, y + bodyH);
        p.lineTo(x + w * 0.22, y + h);
        p.lineTo(x + w * 0.26, y + bodyH);
        p.lineTo(x + r, y + bodyH);
        p.quadTo(x, y + bodyH, x, y + bodyH - r);
        p.lineTo(x, y + r);
        p.quadTo(x, y, x + r, y);
        p.closePath();
        return p;
    }

    private static double[][] sampleSpeechBubblePoints(double x, double y, double w, double h) {
        double bh = h * 0.76;
        return new double[][]{
            {x, x + w, x + w, x + w * 0.42, x + w * 0.22, x + w * 0.26, x},
            {y, y, y + bh, y + bh, y + h, y + bh, y + bh}
        };
    }

    private static Area buildCrescentArea(double x, double y, double w, double h) {
        Area outer = new Area(new Ellipse2D.Double(x, y, w, h));
        Area cut = new Area(new Ellipse2D.Double(x + w * 0.28, y - h * 0.04, w * 0.88, h * 0.96));
        outer.subtract(cut);
        return outer;
    }

    private static double[][] sampleCrescentPoints(double x, double y, double w, double h) {
        int half = 20;
        double[] xs = new double[half * 2];
        double[] ys = new double[half * 2];
        double cx = x + w / 2.0, cy = y + h / 2.0;
        double rx = w / 2.0, ry = h / 2.0;
        for (int i = 0; i < half; i++) {
            double a = -Math.PI * 0.35 + (Math.PI * 1.7 * i) / (half - 1);
            xs[i] = cx + Math.cos(a) * rx;
            ys[i] = cy + Math.sin(a) * ry;
        }
        double icx = x + w * 0.64, icy = y + h * 0.48;
        double irx = w * 0.42, iry = h * 0.44;
        for (int i = 0; i < half; i++) {
            double a = Math.PI * 1.32 - (Math.PI * 1.64 * i) / (half - 1);
            xs[half + i] = icx + Math.cos(a) * irx;
            ys[half + i] = icy + Math.sin(a) * iry;
        }
        return new double[][]{xs, ys};
    }

    private static void drawArrowAwt(Graphics2D g, double x0, double y0, double x1, double y1, double sw, boolean both) {
        g.drawLine((int) Math.round(x0), (int) Math.round(y0), (int) Math.round(x1), (int) Math.round(y1));
        double angle = Math.atan2(y1 - y0, x1 - x0);
        double dist = Math.hypot(x1 - x0, y1 - y0);
        double headLen = Math.max(sw * 3.0, Math.min(dist * 0.35, 36.0));
        drawArrowHeadAwt(g, x1, y1, angle, headLen);
        if (both) {
            drawArrowHeadAwt(g, x0, y0, angle + Math.PI, headLen);
        }
    }

    private static void drawArrowHeadAwt(Graphics2D g, double tipX, double tipY, double angle, double headLen) {
        double a1 = angle - Math.PI * 0.80;
        double a2 = angle + Math.PI * 0.80;
        g.drawLine((int) Math.round(tipX), (int) Math.round(tipY),
            (int) Math.round(tipX + Math.cos(a1) * headLen), (int) Math.round(tipY + Math.sin(a1) * headLen));
        g.drawLine((int) Math.round(tipX), (int) Math.round(tipY),
            (int) Math.round(tipX + Math.cos(a2) * headLen), (int) Math.round(tipY + Math.sin(a2) * headLen));
    }

    private static void drawArrowFx(GraphicsContext g, double x0, double y0, double x1, double y1, double sw, boolean both) {
        g.strokeLine(x0, y0, x1, y1);
        double angle = Math.atan2(y1 - y0, x1 - x0);
        double dist = Math.hypot(x1 - x0, y1 - y0);
        double headLen = Math.max(sw * 3.0, Math.min(dist * 0.35, 36.0));
        drawArrowHeadFx(g, x1, y1, angle, headLen);
        if (both) {
            drawArrowHeadFx(g, x0, y0, angle + Math.PI, headLen);
        }
    }

    private static void drawArrowHeadFx(GraphicsContext g, double tipX, double tipY, double angle, double headLen) {
        double a1 = angle - Math.PI * 0.80;
        double a2 = angle + Math.PI * 0.80;
        g.strokeLine(tipX, tipY, tipX + Math.cos(a1) * headLen, tipY + Math.sin(a1) * headLen);
        g.strokeLine(tipX, tipY, tipX + Math.cos(a2) * headLen, tipY + Math.sin(a2) * headLen);
    }
}
