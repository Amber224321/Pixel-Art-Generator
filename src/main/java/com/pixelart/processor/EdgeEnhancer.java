package com.pixelart.processor;

import java.awt.image.BufferedImage;

public class EdgeEnhancer {

    /**
     * Sobelフィルタによる輪郭強調処理
     * @param input 入力画像
     * @param intensity 強度 (0.0 = 強調なし, 1.0 = 標準, 2.0 = 最大)
     * @return 輪郭強調された画像
     */
    public static BufferedImage enhanceEdges(BufferedImage input, double intensity) {
        if (input == null || intensity <= 0.01) {
            return input;
        }

        int width = input.getWidth();
        int height = input.getHeight();

        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        // Sobel カーネル
        int[][] gx = {
            {-1, 0, 1},
            {-2, 0, 2},
            {-1, 0, 1}
        };

        int[][] gy = {
            {-1, -2, -1},
            { 0,  0,  0},
            { 1,  2,  1}
        };

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = input.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;

                if (alpha < 10) {
                    output.setRGB(x, y, argb);
                    continue;
                }

                if (x == 0 || x == width - 1 || y == 0 || y == height - 1) {
                    output.setRGB(x, y, argb);
                    continue;
                }

                double sumX = 0;
                double sumY = 0;

                for (int ky = -1; ky <= 1; ky++) {
                    for (int kx = -1; kx <= 1; kx++) {
                        int pixel = input.getRGB(x + kx, y + ky);
                        int r = (pixel >> 16) & 0xFF;
                        int g = (pixel >> 8) & 0xFF;
                        int b = pixel & 0xFF;
                        double gray = 0.299 * r + 0.587 * g + 0.114 * b;

                        sumX += gray * gx[ky + 1][kx + 1];
                        sumY += gray * gy[ky + 1][kx + 1];
                    }
                }

                double edgeMag = Math.sqrt(sumX * sumX + sumY * sumY);

                // エッジ強度に応じた減光 (輪郭線を暗く強調)
                double factor = Math.max(0.0, 1.0 - (edgeMag / 255.0) * intensity * 0.8);

                int r = (int) (((argb >> 16) & 0xFF) * factor);
                int g = (int) (((argb >> 8) & 0xFF) * factor);
                int b = (int) ((argb & 0xFF) * factor);

                r = Math.min(255, Math.max(0, r));
                g = Math.min(255, Math.max(0, g));
                b = Math.min(255, Math.max(0, b));

                output.setRGB(x, y, (alpha << 24) | (r << 16) | (g << 8) | b);
            }
        }

        return output;
    }
}
