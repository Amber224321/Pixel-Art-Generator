package com.pixelart.processor;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.util.*;

/**
 * 外部ライブラリ不要の純Java GIF89a アニメーションエンコーダ。
 * ・255色以下のドット絵は色劣化ゼロでそのままパレット格納
 * ・256色超の通常画像も高速ユニフォーム+代表色量子化で綺麗に出力
 * ・透過ピクセル & restoreToBackgroundColor & 無限ループ完全対応
 */
public final class AnimatedGifWriter {

    private AnimatedGifWriter() {}

    public static void writeGif(File file, List<BufferedImage> frames, int delayMs, int loopCount) throws IOException {
        int[] delays = new int[frames != null ? frames.size() : 0];
        Arrays.fill(delays, delayMs);
        writeGif(file, frames, delays, loopCount);
    }

    public static void writeGif(File file, List<BufferedImage> frames, int[] delaysMs, int loopCount) throws IOException {
        if (frames == null || frames.isEmpty()) {
            throw new IOException("書き出すフレームがありません");
        }
        int width = frames.get(0).getWidth();
        int height = frames.get(0).getHeight();

        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
            // 1. GIF Header
            out.write("GIF89a".getBytes("US-ASCII"));

            // 2. Logical Screen Descriptor (Global Color Table なし = 0x70)
            writeShort(out, width);
            writeShort(out, height);
            out.write(0x70); // Global Color Table Flag = 0, Color Resolution = 7
            out.write(0);    // Background Color Index
            out.write(0);    // Pixel Aspect Ratio

            // 3. Netscape 2.0 Application Extension (ループ設定)
            if (loopCount >= 0) {
                out.write(0x21);
                out.write(0xFF);
                out.write(11);
                out.write("NETSCAPE2.0".getBytes("US-ASCII"));
                out.write(3);
                out.write(1);
                writeShort(out, loopCount); // 0 = 無限ループ
                out.write(0);
            }

            // 4. 各フレームを個別ディレイで書き出し
            for (int i = 0; i < frames.size(); i++) {
                int delayMs = (delaysMs != null && i < delaysMs.length) ? delaysMs[i] : 100;
                int delayCs = Math.max(2, Math.round(delayMs / 10.0f)); // 1/100秒単位
                BufferedImage frame = ensureSizeAndArgb(frames.get(i), width, height);
                writeFrame(out, frame, width, height, delayCs);
            }

            // 5. GIF Trailer
            out.write(0x3B);
        }
    }

    private static BufferedImage ensureSizeAndArgb(BufferedImage src, int w, int h) {
        if (src.getType() == BufferedImage.TYPE_INT_ARGB && src.getWidth() == w && src.getHeight() == h) {
            return src;
        }
        BufferedImage copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static void writeFrame(OutputStream out, BufferedImage img, int w, int h, int delayCs) throws IOException {
        int[] pixels = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();

        // 透明ピクセルの有無チェック & パレット構築（インデックス0を透明用に予約）
        boolean hasTransparent = false;
        LinkedHashMap<Integer, Integer> exactColors = new LinkedHashMap<>();
        for (int p : pixels) {
            int a = (p >>> 24) & 0xFF;
            if (a < 128) {
                hasTransparent = true;
            } else {
                int rgb = p & 0xFFFFFF;
                if (!exactColors.containsKey(rgb) && exactColors.size() <= 255) {
                    exactColors.put(rgb, exactColors.size() + 1);
                }
            }
        }

        int[] colorTable = new int[256];
        byte[] indexed = new byte[w * h];

        if (exactColors.size() <= 255) {
            // 255色以下：完全ロスレスパレット
            for (Map.Entry<Integer, Integer> e : exactColors.entrySet()) {
                colorTable[e.getValue()] = e.getKey();
            }
            for (int i = 0; i < pixels.length; i++) {
                int p = pixels[i];
                if (((p >>> 24) & 0xFF) < 128) {
                    indexed[i] = 0;
                } else {
                    indexed[i] = (byte) (int) exactColors.get(p & 0xFFFFFF);
                }
            }
        } else {
            // 256色超：RGB 6x7x6 (=252色) の高速ユニフォーム量子化（インデックス1〜252を使用）
            int idx = 1;
            for (int r = 0; r < 6; r++) {
                for (int g = 0; g < 7; g++) {
                    for (int b = 0; b < 6; b++) {
                        int rr = r * 51;
                        int gg = Math.min(255, (int) Math.round(g * (255.0 / 6.0)));
                        int bb = b * 51;
                        colorTable[idx++] = (rr << 16) | (gg << 8) | bb;
                    }
                }
            }
            for (int i = 0; i < pixels.length; i++) {
                int p = pixels[i];
                if (((p >>> 24) & 0xFF) < 128) {
                    indexed[i] = 0;
                } else {
                    int r = ((p >>> 16) & 0xFF) * 5 / 255;
                    int g = ((p >>> 8) & 0xFF) * 6 / 255;
                    int b = (p & 0xFF) * 5 / 255;
                    indexed[i] = (byte) (1 + r * 42 + g * 6 + b);
                }
            }
        }

        // Graphic Control Extension
        out.write(0x21);
        out.write(0xF9);
        out.write(4);
        // Disposal method = 2 (restore to background color = 0x08) | transparent flag (0x01)
        int packedGce = 0x08 | (hasTransparent ? 0x01 : 0x00);
        out.write(packedGce);
        writeShort(out, delayCs);
        out.write(0); // Transparent Color Index = 0
        out.write(0); // Block Terminator

        // Image Descriptor (Local Color Table = 256色 -> 0x87)
        out.write(0x2C);
        writeShort(out, 0);
        writeShort(out, 0);
        writeShort(out, w);
        writeShort(out, h);
        out.write(0x87); // Local Color Table Flag = 1, Size = 7 (2^(7+1) = 256)

        // Local Color Table (256 * 3 bytes)
        for (int i = 0; i < 256; i++) {
            int rgb = colorTable[i];
            out.write((rgb >>> 16) & 0xFF);
            out.write((rgb >>> 8) & 0xFF);
            out.write(rgb & 0xFF);
        }

        // LZW Image Data
        encodeLzw(out, indexed, 8);
    }

    private static void encodeLzw(OutputStream out, byte[] pixels, int minCodeSize) throws IOException {
        out.write(minCodeSize);
        int clearCode = 1 << minCodeSize;
        int endCode = clearCode + 1;

        LzwBitStream bits = new LzwBitStream(out);
        int codeSize = minCodeSize + 1;
        int nextCode = endCode + 1;
        int maxCodeLimit = 1 << codeSize;

        // 高速配列ベースのハッシュテーブル（GC負荷を抑える）
        final int HASH_SIZE = 5003;
        int[] keys = new int[HASH_SIZE];
        int[] vals = new int[HASH_SIZE];
        Arrays.fill(keys, -1);

        bits.writeBits(clearCode, codeSize);
        int prefix = pixels[0] & 0xFF;

        for (int i = 1; i < pixels.length; i++) {
            int k = pixels[i] & 0xFF;
            int key = (prefix << 8) | k;
            int hash = (key & 0x7FFFFFFF) % HASH_SIZE;

            boolean found = false;
            while (keys[hash] != -1) {
                if (keys[hash] == key) {
                    prefix = vals[hash];
                    found = true;
                    break;
                }
                hash = (hash + 1) % HASH_SIZE;
            }

            if (!found) {
                bits.writeBits(prefix, codeSize);
                if (nextCode < 4096) {
                    keys[hash] = key;
                    vals[hash] = nextCode++;
                    if (nextCode > maxCodeLimit && codeSize < 12) {
                        codeSize++;
                        maxCodeLimit = 1 << codeSize;
                    }
                } else {
                    bits.writeBits(clearCode, codeSize);
                    Arrays.fill(keys, -1);
                    codeSize = minCodeSize + 1;
                    nextCode = endCode + 1;
                    maxCodeLimit = 1 << codeSize;
                }
                prefix = k;
            }
        }

        bits.writeBits(prefix, codeSize);
        bits.writeBits(endCode, codeSize);
        bits.flush();
        out.write(0); // Block Terminator
    }

    private static final class LzwBitStream {
        private final OutputStream out;
        private final byte[] buf = new byte[255];
        private int bufCount = 0;
        private int curAccum = 0;
        private int curBits = 0;

        LzwBitStream(OutputStream out) {
            this.out = out;
        }

        void writeBits(int code, int numBits) throws IOException {
            curAccum |= (code << curBits);
            curBits += numBits;
            while (curBits >= 8) {
                buf[bufCount++] = (byte) (curAccum & 0xFF);
                if (bufCount == 255) flushBuffer();
                curAccum >>>= 8;
                curBits -= 8;
            }
        }

        void flush() throws IOException {
            if (curBits > 0) {
                buf[bufCount++] = (byte) (curAccum & 0xFF);
            }
            flushBuffer();
        }

        private void flushBuffer() throws IOException {
            if (bufCount > 0) {
                out.write(bufCount);
                out.write(buf, 0, bufCount);
                bufCount = 0;
            }
        }
    }

    private static void writeShort(OutputStream out, int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
    }
}
