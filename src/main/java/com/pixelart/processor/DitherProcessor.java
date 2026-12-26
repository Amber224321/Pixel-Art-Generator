package com.pixelart.processor;

import com.pixelart.model.ColorPalette;
import com.pixelart.model.PixelConfig;
import java.awt.image.BufferedImage;

public class DitherProcessor {

    private static final double[][] BAYER_4X4 = {
        {  0.0/16.0,  8.0/16.0,  2.0/16.0, 10.0/16.0 },
        { 12.0/16.0,  4.0/16.0, 14.0/16.0,  6.0/16.0 },
        {  3.0/16.0, 11.0/16.0,  1.0/16.0,  9.0/16.0 },
        { 15.0/16.0,  7.0/16.0, 13.0/16.0,  5.0/16.0 }
    };

    private static final double[][] BAYER_8X8 = {
        {  0/64.0, 32/64.0,  8/64.0, 40/64.0,  2/64.0, 34/64.0, 10/64.0, 42/64.0 },
        { 48/64.0, 16/64.0, 56/64.0, 24/64.0, 50/64.0, 18/64.0, 58/64.0, 26/64.0 },
        { 12/64.0, 44/64.0,  4/64.0, 36/64.0, 14/64.0, 46/64.0,  6/64.0, 38/64.0 },
        { 60/64.0, 28/64.0, 52/64.0, 20/64.0, 62/64.0, 30/64.0, 54/64.0, 22/64.0 },
        {  3/64.0, 35/64.0, 11/64.0, 43/64.0,  1/64.0, 33/64.0,  9/64.0, 41/64.0 },
        { 51/64.0, 19/64.0, 59/64.0, 27/64.0, 49/64.0, 17/64.0, 57/64.0, 25/64.0 },
        { 15/64.0, 47/64.0,  7/64.0, 39/64.0, 13/64.0, 45/64.0,  5/64.0, 37/64.0 },
        { 63/64.0, 31/64.0, 55/64.0, 23/64.0, 61/64.0, 29/64.0, 53/64.0, 21/64.0 }
    };

    public static BufferedImage applyDithering(BufferedImage input, ColorPalette palette, PixelConfig.DitherType type) {
        return applyDithering(input, palette, type, 1.0);
    }

    public static BufferedImage applyDithering(BufferedImage input, ColorPalette palette, PixelConfig.DitherType type, double strength) {
        double clampedStrength = Math.max(0.0, Math.min(1.0, strength));
        if (input == null || palette == null || type == PixelConfig.DitherType.NONE || clampedStrength <= 0.001) {
            return applySimpleQuantization(input, palette);
        }

        if (type == PixelConfig.DitherType.FLOYD_STEINBERG) {
            return applyFloydSteinberg(input, palette, (float) clampedStrength);
        } else if (type == PixelConfig.DitherType.BAYER_4X4 || type == PixelConfig.DitherType.BAYER_8X8) {
            int width = input.getWidth();
            int height = input.getHeight();
            BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

            double[][] matrix = (type == PixelConfig.DitherType.BAYER_4X4) ? BAYER_4X4 : BAYER_8X8;
            int mSize = matrix.length;
            double spread = 64.0 * clampedStrength;

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int argb = input.getRGB(x, y);
                    int alpha = (argb >> 24) & 0xFF;
                    if (alpha < 10) {
                        output.setRGB(x, y, 0);
                        continue;
                    }

                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;

                    double threshold = matrix[y % mSize][x % mSize] - 0.5;
                    int nr = Math.min(255, Math.max(0, (int) Math.round(r + threshold * spread)));
                    int ng = Math.min(255, Math.max(0, (int) Math.round(g + threshold * spread)));
                    int nb = Math.min(255, Math.max(0, (int) Math.round(b + threshold * spread)));

                    int closest = palette.findClosestColor((alpha << 24) | (nr << 16) | (ng << 8) | nb);
                    output.setRGB(x, y, closest);
                }
            }
            return output;
        }

        return applySimpleQuantization(input, palette);
    }

    public static BufferedImage applySimpleQuantization(BufferedImage input, ColorPalette palette) {
        if (input == null) return null;
        int width = input.getWidth();
        int height = input.getHeight();
        if (NativeCore.isAvailable() && palette != null && palette.getColors().length > 0) {
            BufferedImage argb = com.pixelart.model.ImageLayer.ensureIntArgb(input);
            int[] in = ((java.awt.image.DataBufferInt) argb.getRaster().getDataBuffer()).getData();
            int[] out = NativeCore.trySimpleQuantize(in, palette.getColors());
            if (out != null && out.length == in.length) {
                BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                int[] dst = ((java.awt.image.DataBufferInt) output.getRaster().getDataBuffer()).getData();
                System.arraycopy(out, 0, dst, 0, out.length);
                return output;
            }
        }
        return applySimpleQuantizationJava(input, palette);
    }

    public static BufferedImage applySimpleQuantizationJava(BufferedImage input, ColorPalette palette) {
        if (input == null) return null;
        int width = input.getWidth();
        int height = input.getHeight();
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = input.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                if (alpha < 10) {
                    output.setRGB(x, y, 0);
                    continue;
                }
                int closest = palette != null ? palette.findClosestColor(argb) : argb;
                output.setRGB(x, y, closest);
            }
        }
        return output;
    }

    public static BufferedImage applyFloydSteinberg(BufferedImage input, ColorPalette palette, float strength) {
        int width = input.getWidth();
        int height = input.getHeight();
        if (NativeCore.isAvailable() && palette != null && palette.getColors().length > 0) {
            BufferedImage argb = com.pixelart.model.ImageLayer.ensureIntArgb(input);
            int[] in = ((java.awt.image.DataBufferInt) argb.getRaster().getDataBuffer()).getData();
            int[] out = NativeCore.tryFloydSteinbergDither(in, width, height, palette.getColors(), strength);
            if (out != null && out.length == in.length) {
                BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                int[] dst = ((java.awt.image.DataBufferInt) output.getRaster().getDataBuffer()).getData();
                System.arraycopy(out, 0, dst, 0, out.length);
                return output;
            }
        }
        return applyFloydSteinbergJava(input, palette, strength);
    }

    public static BufferedImage applyFloydSteinbergJava(BufferedImage input, ColorPalette palette, float strength) {
        int width = input.getWidth();
        int height = input.getHeight();

        float[][][] buffer = new float[height][width][4];

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = input.getRGB(x, y);
                buffer[y][x][0] = (argb >> 24) & 0xFF;
                buffer[y][x][1] = (argb >> 16) & 0xFF;
                buffer[y][x][2] = (argb >> 8) & 0xFF;
                buffer[y][x][3] = argb & 0xFF;
            }
        }

        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int alpha = Math.min(255, Math.max(0, Math.round(buffer[y][x][0])));
                if (alpha < 10) {
                    output.setRGB(x, y, 0);
                    continue;
                }

                int r = Math.min(255, Math.max(0, Math.round(buffer[y][x][1])));
                int g = Math.min(255, Math.max(0, Math.round(buffer[y][x][2])));
                int b = Math.min(255, Math.max(0, Math.round(buffer[y][x][3])));

                int oldColor = (alpha << 24) | (r << 16) | (g << 8) | b;
                int newColor = palette.findClosestColor(oldColor);
                output.setRGB(x, y, newColor);

                int nr = (newColor >> 16) & 0xFF;
                int ng = (newColor >> 8) & 0xFF;
                int nb = newColor & 0xFF;

                float errR = (r - nr) * strength;
                float errG = (g - ng) * strength;
                float errB = (b - nb) * strength;

                addError(buffer, x + 1, y, errR * 7 / 16f, errG * 7 / 16f, errB * 7 / 16f, width, height);
                addError(buffer, x - 1, y + 1, errR * 3 / 16f, errG * 3 / 16f, errB * 3 / 16f, width, height);
                addError(buffer, x, y + 1, errR * 5 / 16f, errG * 5 / 16f, errB * 5 / 16f, width, height);
                addError(buffer, x + 1, y + 1, errR * 1 / 16f, errG * 1 / 16f, errB * 1 / 16f, width, height);
            }
        }

        return output;
    }

    private static void addError(float[][][] buffer, int x, int y, float errR, float errG, float errB, int width, int height) {
        if (x >= 0 && x < width && y >= 0 && y < height) {
            buffer[y][x][1] += errR;
            buffer[y][x][2] += errG;
            buffer[y][x][3] += errB;
        }
    }
}
