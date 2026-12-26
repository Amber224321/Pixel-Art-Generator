package com.pixelart.processor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Rust製ネイティブ高速化コア (pixelart_core.dll) への JNI ブリッジ。
 * DLLのロードに失敗した場合でも例外を外へ漏らさず、自動的に Java 実装へフォールバックします。
 */
public final class NativeCore {

    private static final boolean AVAILABLE;
    private static final String LOAD_INFO;

    static {
        boolean loaded = false;
        String info = "Java fallback";

        // 1. リソース (/native/pixelart_core.dll) から一時展開してロード（fatJar / exe 単体対応）
        try (InputStream is = NativeCore.class.getResourceAsStream("/native/pixelart_core.dll")) {
            if (is != null) {
                Path tmpDir = Files.createTempDirectory("pixelart_native_");
                Path tmpDll = tmpDir.resolve("pixelart_core.dll");
                Files.copy(is, tmpDll, StandardCopyOption.REPLACE_EXISTING);
                tmpDll.toFile().deleteOnExit();
                tmpDir.toFile().deleteOnExit();
                System.load(tmpDll.toAbsolutePath().toString());
                loaded = true;
                info = "Rust native (bundled resource)";
            }
        } catch (Throwable ignored) {}

        // 2. 開発時ビルド出力パスからロード
        if (!loaded) {
            try {
                Path devDll = Path.of("native", "pixelart_core", "target", "release", "pixelart_core.dll");
                if (Files.exists(devDll)) {
                    System.load(devDll.toAbsolutePath().toString());
                    loaded = true;
                    info = "Rust native (dev target)";
                }
            } catch (Throwable ignored) {}
        }

        // 3. java.library.path からロード
        if (!loaded) {
            try {
                System.loadLibrary("pixelart_core");
                loaded = true;
                info = "Rust native (library path)";
            } catch (Throwable ignored) {}
        }

        AVAILABLE = loaded;
        LOAD_INFO = info;
    }

    private NativeCore() {}

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    public static String getLoadInfo() {
        return LOAD_INFO;
    }

    /**
     * Rust並列 K-Means 減色パレット抽出。利用不可・失敗時は null を返します。
     */
    public static int[] tryKMeansExtractPalette(int[] argbPixels, int width, int height, int kColors) {
        if (!AVAILABLE || argbPixels == null || width <= 0 || height <= 0 || kColors <= 0) {
            return null;
        }
        try {
            return kmeansExtractPalette(argbPixels, width, height, kColors);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Rust高速セパラブルボックスブラー。利用不可・失敗時は null を返します。
     */
    public static int[] tryBoxBlurArgb(int[] srcArgb, int width, int height, int radius) {
        if (!AVAILABLE || srcArgb == null || width <= 0 || height <= 0 || radius < 0) {
            return null;
        }
        try {
            return boxBlurArgb(srcArgb, width, height, radius);
        } catch (Throwable t) {
            return null;
        }
    }

    private static native int[] kmeansExtractPalette(int[] argbPixels, int width, int height, int kColors);

    private static native int[] boxBlurArgb(int[] srcArgb, int width, int height, int radius);
}
