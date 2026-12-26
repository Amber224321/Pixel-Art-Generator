package com.pixelart.processor;

import com.pixelart.model.ColorPalette;
import com.pixelart.model.ImageLayer;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class KMeansQuantizer {

    public static ColorPalette extractPalette(BufferedImage image, int kColors) {
        if (image == null || kColors <= 0) {
            return new ColorPalette(new int[0]);
        }

        int width = image.getWidth();
        int height = image.getHeight();

        // Rust ネイティブコア（並列処理）が利用可能なら優先使用
        if (NativeCore.isAvailable()) {
            BufferedImage argbImg = ImageLayer.ensureIntArgb(image);
            int[] data = ((DataBufferInt) argbImg.getRaster().getDataBuffer()).getData();
            int[] nativePalette = NativeCore.tryKMeansExtractPalette(data, width, height, kColors);
            if (nativePalette != null && nativePalette.length > 0) {
                return new ColorPalette(nativePalette);
            }
        }

        return extractPaletteJava(image, kColors);
    }

    public static ColorPalette extractPaletteJava(BufferedImage image, int kColors) {
        if (image == null || kColors <= 0) {
            return new ColorPalette(new int[0]);
        }

        int width = image.getWidth();
        int height = image.getHeight();

        // 処理高速化のため一定数のピクセルをサンプリング (最大50000ピクセル)
        List<int[]> pixels = new ArrayList<>();
        int step = Math.max(1, (int) Math.sqrt((double) (width * height) / 50000));

        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                int argb = image.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                if (alpha < 128) continue; // 透明ピクセルは除外

                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                pixels.add(new int[]{r, g, b});
            }
        }

        if (pixels.isEmpty()) {
            return new ColorPalette(new int[]{0x000000, 0xFFFFFF});
        }

        int k = Math.min(kColors, pixels.size());
        double[][] centroids = new double[k][3];

        // 初期セントロイドの選択 (k-means++ 風の簡易拡散選択)
        Random rand = new Random(42);
        centroids[0] = new double[]{pixels.get(rand.nextInt(pixels.size()))[0], pixels.get(rand.nextInt(pixels.size()))[1], pixels.get(rand.nextInt(pixels.size()))[2]};

        for (int i = 1; i < k; i++) {
            int selectedIdx = rand.nextInt(pixels.size());
            centroids[i] = new double[]{pixels.get(selectedIdx)[0], pixels.get(selectedIdx)[1], pixels.get(selectedIdx)[2]};
        }

        // K-Means ループ (最大15イテレーション)
        int[] assignments = new int[pixels.size()];
        for (int iter = 0; iter < 15; iter++) {
            boolean changed = false;

            // アサインステップ
            for (int p = 0; p < pixels.size(); p++) {
                int[] pixel = pixels.get(p);
                double minDist = Double.MAX_VALUE;
                int bestCluster = 0;

                for (int c = 0; c < k; c++) {
                    double dist = ColorPalette.calculateRedmeanDistance(
                        pixel[0], pixel[1], pixel[2],
                        (int) centroids[c][0], (int) centroids[c][1], (int) centroids[c][2]
                    );
                    if (dist < minDist) {
                        minDist = dist;
                        bestCluster = c;
                    }
                }

                if (assignments[p] != bestCluster) {
                    assignments[p] = bestCluster;
                    changed = true;
                }
            }

            if (!changed) break;

            // 更新ステップ
            long[][] sum = new long[k][3];
            int[] count = new int[k];

            for (int p = 0; p < pixels.size(); p++) {
                int cluster = assignments[p];
                int[] pixel = pixels.get(p);
                sum[cluster][0] += pixel[0];
                sum[cluster][1] += pixel[1];
                sum[cluster][2] += pixel[2];
                count[cluster]++;
            }

            for (int c = 0; c < k; c++) {
                if (count[c] > 0) {
                    centroids[c][0] = (double) sum[c][0] / count[c];
                    centroids[c][1] = (double) sum[c][1] / count[c];
                    centroids[c][2] = (double) sum[c][2] / count[c];
                }
            }
        }

        int[] extractedColors = new int[k];
        for (int c = 0; c < k; c++) {
            int r = Math.min(255, Math.max(0, (int) Math.round(centroids[c][0])));
            int g = Math.min(255, Math.max(0, (int) Math.round(centroids[c][1])));
            int b = Math.min(255, Math.max(0, (int) Math.round(centroids[c][2])));
            extractedColors[c] = (r << 16) | (g << 8) | b;
        }

        return new ColorPalette(extractedColors);
    }
}
