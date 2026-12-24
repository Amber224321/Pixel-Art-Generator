package com.pixelart.model;

import com.pixelart.processor.BrushEngine;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * マルチレイヤー（元画像・オーバーレイ・テキスト・描画レイヤー）と
 * 編集履歴（ヒストリー）、選択マスクを統合管理するドキュメントモデル。
 */
public class DocumentModel {

    private static final int MAX_HISTORY = 25;

    public static final class HistoryEntry {
        public final String label;
        final int width;
        final int height;
        final List<ImageLayer> layers;
        final int activeIndex;

        HistoryEntry(String label, int width, int height, List<ImageLayer> layers, int activeIndex) {
            this.label = label;
            this.width = width;
            this.height = height;
            this.layers = new ArrayList<>(layers.size());
            for (ImageLayer l : layers) {
                this.layers.add(l.deepCopy());
            }
            this.activeIndex = activeIndex;
        }
    }

    private int width;
    private int height;
    private final List<ImageLayer> layers = new ArrayList<>();
    private int activeLayerIndex = -1;
    private boolean soloActiveLayer = false;

    // 選択マスク（null = 選択なし、true = 選択中）
    private boolean[][] selectionMask;

    // 編集履歴（0..historyIndex が過去～現在、historyIndex+1.. がRedo対象）
    private final List<HistoryEntry> history = new ArrayList<>();
    private int historyIndex = -1;

    public DocumentModel() {}

    public boolean hasDocument() {
        return !layers.isEmpty() && width > 0 && height > 0;
    }

    public void loadSingleImage(BufferedImage img, String layerName) {
        layers.clear();
        selectionMask = null;
        history.clear();
        historyIndex = -1;

        if (img == null) {
            width = 0;
            height = 0;
            activeLayerIndex = -1;
            return;
        }

        BufferedImage argb = ImageLayer.ensureIntArgb(img);
        this.width = argb.getWidth();
        this.height = argb.getHeight();
        layers.add(new ImageLayer(layerName != null ? layerName : "背景", argb));
        activeLayerIndex = 0;
        soloActiveLayer = false;
        commitHistory("画像を読み込み");
    }

    public boolean isSoloActiveLayer() { return soloActiveLayer; }
    public void setSoloActiveLayer(boolean solo) { this.soloActiveLayer = solo; }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public List<ImageLayer> getLayers() { return Collections.unmodifiableList(layers); }
    public int getActiveLayerIndex() { return activeLayerIndex; }

    public void setActiveLayerIndex(int idx) {
        if (idx >= 0 && idx < layers.size()) {
            this.activeLayerIndex = idx;
        }
    }

    public ImageLayer getActiveLayer() {
        if (activeLayerIndex >= 0 && activeLayerIndex < layers.size()) {
            return layers.get(activeLayerIndex);
        }
        return null;
    }

    public ImageLayer addEmptyLayer(String name) {
        if (!hasDocument()) return null;
        BufferedImage blank = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ImageLayer layer = new ImageLayer(name, blank);
        int insertIdx = Math.min(layers.size(), Math.max(0, activeLayerIndex + 1));
        layers.add(insertIdx, layer);
        activeLayerIndex = insertIdx;
        commitHistory("レイヤー追加: " + name);
        return layer;
    }

    public ImageLayer addImageLayer(BufferedImage img, String name) {
        if (img == null) return null;
        if (!hasDocument()) {
            loadSingleImage(img, name);
            return getActiveLayer();
        }
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        // 収まるように中央配置
        double scale = Math.min(1.0, Math.min((double) width / img.getWidth(), (double) height / img.getHeight()));
        int dw = Math.max(1, (int) Math.round(img.getWidth() * scale));
        int dh = Math.max(1, (int) Math.round(img.getHeight() * scale));
        int dx = (width - dw) / 2;
        int dy = (height - dh) / 2;
        g.drawImage(img, dx, dy, dw, dh, null);
        g.dispose();

        ImageLayer layer = new ImageLayer(name, canvas);
        int insertIdx = Math.min(layers.size(), Math.max(0, activeLayerIndex + 1));
        layers.add(insertIdx, layer);
        activeLayerIndex = insertIdx;
        commitHistory("画像レイヤー追加: " + name);
        return layer;
    }

    public ImageLayer addTextLayer(String text, int x, int y, String fontFamily, int fontSize, boolean bold,
                                   Color fillColor, Color strokeColor, int strokeWidth, boolean dropShadow) {
        if (!hasDocument() || text == null || text.isBlank()) return null;
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        Font font = new Font(fontFamily, bold ? Font.BOLD : Font.PLAIN, Math.max(6, fontSize));
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int baselineY = y + fm.getAscent() / 2;

        String[] lines = text.split("\\R");
        int lineH = fm.getHeight();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int ly = baselineY + i * lineH;
            if (dropShadow) {
                g.setColor(new Color(0, 0, 0, 150));
                g.drawString(line, x + Math.max(2, fontSize / 14), ly + Math.max(2, fontSize / 14));
            }
            if (strokeWidth > 0 && strokeColor != null) {
                g.setColor(strokeColor);
                for (int ox = -strokeWidth; ox <= strokeWidth; ox++) {
                    for (int oy = -strokeWidth; oy <= strokeWidth; oy++) {
                        if (ox * ox + oy * oy <= strokeWidth * strokeWidth) {
                            g.drawString(line, x + ox, ly + oy);
                        }
                    }
                }
            }
            g.setColor(fillColor != null ? fillColor : Color.WHITE);
            g.drawString(line, x, ly);
        }
        g.dispose();

        String shortTitle = text.replace("\n", " ");
        if (shortTitle.length() > 14) shortTitle = shortTitle.substring(0, 14) + "...";
        ImageLayer layer = new ImageLayer("T: " + shortTitle, canvas);
        int insertIdx = Math.min(layers.size(), Math.max(0, activeLayerIndex + 1));
        layers.add(insertIdx, layer);
        activeLayerIndex = insertIdx;
        commitHistory("テキスト追加: " + shortTitle);
        return layer;
    }

    public void duplicateActiveLayer() {
        ImageLayer active = getActiveLayer();
        if (active == null) return;
        ImageLayer dup = active.deepCopy();
        dup.setName(active.getName() + " のコピー");
        layers.add(activeLayerIndex + 1, dup);
        activeLayerIndex++;
        commitHistory("レイヤー複製");
    }

    public void deleteActiveLayer() {
        if (layers.size() <= 1 || activeLayerIndex < 0) return;
        String name = layers.get(activeLayerIndex).getName();
        layers.remove(activeLayerIndex);
        activeLayerIndex = Math.min(activeLayerIndex, layers.size() - 1);
        commitHistory("レイヤー削除: " + name);
    }

    public boolean moveActiveLayerUp() {
        if (activeLayerIndex < 0 || activeLayerIndex >= layers.size() - 1) return false;
        Collections.swap(layers, activeLayerIndex, activeLayerIndex + 1);
        activeLayerIndex++;
        commitHistory("レイヤー順序変更");
        return true;
    }

    public boolean moveActiveLayerDown() {
        if (activeLayerIndex <= 0) return false;
        Collections.swap(layers, activeLayerIndex, activeLayerIndex - 1);
        activeLayerIndex--;
        commitHistory("レイヤー順序変更");
        return true;
    }

    public boolean moveLayerToTop(ImageLayer target) {
        int idx = layers.indexOf(target);
        if (idx < 0 || idx >= layers.size() - 1) return false;
        layers.remove(idx);
        layers.add(target);
        activeLayerIndex = layers.size() - 1;
        commitHistory("レイヤーを一番上へ移動: " + target.getName());
        return true;
    }

    public boolean moveLayerToBottom(ImageLayer target) {
        int idx = layers.indexOf(target);
        if (idx <= 0) return false;
        layers.remove(idx);
        layers.add(0, target);
        activeLayerIndex = 0;
        commitHistory("レイヤーを一番下へ移動: " + target.getName());
        return true;
    }

    public boolean deleteLayer(ImageLayer target) {
        if (layers.size() <= 1) return false;
        int idx = layers.indexOf(target);
        if (idx < 0) return false;
        layers.remove(idx);
        activeLayerIndex = Math.max(0, Math.min(activeLayerIndex, layers.size() - 1));
        commitHistory("レイヤー削除: " + target.getName());
        return true;
    }

    public boolean deleteOtherLayers(ImageLayer keepLayer) {
        if (layers.size() <= 1 || !layers.contains(keepLayer)) return false;
        layers.clear();
        layers.add(keepLayer);
        activeLayerIndex = 0;
        commitHistory("他レイヤーをすべて削除: " + keepLayer.getName() + " のみ維持");
        return true;
    }

    public boolean renameLayer(ImageLayer target, String newName) {
        if (target == null || newName == null || newName.isBlank() || !layers.contains(target)) return false;
        String trimmed = newName.trim();
        if (trimmed.equals(target.getName())) return false;
        target.setName(trimmed);
        commitHistory("レイヤー名変更: " + trimmed);
        return true;
    }

    public void flattenAllLayers() {
        if (layers.size() <= 1) return;
        BufferedImage merged = compositeAllLayers();
        layers.clear();
        layers.add(new ImageLayer("統合レイヤー", merged));
        activeLayerIndex = 0;
        commitHistory("全レイヤー統合");
    }

    /**
     * 全レイヤーをクロップします。
     */
    public void crop(int x, int y, int w, int h) {
        crop(x, y, w, h, false);
    }

    public void crop(int x, int y, int w, int h, boolean disablePixelate) {
        if (!hasDocument()) return;
        int cx = Math.max(0, Math.min(width - 1, x));
        int cy = Math.max(0, Math.min(height - 1, y));
        int cw = Math.max(1, Math.min(width - cx, w));
        int ch = Math.max(1, Math.min(height - cy, h));
        if (cx == 0 && cy == 0 && cw == width && ch == height && !disablePixelate) return;

        for (ImageLayer layer : layers) {
            BufferedImage sub = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sub.createGraphics();
            g.drawImage(layer.getImage(), 0, 0, cw, ch, cx, cy, cx + cw, cy + ch, null);
            g.dispose();
            layer.setImage(sub);
            if (disablePixelate) {
                layer.setPixelateEnabled(false);
            }
        }
        this.width = cw;
        this.height = ch;
        this.selectionMask = null;
        commitHistory(String.format(disablePixelate ? "自由クロップ・非Pixel (%d×%d)" : "クロップ (%d×%d)", cw, ch));
    }

    /**
     * キャンバスサイズや他のレイヤーは変更せず、選択中のアクティブレイヤーだけ
     * 指定矩形の外側を透過にして切り抜きます。
     */
    public boolean cropActiveLayerOnly(int x, int y, int w, int h) {
        return cropActiveLayerOnly(x, y, w, h, false);
    }

    public boolean cropActiveLayerOnly(int x, int y, int w, int h, boolean disablePixelate) {
        if (!hasDocument()) return false;
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return false;

        int cx = Math.max(0, Math.min(width - 1, x));
        int cy = Math.max(0, Math.min(height - 1, y));
        int cw = Math.max(1, Math.min(width - cx, w));
        int ch = Math.max(1, Math.min(height - cy, h));

        BufferedImage cropped = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = cropped.createGraphics();
        g.drawImage(active.getImage(), cx, cy, cx + cw, cy + ch, cx, cy, cx + cw, cy + ch, null);
        g.dispose();

        active.setImage(cropped);
        if (disablePixelate) {
            active.setPixelateEnabled(false);
        }
        this.selectionMask = null;
        commitHistory(String.format(disablePixelate ? "選択レイヤー自由切り抜き・非Pixel (%d×%d)" : "選択レイヤーのみ切り抜き (%d×%d)", cw, ch));
        return true;
    }

    /**
     * 全レイヤーを指定サイズにリサイズします。
     */
    public void resizeImage(int newW, int newH, Object interpolationHint) {
        if (!hasDocument() || newW < 1 || newH < 1) return;
        for (ImageLayer layer : layers) {
            BufferedImage resized = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = resized.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolationHint);
            g.drawImage(layer.getImage(), 0, 0, newW, newH, null);
            g.dispose();
            layer.setImage(resized);
        }
        this.width = newW;
        this.height = newH;
        this.selectionMask = null;
        commitHistory(String.format("リサイズ (%d×%d)", newW, newH));
    }

    /**
     * キャンバスサイズのみ変更（中央基準で拡張/トリミング）
     */
    public void resizeCanvas(int newW, int newH) {
        if (!hasDocument() || newW < 1 || newH < 1) return;
        int ox = (newW - width) / 2;
        int oy = (newH - height) / 2;
        for (ImageLayer layer : layers) {
            BufferedImage next = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = next.createGraphics();
            g.drawImage(layer.getImage(), ox, oy, null);
            g.dispose();
            layer.setImage(next);
        }
        this.width = newW;
        this.height = newH;
        this.selectionMask = null;
        commitHistory(String.format("キャンバス拡張 (%d×%d)", newW, newH));
    }

    // --- 選択範囲 ---
    public boolean[][] getSelectionMask() { return selectionMask; }
    public boolean hasSelection() { return selectionMask != null; }

    public void clearSelection() {
        selectionMask = null;
    }

    public void selectRect(int x, int y, int w, int h) {
        if (!hasDocument()) return;
        boolean[][] mask = new boolean[height][width];
        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(width, x + w), y1 = Math.min(height, y + h);
        for (int py = y0; py < y1; py++) {
            for (int px = x0; px < x1; px++) {
                mask[py][px] = true;
            }
        }
        this.selectionMask = mask;
    }

    /**
     * マジックワンド：クリック地点から連結する近似色領域を選択します。
     */
    public void magicWandSelect(int startX, int startY, int tolerance) {
        if (!hasDocument() || startX < 0 || startX >= width || startY < 0 || startY >= height) return;
        BufferedImage ref = compositeAllLayers();
        int[] data = ((DataBufferInt) ref.getRaster().getDataBuffer()).getData();
        int seedArgb = data[startY * width + startX];
        int sa = (seedArgb >> 24) & 0xFF;
        int sr = (seedArgb >> 16) & 0xFF;
        int sg = (seedArgb >> 8) & 0xFF;
        int sb = seedArgb & 0xFF;

        double threshold = (tolerance / 100.0) * 320.0;
        boolean[][] mask = new boolean[height][width];
        boolean[][] visited = new boolean[height][width];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{startX, startY});
        visited[startY][startX] = true;

        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] pt = queue.poll();
            int px = pt[0], py = pt[1];
            mask[py][px] = true;

            for (int[] d : dirs) {
                int nx = px + d[0], ny = py + d[1];
                if (nx >= 0 && nx < width && ny >= 0 && ny < height && !visited[ny][nx]) {
                    visited[ny][nx] = true;
                    int argb = data[ny * width + nx];
                    int a = (argb >> 24) & 0xFF;
                    boolean match;
                    if (sa < 10) {
                        match = (a < 10);
                    } else if (a < 10) {
                        match = false;
                    } else {
                        int r = (argb >> 16) & 0xFF;
                        int g = (argb >> 8) & 0xFF;
                        int b = argb & 0xFF;
                        match = ColorPalette.calculateRedmeanDistance(r, g, b, sr, sg, sb) <= threshold;
                    }
                    if (match) {
                        queue.add(new int[]{nx, ny});
                    }
                }
            }
        }
        this.selectionMask = mask;
    }

    public void invertSelection() {
        if (selectionMask == null) return;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                selectionMask[y][x] = !selectionMask[y][x];
            }
        }
    }

    public boolean deleteSelectedPixels() {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked() || selectionMask == null) return false;
        int[] pixels = ((DataBufferInt) active.getImage().getRaster().getDataBuffer()).getData();
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if (selectionMask[y][x]) {
                    pixels[row + x] = 0;
                }
            }
        }
        active.invalidateThumbnail();
        commitHistory("選択範囲を透過削除");
        return true;
    }

    // --- ブラシ / 図形描画（アクティブレイヤーへ直接描画） ---
    public void drawBrushStroke(int x0, int y0, int x1, int y1, Color color, int brushSize, boolean erase) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return;
        BufferedImage img = active.getImage();

        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, brushSize > 1 ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);
        if (erase) {
            g.setComposite(AlphaComposite.Clear);
        } else {
            g.setColor(color);
        }
        g.setStroke(new BasicStroke(Math.max(1, brushSize), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (x0 == x1 && y0 == y1) {
            int r = Math.max(1, brushSize);
            g.fillOval(x0 - r / 2, y0 - r / 2, r, r);
        } else {
            g.drawLine(x0, y0, x1, y1);
        }
        g.dispose();
        active.invalidateThumbnail();
    }

    /**
     * 高機能ブラシエンジンを使ってアクティブレイヤーに直接描画します（選択範囲マスク対応）。
     */
    public void drawBrushStroke(int x0, int y0, int x1, int y1, int rgb, BrushSettings settings, boolean erase) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked() || active.getImage() == null) return;
        BufferedImage img = active.getImage();

        BrushEngine.drawStroke(x0, y0, x1, y1, width, height, rgb, settings, erase, (px, py, sr, sg, sb, alpha, isErase) -> {
            if (selectionMask != null && !selectionMask[py][px]) return;
            BrushEngine.blendPixelOnImage(img, px, py, sr, sg, sb, alpha, isErase);
        });
        active.invalidateThumbnail();
    }

    public void drawShape(String shapeType, int x0, int y0, int x1, int y1, Color color, int strokeWidth, boolean filled) {
        drawShape(shapeType, x0, y0, x1, y1, color, strokeWidth, filled, false);
    }

    public void drawShape(String shapeType, int x0, int y0, int x1, int y1, Color color, int strokeWidth, boolean filled, boolean pixelArtMode) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return;
        Graphics2D g = active.getImage().createGraphics();
        com.pixelart.processor.ShapeRenderer.drawAwt(g, shapeType, x0, y0, x1, y1, color, strokeWidth, filled, pixelArtMode);
        g.dispose();
        active.invalidateThumbnail();
        commitHistory("図形描画: " + com.pixelart.processor.ShapeRenderer.ShapeKind.fromCode(shapeType).getLabel());
    }

    public void drawBrushStroke(int x0, int y0, int x1, int y1, int rgb, BrushSettings settings, boolean erase, boolean tileWrap) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return;
        BufferedImage img = active.getImage();
        BrushEngine.drawStroke(x0, y0, x1, y1, width, height, rgb, settings, erase, tileWrap, (px, py, sr, sg, sb, alpha, isErase) -> {
            if (selectionMask != null && !selectionMask[py][px]) return;
            BrushEngine.blendPixelOnImage(img, px, py, sr, sg, sb, alpha, isErase, settings.getBrushType());
        });
        active.invalidateThumbnail();
    }

    public void drawGradientOnActiveLayer(int x0, int y0, int x1, int y1, int rgbStart, int rgbEnd, boolean dither) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return;
        com.pixelart.processor.EffectsAndColorProcessor.drawGradient(
            active.getImage(), x0, y0, x1, y1, rgbStart, rgbEnd, dither, selectionMask
        );
        active.invalidateThumbnail();
        commitHistory(dither ? "ディザーグラデーション" : "グラデーション");
    }

    public boolean applyToActiveLayer(BufferedImage newImg, String historyLabel) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked() || newImg == null) return false;
        active.setImage(newImg);
        commitHistory(historyLabel);
        return true;
    }

    public boolean moveActiveLayer(int dx, int dy, boolean commit) {
        if (dx == 0 && dy == 0) return false;
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return false;
        BufferedImage moved = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = moved.createGraphics();
        g.drawImage(active.getImage(), dx, dy, null);
        g.dispose();
        active.setImage(moved);
        if (commit) commitHistory(String.format("レイヤー移動 (%+d, %+d)", dx, dy));
        return true;
    }

    public boolean alignActiveLayer(String align) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return false;
        BufferedImage img = active.getImage();
        int[] bounds = findOpaqueBounds(img);
        if (bounds == null) return false;
        int bx = bounds[0], by = bounds[1], bw = bounds[2], bh = bounds[3];
        int dx = 0, dy = 0;
        switch (align) {
            case "LEFT" -> dx = -bx;
            case "CENTER_H" -> dx = (width - bw) / 2 - bx;
            case "RIGHT" -> dx = (width - bw) - bx;
            case "TOP" -> dy = -by;
            case "CENTER_V" -> dy = (height - bh) / 2 - by;
            case "BOTTOM" -> dy = (height - bh) - by;
            default -> {}
        }
        return moveActiveLayer(dx, dy, true);
    }

    public boolean rotateActiveLayer90(boolean clockwise) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return false;
        BufferedImage src = active.getImage();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.translate(width / 2.0, height / 2.0);
        g.rotate(clockwise ? Math.PI / 2.0 : -Math.PI / 2.0);
        g.drawImage(src, -width / 2, -height / 2, null);
        g.dispose();
        active.setImage(out);
        commitHistory(clockwise ? "レイヤー右90°回転" : "レイヤー左90°回転");
        return true;
    }

    public boolean flipActiveLayer(boolean horizontal) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return false;
        BufferedImage src = active.getImage();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        if (horizontal) {
            g.drawImage(src, width, 0, -width, height, null);
        } else {
            g.drawImage(src, 0, height, width, -height, null);
        }
        g.dispose();
        active.setImage(out);
        commitHistory(horizontal ? "レイヤー左右反転" : "レイヤー上下反転");
        return true;
    }

    public void selectLasso(List<int[]> polygonPoints) {
        if (!hasDocument() || polygonPoints == null || polygonPoints.size() < 3) return;
        java.awt.Polygon poly = new java.awt.Polygon();
        for (int[] p : polygonPoints) poly.addPoint(p[0], p[1]);
        boolean[][] mask = new boolean[height][width];
        boolean any = false;
        java.awt.Rectangle bb = poly.getBounds();
        int minX = Math.max(0, bb.x);
        int minY = Math.max(0, bb.y);
        int maxX = Math.min(width - 1, bb.x + bb.width);
        int maxY = Math.min(height - 1, bb.y + bb.height);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (poly.contains(x + 0.5, y + 0.5)) {
                    mask[y][x] = true;
                    any = true;
                }
            }
        }
        selectionMask = any ? mask : null;
    }

    public void selectColorRange(int startX, int startY, int tolerancePct) {
        if (!hasDocument() || startX < 0 || startX >= width || startY < 0 || startY >= height) return;
        BufferedImage ref = compositeAllLayers();
        int[] data = ((DataBufferInt) ref.getRaster().getDataBuffer()).getData();
        int seed = data[startY * width + startX];
        double maxDist = (Math.max(0, Math.min(100, tolerancePct)) / 100.0) * 441.673;
        boolean[][] mask = new boolean[height][width];
        boolean any = false;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if (isArgbWithinTolerance(data[row + x], seed, maxDist)) {
                    mask[y][x] = true;
                    any = true;
                }
            }
        }
        selectionMask = any ? mask : null;
    }

    public boolean extractSelectionToNewLayer(boolean cut) {
        ImageLayer active = getActiveLayer();
        if (active == null || selectionMask == null) return false;
        if (cut && active.isLocked()) return false;
        BufferedImage src = active.getImage();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] s = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        boolean any = false;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if (selectionMask[y][x] && s[row + x] != 0) {
                    d[row + x] = s[row + x];
                    if (cut) s[row + x] = 0;
                    any = true;
                }
            }
        }
        if (!any) return false;
        if (cut) active.invalidateThumbnail();
        ImageLayer nl = new ImageLayer(active.getName() + (cut ? " (切取)" : " (複製)"), out);
        nl.setPixelateEnabled(active.isPixelateEnabled());
        nl.setPixelConfig(active.getPixelConfig());
        int idx = Math.min(layers.size(), activeLayerIndex + 1);
        layers.add(idx, nl);
        activeLayerIndex = idx;
        commitHistory(cut ? "選択範囲を新規レイヤーへ切取" : "選択範囲を新規レイヤーへ複製");
        return true;
    }

    public BufferedImage extractSelectionOrActiveImage() {
        ImageLayer active = getActiveLayer();
        if (active == null) return null;
        BufferedImage src = active.getImage();
        if (selectionMask != null) {
            BufferedImage masked = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            int[] s = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
            int[] d = ((DataBufferInt) masked.getRaster().getDataBuffer()).getData();
            for (int y = 0; y < height; y++) {
                int row = y * width;
                for (int x = 0; x < width; x++) {
                    if (selectionMask[y][x]) d[row + x] = s[row + x];
                }
            }
            return trimOpaque(masked);
        }
        return trimOpaque(src);
    }

    private static int[] findOpaqueBounds(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        int[] data = ((DataBufferInt) ImageLayer.ensureIntArgb(img).getRaster().getDataBuffer()).getData();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if (((data[row + x] >>> 24) & 0xFF) > 0) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return null;
        return new int[]{minX, minY, maxX - minX + 1, maxY - minY + 1};
    }

    private static BufferedImage trimOpaque(BufferedImage img) {
        int[] b = findOpaqueBounds(img);
        if (b == null) return null;
        BufferedImage out = new BufferedImage(b[2], b[3], BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, 0, 0, b[2], b[3], b[0], b[1], b[0] + b[2], b[1] + b[3], null);
        g.dispose();
        return out;
    }

    public void floodFillActiveLayer(int startX, int startY, int fillArgb) {
        floodFillActiveLayer(startX, startY, fillArgb, 0, true);
    }

    public void floodFillActiveLayer(int startX, int startY, int fillArgb, int tolerancePct, boolean contiguous) {
        ImageLayer active = getActiveLayer();
        if (active == null || active.isLocked()) return;
        if (startX < 0 || startX >= width || startY < 0 || startY >= height) return;
        int[] data = ((DataBufferInt) active.getImage().getRaster().getDataBuffer()).getData();
        int target = data[startY * width + startX];
        if (tolerancePct <= 0 && target == fillArgb) return;
        double maxDist = (Math.max(0, Math.min(100, tolerancePct)) / 100.0) * 441.673;

        if (!contiguous) {
            for (int py = 0; py < height; py++) {
                for (int px = 0; px < width; px++) {
                    if (selectionMask != null && !selectionMask[py][px]) continue;
                    if (isArgbWithinTolerance(data[py * width + px], target, maxDist)) {
                        data[py * width + px] = fillArgb;
                    }
                }
            }
            active.invalidateThumbnail();
            commitHistory("同色すべて塗りつぶし");
            return;
        }

        boolean[][] visited = new boolean[height][width];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{startX, startY});
        visited[startY][startX] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] pt = q.poll();
            int px = pt[0], py = pt[1];
            if (selectionMask == null || selectionMask[py][px]) {
                data[py * width + px] = fillArgb;
            }
            for (int[] d : dirs) {
                int nx = px + d[0], ny = py + d[1];
                if (nx >= 0 && nx < width && ny >= 0 && ny < height && !visited[ny][nx]) {
                    if (isArgbWithinTolerance(data[ny * width + nx], target, maxDist)) {
                        visited[ny][nx] = true;
                        q.add(new int[]{nx, ny});
                    }
                }
            }
        }
        active.invalidateThumbnail();
        commitHistory("塗りつぶし");
    }

    private static boolean isArgbWithinTolerance(int c1, int c2, double maxDist) {
        if (c1 == c2) return true;
        if (maxDist <= 0.001) return false;
        int a1 = (c1 >>> 24) & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF;
        if (Math.abs(a1 - a2) > maxDist * 0.6) return false;
        int dr = ((c1 >>> 16) & 0xFF) - ((c2 >>> 16) & 0xFF);
        int dg = ((c1 >>> 8) & 0xFF) - ((c2 >>> 8) & 0xFF);
        int db = (c1 & 0xFF) - (c2 & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db) <= maxDist;
    }

    /**
     * スタンプ画像をドキュメント上（中心 docCenterX, docCenterY）に貼り付けます。
     * @param asNewLayer trueなら新規レイヤーとして追加、falseならアクティブレイヤーへ直接描画
     * @param drawW ドキュメント座標上での描画幅
     * @param drawH ドキュメント座標上での描画高さ
     * @param nearestNeighbor ドット文字スタンプ時はニアレストネイバーで鮮明に拡大
     */
    public void applyStamp(BufferedImage stampImg, int docCenterX, int docCenterY,
                           int drawW, int drawH, String label, boolean asNewLayer, boolean nearestNeighbor) {
        if (!hasDocument() || stampImg == null || drawW <= 0 || drawH <= 0) return;
        int x = docCenterX - drawW / 2;
        int y = docCenterY - drawH / 2;

        if (asNewLayer) {
            BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = canvas.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                nearestNeighbor ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(stampImg, x, y, drawW, drawH, null);
            g.dispose();

            String layerName = "T: " + (label != null && !label.isBlank() ? label : "スタンプ");
            ImageLayer layer = new ImageLayer(layerName, canvas);
            layer.setPixelateEnabled(nearestNeighbor);
            if (nearestNeighbor && getActiveLayer() != null) {
                layer.setPixelConfig(getActiveLayer().getPixelConfig());
            }
            int insertIdx = Math.min(layers.size(), Math.max(0, activeLayerIndex + 1));
            layers.add(insertIdx, layer);
            activeLayerIndex = insertIdx;
            commitHistory("スタンプ追加: " + (label != null ? label : "スタンプ"));
        } else {
            ImageLayer active = getActiveLayer();
            if (active == null || active.isLocked()) return;
            Graphics2D g = active.getImage().createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                nearestNeighbor ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(stampImg, x, y, drawW, drawH, null);
            g.dispose();
            active.invalidateThumbnail();
            commitHistory("スタンプ直描き: " + (label != null ? label : "スタンプ"));
        }
    }

    // --- マルチレイヤー高速合成 (ブレンドモード対応) ---
    public BufferedImage compositeAllLayers() {
        if (!hasDocument()) return null;
        if (soloActiveLayer) {
            ImageLayer active = getActiveLayer();
            if (active != null && active.isVisible() && active.getImage() != null) {
                return active.getImage();
            }
            return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        }
        return compositeSubset(layers, width, height);
    }

    /**
     * レイヤー個別の Pixel化 ON/OFF と PixelConfig（高速キャッシュ付き）を適用して全可視レイヤーを合成します。
     */
    public BufferedImage compositePerLayerPixelated() {
        if (!hasDocument()) return null;

        List<ImageLayer> targets = new ArrayList<>();
        if (soloActiveLayer) {
            ImageLayer active = getActiveLayer();
            if (active != null && active.isVisible() && active.getImage() != null) {
                targets.add(active);
            }
        } else {
            for (ImageLayer l : layers) {
                if (l.isVisible() && l.getImage() != null && l.getOpacity() > 0.001) {
                    targets.add(l);
                }
            }
        }
        if (targets.isEmpty()) {
            return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        }

        // 単一レイヤーかつ Pixel化 ON・不透明度100%・通常ブレンドならドット絵原寸をそのまま返す（最速＆1:1保存も維持）
        if (targets.size() == 1) {
            ImageLayer only = targets.get(0);
            if (!only.isPixelateEnabled()) {
                return only.getImage();
            }
            if (only.getOpacity() >= 0.999 && only.getBlendMode() == ImageLayer.BlendMode.NORMAL) {
                if (only.isPixelDirty()) {
                    only.setCachedPixelated(com.pixelart.processor.PixelConverter.convert(only.getImage(), only.getPixelConfig()));
                }
                return only.getCachedPixelated();
            }
        }

        // 複数レイヤー合成：各レイヤーをキャッシュ経由でピクセル化（ON時）し、ドキュメント解像度で合成
        List<ImageLayer> renderLayers = new ArrayList<>(targets.size());
        for (ImageLayer l : targets) {
            BufferedImage srcImg;
            if (l.isPixelateEnabled()) {
                if (l.isPixelDirty()) {
                    l.setCachedPixelated(com.pixelart.processor.PixelConverter.convert(l.getImage(), l.getPixelConfig()));
                }
                BufferedImage pix = l.getCachedPixelated();
                if (pix != null && (pix.getWidth() != width || pix.getHeight() != height)) {
                    BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = scaled.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.drawImage(pix, 0, 0, width, height, null);
                    g.dispose();
                    srcImg = scaled;
                } else {
                    srcImg = pix != null ? pix : l.getImage();
                }
            } else {
                srcImg = l.getImage();
            }
            ImageLayer proxy = new ImageLayer(l.getName(), srcImg);
            proxy.setVisible(true);
            proxy.setOpacity(l.getOpacity());
            proxy.setBlendMode(l.getBlendMode());
            renderLayers.add(proxy);
        }
        return compositeSubset(renderLayers, width, height);
    }

    public void copyPixelConfigToAllLayers(PixelConfig sourceConfig, boolean pixelateEnabled) {
        if (sourceConfig == null) return;
        for (ImageLayer layer : layers) {
            layer.setPixelateEnabled(pixelateEnabled);
            layer.setPixelConfig(sourceConfig);
        }
    }

    public void invalidateAllPixelCaches() {
        for (ImageLayer layer : layers) {
            layer.invalidatePixelCache();
        }
    }

    public static BufferedImage compositeSubset(List<ImageLayer> subset, int width, int height) {
        if (subset == null || subset.isEmpty() || width <= 0 || height <= 0) {
            return new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
        }

        // 最適化：レイヤーが1枚だけで通常・不透明度100%ならそのまま返す（超高速）
        if (subset.size() == 1) {
            ImageLayer only = subset.get(0);
            if (!only.isVisible()) {
                return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            }
            if (only.getOpacity() >= 0.999 && only.getBlendMode() == ImageLayer.BlendMode.NORMAL) {
                return only.getImage();
            }
        }

        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] dst = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();

        for (ImageLayer layer : subset) {
            if (!layer.isVisible() || layer.getOpacity() <= 0.001 || layer.getImage() == null) continue;
            int[] src = ((DataBufferInt) layer.getImage().getRaster().getDataBuffer()).getData();
            double op = layer.getOpacity();
            ImageLayer.BlendMode mode = layer.getBlendMode();

            int len = Math.min(dst.length, src.length);
            for (int i = 0; i < len; i++) {
                int sp = src[i];
                int sa = (sp >>> 24) & 0xFF;
                if (sa == 0) continue;

                double srcAlpha = (sa / 255.0) * op;
                int dp = dst[i];
                int da = (dp >>> 24) & 0xFF;

                int sr = (sp >>> 16) & 0xFF;
                int sg = (sp >>> 8) & 0xFF;
                int sb = sp & 0xFF;

                if (da == 0) {
                    int outA = (int) Math.round(srcAlpha * 255.0);
                    dst[i] = (outA << 24) | (sr << 16) | (sg << 8) | sb;
                    continue;
                }

                int dr = (dp >>> 16) & 0xFF;
                int dg = (dp >>> 8) & 0xFF;
                int db = dp & 0xFF;

                int br = blendChannel(dr, sr, mode);
                int bg = blendChannel(dg, sg, mode);
                int bb = blendChannel(db, sb, mode);

                double dstAlpha = da / 255.0;
                double outAlpha = srcAlpha + dstAlpha * (1.0 - srcAlpha);
                if (outAlpha <= 1e-6) {
                    dst[i] = 0;
                    continue;
                }

                double invOut = 1.0 / outAlpha;
                int rr = clamp((int) Math.round((br * srcAlpha + dr * dstAlpha * (1.0 - srcAlpha)) * invOut));
                int rg = clamp((int) Math.round((bg * srcAlpha + dg * dstAlpha * (1.0 - srcAlpha)) * invOut));
                int rb = clamp((int) Math.round((bb * srcAlpha + db * dstAlpha * (1.0 - srcAlpha)) * invOut));
                int ra = clamp((int) Math.round(outAlpha * 255.0));

                dst[i] = (ra << 24) | (rr << 16) | (rg << 8) | rb;
            }
        }
        return out;
    }

    private static int blendChannel(int d, int s, ImageLayer.BlendMode mode) {
        return switch (mode) {
            case NORMAL -> s;
            case MULTIPLY -> (d * s) / 255;
            case SCREEN -> 255 - ((255 - d) * (255 - s)) / 255;
            case OVERLAY -> (d < 128) ? (2 * d * s / 255) : (255 - 2 * (255 - d) * (255 - s) / 255);
            case HARD_LIGHT -> (s < 128) ? (2 * d * s / 255) : (255 - 2 * (255 - d) * (255 - s) / 255);
            case ADD -> Math.min(255, d + s);
            case DIFFERENCE -> Math.abs(d - s);
            case LIGHTEN -> Math.max(d, s);
            case DARKEN -> Math.min(d, s);
        };
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // --- 編集履歴（ヒストリー） ---
    public void commitHistory(String label) {
        if (!hasDocument()) return;
        while (history.size() > historyIndex + 1) {
            history.remove(history.size() - 1);
        }
        history.add(new HistoryEntry(label, width, height, layers, activeLayerIndex));
        if (history.size() > MAX_HISTORY) {
            history.remove(0);
        }
        historyIndex = history.size() - 1;
    }

    public boolean canUndo() { return historyIndex > 0; }
    public boolean canRedo() { return historyIndex >= 0 && historyIndex < history.size() - 1; }

    public boolean undo() {
        if (!canUndo()) return false;
        return jumpToHistory(historyIndex - 1);
    }

    public boolean redo() {
        if (!canRedo()) return false;
        return jumpToHistory(historyIndex + 1);
    }

    public boolean jumpToHistory(int index) {
        if (index < 0 || index >= history.size()) return false;
        historyIndex = index;
        HistoryEntry entry = history.get(index);
        this.width = entry.width;
        this.height = entry.height;
        this.layers.clear();
        for (ImageLayer l : entry.layers) {
            this.layers.add(l.deepCopy());
        }
        this.activeLayerIndex = Math.min(entry.activeIndex, layers.size() - 1);
        this.selectionMask = null;
        return true;
    }

        public ImageLayer addGeneratedEffectLayer(BufferedImage img, String name) {
        if (!hasDocument() || img == null) return null;
        ImageLayer layer = new ImageLayer(name, img);
        layer.setAnimRole(ImageLayer.AnimRole.FRAME);
        layers.add(layer);
        activeLayerIndex = layers.size() - 1;
        return layer;
    }

    public List<String> getHistoryLabels() {
        List<String> labels = new ArrayList<>(history.size());
        for (HistoryEntry e : history) {
            labels.add(e.label);
        }
        return labels;
    }

    public int getCurrentHistoryIndex() { return historyIndex; }

    public void replaceAllLayers(int w, int h, List<ImageLayer> newLayers, int activeIdx, String historyLabel) {
        this.width = w;
        this.height = h;
        this.layers.clear();
        this.layers.addAll(newLayers);
        this.activeLayerIndex = Math.max(0, Math.min(activeIdx, layers.size() - 1));
        this.selectionMask = null;
        this.history.clear();
        this.historyIndex = -1;
        commitHistory(historyLabel);
    }
}
