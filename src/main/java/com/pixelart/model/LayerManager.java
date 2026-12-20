package com.pixelart.model;

import com.pixelart.processor.BrushEngine;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;

public class LayerManager {

    private static final int MAX_UNDO_HISTORY = 40;

    private static final class RetouchSnapshot {
        final BufferedImage overlayCopy;
        final boolean[][] erasedCopy;

        RetouchSnapshot(BufferedImage overlay, boolean[][] erased) {
            this.overlayCopy = copyImage(overlay);
            this.erasedCopy = copyMask(erased);
        }
    }

    private BufferedImage layer1Source;
    private BufferedImage layer2Pixelated;
    private BufferedImage layer3Retouch;
    private boolean[][] erasedMask; // 消しゴムで透明化したピクセル

    private boolean showLayer1 = false;
    private boolean showLayer2 = true;
    private boolean showLayer3 = true;

    private final Deque<RetouchSnapshot> undoStack = new ArrayDeque<>();
    private final Deque<RetouchSnapshot> redoStack = new ArrayDeque<>();

    public LayerManager() {}

    public void setSourceImage(BufferedImage source) {
        this.layer1Source = source;
        undoStack.clear();
        redoStack.clear();
        if (source != null) {
            resetRetouchBuffer(source.getWidth(), source.getHeight());
        } else {
            this.layer3Retouch = null;
            this.erasedMask = null;
        }
    }

    public void setPixelatedImage(BufferedImage pixelated) {
        this.layer2Pixelated = pixelated;
        if (pixelated != null) {
            if (layer3Retouch == null
                || layer3Retouch.getWidth() != pixelated.getWidth()
                || layer3Retouch.getHeight() != pixelated.getHeight()) {
                resetRetouchBuffer(pixelated.getWidth(), pixelated.getHeight());
                undoStack.clear();
                redoStack.clear();
            }
        }
    }

    private void resetRetouchBuffer(int width, int height) {
        this.layer3Retouch = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        this.erasedMask = new boolean[height][width];
    }

    public BufferedImage getLayer1Source() { return layer1Source; }
    public BufferedImage getLayer2Pixelated() { return layer2Pixelated; }
    public BufferedImage getLayer3Retouch() { return layer3Retouch; }

    public boolean isShowLayer1() { return showLayer1; }
    public void setShowLayer1(boolean showLayer1) { this.showLayer1 = showLayer1; }

    public boolean isShowLayer2() { return showLayer2; }
    public void setShowLayer2(boolean showLayer2) { this.showLayer2 = showLayer2; }

    public boolean isShowLayer3() { return showLayer3; }
    public void setShowLayer3(boolean showLayer3) { this.showLayer3 = showLayer3; }

    /**
     * 編集開始前に呼び出し、Undoスタックに現在状態を保存します。
     */
    public void pushUndoState() {
        if (layer3Retouch == null || erasedMask == null) return;
        undoStack.push(new RetouchSnapshot(layer3Retouch, erasedMask));
        while (undoStack.size() > MAX_UNDO_HISTORY) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }

    public boolean undo() {
        if (undoStack.isEmpty() || layer3Retouch == null || erasedMask == null) return false;
        redoStack.push(new RetouchSnapshot(layer3Retouch, erasedMask));
        RetouchSnapshot prev = undoStack.pop();
        this.layer3Retouch = prev.overlayCopy;
        this.erasedMask = prev.erasedCopy;
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty() || layer3Retouch == null || erasedMask == null) return false;
        undoStack.push(new RetouchSnapshot(layer3Retouch, erasedMask));
        RetouchSnapshot next = redoStack.pop();
        this.layer3Retouch = next.overlayCopy;
        this.erasedMask = next.erasedCopy;
        return true;
    }

    public void drawPixel(int x, int y, int argb) {
        if (layer3Retouch == null || erasedMask == null) return;
        if (x < 0 || x >= layer3Retouch.getWidth() || y < 0 || y >= layer3Retouch.getHeight()) return;
        erasedMask[y][x] = false;
        layer3Retouch.setRGB(x, y, argb);
    }

    public void erasePixel(int x, int y) {
        if (layer3Retouch == null || erasedMask == null) return;
        if (x < 0 || x >= layer3Retouch.getWidth() || y < 0 || y >= layer3Retouch.getHeight()) return;
        layer3Retouch.setRGB(x, y, 0);
        erasedMask[y][x] = true;
    }

    /**
     * Bresenhamアルゴリズムで2点間を途切れずに描画/消去します。
     */
    public void drawLine(int x0, int y0, int x1, int y1, int argb, boolean erase) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;

        while (true) {
            if (erase) {
                erasePixel(x0, y0);
            } else {
                drawPixel(x0, y0, argb);
            }
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    /**
     * 高機能ブラシエンジン（丸/四角/ソフト/スプレー/ディザ/不透明度/対称）を使ってレタッチ層に描画します。
     */
    public void drawBrushStroke(int x0, int y0, int x1, int y1, int rgb, BrushSettings settings, boolean erase) {
        if (layer3Retouch == null || erasedMask == null) return;
        int w = layer3Retouch.getWidth();
        int h = layer3Retouch.getHeight();

        BrushEngine.drawStroke(x0, y0, x1, y1, w, h, rgb, settings, erase, (px, py, sr, sg, sb, alpha, isErase) -> {
            if (isErase) {
                if (alpha >= 0.5) {
                    erasePixel(px, py);
                } else {
                    // 半透明消し：レタッチ上の色だけ薄くする
                    BrushEngine.blendPixelOnImage(layer3Retouch, px, py, sr, sg, sb, alpha, true);
                }
            } else {
                erasedMask[py][px] = false;
                if (alpha >= 0.995) {
                    layer3Retouch.setRGB(px, py, (0xFF << 24) | (sr << 16) | (sg << 8) | sb);
                } else {
                    // 半透明描画：未編集ピクセルなら下地(layer2)の色とブレンドして自然に重ねる
                    int cur = layer3Retouch.getRGB(px, py);
                    if (((cur >>> 24) & 0xFF) == 0 && layer2Pixelated != null
                        && px < layer2Pixelated.getWidth() && py < layer2Pixelated.getHeight()) {
                        layer3Retouch.setRGB(px, py, layer2Pixelated.getRGB(px, py));
                    }
                    BrushEngine.blendPixelOnImage(layer3Retouch, px, py, sr, sg, sb, alpha, false);
                }
            }
        });
    }

    /**
     * 合成画像上で同色領域を塗りつぶします（4近傍）。
     */
    public void floodFill(int startX, int startY, int fillArgb) {
        BufferedImage composited = getCompositedImage();
        if (composited == null || layer3Retouch == null || erasedMask == null) return;

        int w = composited.getWidth();
        int h = composited.getHeight();
        if (startX < 0 || startX >= w || startY < 0 || startY >= h) return;

        int targetArgb = composited.getRGB(startX, startY);
        if (targetArgb == fillArgb) return;

        boolean[][] visited = new boolean[h][w];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{startX, startY});
        visited[startY][startX] = true;

        while (!queue.isEmpty()) {
            int[] pt = queue.poll();
            int x = pt[0];
            int y = pt[1];
            drawPixel(x, y, fillArgb);

            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : dirs) {
                int nx = x + d[0];
                int ny = y + d[1];
                if (nx >= 0 && nx < w && ny >= 0 && ny < h && !visited[ny][nx]) {
                    if (composited.getRGB(nx, ny) == targetArgb) {
                        visited[ny][nx] = true;
                        queue.add(new int[]{nx, ny});
                    }
                }
            }
        }
    }

    public BufferedImage getCompositedImage() {
        if (layer2Pixelated == null && layer1Source == null) {
            return null;
        }

        int width = layer2Pixelated != null ? layer2Pixelated.getWidth() : layer1Source.getWidth();
        int height = layer2Pixelated != null ? layer2Pixelated.getHeight() : layer1Source.getHeight();

        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = result.createGraphics();

        if (showLayer1 && layer1Source != null) {
            g2d.drawImage(layer1Source, 0, 0, width, height, null);
        }
        if (showLayer2 && layer2Pixelated != null) {
            g2d.drawImage(layer2Pixelated, 0, 0, width, height, null);
        }
        g2d.dispose();

        // Layer 3: Retouch Overlay + Erased Mask 適用
        if (showLayer3 && layer3Retouch != null && erasedMask != null
            && layer3Retouch.getWidth() == width && layer3Retouch.getHeight() == height) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (erasedMask[y][x]) {
                        result.setRGB(x, y, 0);
                    } else {
                        int overlayArgb = layer3Retouch.getRGB(x, y);
                        if (((overlayArgb >> 24) & 0xFF) > 0) {
                            result.setRGB(x, y, overlayArgb);
                        }
                    }
                }
            }
        }

        return result;
    }

    public void clearRetouchLayer() {
        if (layer3Retouch != null && erasedMask != null) {
            pushUndoState();
            Graphics2D g = layer3Retouch.createGraphics();
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0, 0, layer3Retouch.getWidth(), layer3Retouch.getHeight());
            g.dispose();
            for (int y = 0; y < erasedMask.length; y++) {
                java.util.Arrays.fill(erasedMask[y], false);
            }
        }
    }

    private static BufferedImage copyImage(BufferedImage src) {
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static boolean[][] copyMask(boolean[][] src) {
        boolean[][] copy = new boolean[src.length][];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i].clone();
        }
        return copy;
    }
}
