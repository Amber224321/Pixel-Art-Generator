package com.pixelart.processor;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;

/**
 * Windows .ico (PNG内包マルチサイズ: 16/32/48/256px) を出力する軽量ライター。
 */
public final class IcoWriter {

    private IcoWriter() {}

    public static void writeIco(BufferedImage source, File file, boolean nearestNeighbor) throws IOException {
        int[] sizes = {16, 32, 48, 256};
        byte[][] pngData = new byte[sizes.length][];

        for (int i = 0; i < sizes.length; i++) {
            int sz = sizes[i];
            BufferedImage scaled = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                nearestNeighbor ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            double ratio = Math.min((double) sz / source.getWidth(), (double) sz / source.getHeight());
            int dw = Math.max(1, (int) Math.round(source.getWidth() * ratio));
            int dh = Math.max(1, (int) Math.round(source.getHeight() * ratio));
            g.drawImage(source, (sz - dw) / 2, (sz - dh) / 2, dw, dh, null);
            g.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", baos);
            pngData[i] = baos.toByteArray();
        }

        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            // ICONDIR (6 bytes)
            writeShortLE(dos, 0);              // reserved
            writeShortLE(dos, 1);              // type = 1 (ICO)
            writeShortLE(dos, sizes.length);   // count

            int offset = 6 + sizes.length * 16;
            for (int i = 0; i < sizes.length; i++) {
                int dim = sizes[i] >= 256 ? 0 : sizes[i];
                dos.writeByte(dim);            // width
                dos.writeByte(dim);            // height
                dos.writeByte(0);              // color count
                dos.writeByte(0);              // reserved
                writeShortLE(dos, 1);          // planes
                writeShortLE(dos, 32);         // bit count
                writeIntLE(dos, pngData[i].length);
                writeIntLE(dos, offset);
                offset += pngData[i].length;
            }
            for (byte[] data : pngData) {
                dos.write(data);
            }
        }
    }

    private static void writeShortLE(DataOutputStream dos, int val) throws IOException {
        dos.writeByte(val & 0xFF);
        dos.writeByte((val >>> 8) & 0xFF);
    }

    private static void writeIntLE(DataOutputStream dos, int val) throws IOException {
        dos.writeByte(val & 0xFF);
        dos.writeByte((val >>> 8) & 0xFF);
        dos.writeByte((val >>> 16) & 0xFF);
        dos.writeByte((val >>> 24) & 0xFF);
    }
}
