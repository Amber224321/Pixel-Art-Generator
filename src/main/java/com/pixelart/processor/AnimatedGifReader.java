package com.pixelart.processor;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 既存のアニメーションGIFを全フレーム展開し、各フレームの位置・disposalMethod・ディレイ(ms)を
 * 正しく合成復元して読み込むリーダー。
 */
public final class AnimatedGifReader {

    public static final int MAX_FRAMES = 120;

    public static final class GifFrame {
        public final BufferedImage image;
        public final int delayMs;

        public GifFrame(BufferedImage image, int delayMs) {
            this.image = image;
            this.delayMs = delayMs;
        }
    }

    public static final class GifData {
        public final int width;
        public final int height;
        public final List<GifFrame> frames;
        public final boolean truncated;

        public GifData(int width, int height, List<GifFrame> frames, boolean truncated) {
            this.width = width;
            this.height = height;
            this.frames = frames;
            this.truncated = truncated;
        }
    }

    private AnimatedGifReader() {}

    public static GifData read(File file) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
        if (!readers.hasNext()) {
            throw new IOException("GIFリーダーが利用できません");
        }
        ImageReader reader = readers.next();

        try (ImageInputStream iis = ImageIO.createImageInputStream(file)) {
            if (iis == null) throw new IOException("ファイルを開けませんでした");
            reader.setInput(iis, false);

            int numFrames = reader.getNumImages(true);
            if (numFrames <= 0) {
                throw new IOException("GIF内にフレームが見つかりません");
            }

            boolean truncated = numFrames > MAX_FRAMES;
            int readCount = Math.min(numFrames, MAX_FRAMES);

            // 論理スクリーンサイズ取得
            int canvasW = -1;
            int canvasH = -1;
            IIOMetadata streamMeta = reader.getStreamMetadata();
            if (streamMeta != null) {
                Node root = streamMeta.getAsTree("javax_imageio_gif_stream_1.0");
                Node lsd = findChild(root, "LogicalScreenDescriptor");
                if (lsd != null) {
                    canvasW = getIntAttr(lsd, "logicalScreenWidth", -1);
                    canvasH = getIntAttr(lsd, "logicalScreenHeight", -1);
                }
            }

            BufferedImage firstImg = reader.read(0);
            if (canvasW <= 0) canvasW = firstImg.getWidth();
            if (canvasH <= 0) canvasH = firstImg.getHeight();

            BufferedImage master = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D masterG = master.createGraphics();
            List<GifFrame> frames = new ArrayList<>(readCount);

            for (int i = 0; i < readCount; i++) {
                BufferedImage frameImg = (i == 0) ? firstImg : reader.read(i);
                IIOMetadata meta = reader.getImageMetadata(i);

                int left = 0, top = 0, fw = frameImg.getWidth(), fh = frameImg.getHeight();
                int delayMs = 100;
                String disposal = "none";

                if (meta != null) {
                    Node root = meta.getAsTree("javax_imageio_gif_image_1.0");
                    Node desc = findChild(root, "ImageDescriptor");
                    if (desc != null) {
                        left = getIntAttr(desc, "imageLeftPosition", 0);
                        top = getIntAttr(desc, "imageTopPosition", 0);
                        fw = getIntAttr(desc, "imageWidth", fw);
                        fh = getIntAttr(desc, "imageHeight", fh);
                    }
                    Node gce = findChild(root, "GraphicControlExtension");
                    if (gce != null) {
                        int delayCs = getIntAttr(gce, "delayTime", 10);
                        delayMs = Math.max(20, delayCs <= 0 ? 100 : delayCs * 10);
                        disposal = getStringAttr(gce, "disposalMethod", "none");
                    }
                }

                // restoreToPrevious 用に描画前状態を退避
                BufferedImage backupBeforeDraw = null;
                if ("restoreToPrevious".equals(disposal)) {
                    backupBeforeDraw = copyImage(master);
                }

                masterG.setComposite(AlphaComposite.SrcOver);
                masterG.drawImage(frameImg, left, top, null);

                // 完成フレームのスナップショットを保存
                frames.add(new GifFrame(copyImage(master), delayMs));

                // 次フレームに向けて disposalMethod を適用
                if ("restoreToBackgroundColor".equals(disposal)) {
                    masterG.setComposite(AlphaComposite.Clear);
                    masterG.fillRect(left, top, fw, fh);
                    masterG.setComposite(AlphaComposite.SrcOver);
                } else if ("restoreToPrevious".equals(disposal) && backupBeforeDraw != null) {
                    masterG.setComposite(AlphaComposite.Src);
                    masterG.drawImage(backupBeforeDraw, 0, 0, null);
                    masterG.setComposite(AlphaComposite.SrcOver);
                }
            }

            masterG.dispose();
            return new GifData(canvasW, canvasH, frames, truncated);
        } finally {
            reader.dispose();
        }
    }

    private static BufferedImage copyImage(BufferedImage src) {
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static Node findChild(Node parent, String name) {
        if (parent == null) return null;
        NodeList list = parent.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (name.equals(n.getNodeName())) return n;
        }
        return null;
    }

    private static int getIntAttr(Node node, String attrName, int def) {
        NamedNodeMap attrs = node.getAttributes();
        if (attrs == null) return def;
        Node item = attrs.getNamedItem(attrName);
        if (item == null) return def;
        try {
            return Integer.parseInt(item.getNodeValue());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String getStringAttr(Node node, String attrName, String def) {
        NamedNodeMap attrs = node.getAttributes();
        if (attrs == null) return def;
        Node item = attrs.getNamedItem(attrName);
        return item != null ? item.getNodeValue() : def;
    }
}
