package com.pixelart.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.SVGPath;

/**
 * 絵文字に依存しない解像度非依存のSVGベクターアイコンユーティリティ。
 */
public final class Icons {

    private Icons() {}

    public static final String FOLDER_OPEN =
        "M2 6a2 2 0 0 1 2-2h5l2 2h9a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6z";

    public static final String DOWNLOAD =
        "M12 3v12m0 0l-4-4m4 4l4-4M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2";

    public static final String ZOOM_IN =
        "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zm0 3v8m-4-4h8m5.5 9.5L16.5 16.5";

    public static final String ZOOM_OUT =
        "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zm-4 7h8m5.5 9.5L16.5 16.5";

    public static final String FIT_SCREEN =
        "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5";

    public static final String GRID =
        "M3 3h18v18H3V3zm0 6h18M3 15h18M9 3v18M15 3v18";

    public static final String RESET =
        "M4 12a8 8 0 1 1 2.34 5.66M4 12V7m0 5h5";

    public static final String IMAGE_UPLOAD =
        "M4 16l4.5-4.5a2 2 0 0 1 2.8 0L16 16m-2-2l1.5-1.5a2 2 0 0 1 2.8 0L20 14M6 20h12a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2z";

    public static final String SPARKLES =
        "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z";

    // ツールバー用アイコン
    public static final String HAND =
        "M9 11V5a1.5 1.5 0 0 1 3 0v5m0-4a1.5 1.5 0 0 1 3 0v4m0-2a1.5 1.5 0 0 1 3 0v5a6 6 0 0 1-6 6h-1a6 6 0 0 1-5-3l-2.5-4a1.5 1.5 0 0 1 2.5-1.5L9 13V6";

    public static final String CROP =
        "M6 2v14a2 2 0 0 0 2 2h14M18 22V8a2 2 0 0 0-2-2H2";

    public static final String SELECT_RECT =
        "M4 7V4h3M17 4h3v3M20 17v3h-3M7 20H4v-3M10 4h4M10 20h4M4 10v4M20 10v4";

    public static final String MAGIC_WAND =
        "M15 4V2m0 14v-2M8 9h2m10 0h2m-4.2-3.8l1.4-1.4M10.8 12.2L3 20l1 1 7.8-7.8M11.8 5.2l-1.4-1.4";

    public static final String PEN =
        "M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z";

    public static final String ERASER =
        "M20 20H7L3 16a2 2 0 0 1 0-2.8l9.9-9.9a2 2 0 0 1 2.8 0l5 5a2 2 0 0 1 0 2.8L12 20";

    public static final String BUCKET =
        "M19 11l-8-8-8.5 8.5a2.1 2.1 0 0 0 0 3l5 5a2.1 2.1 0 0 0 3 0L19 11zM5 10h14m2 5s2 2.2 2 3.5a2 2 0 0 1-4 0c0-1.3 2-3.5 2-3.5z";

    public static final String EYEDROPPER =
        "M20.7 3.3a2.4 2.4 0 0 0-3.4 0L14 6.6l-1.3-1.3-1.4 1.4 1.3 1.3-7.6 7.6V19h3.4l7.6-7.6 1.3 1.3 1.4-1.4-1.3-1.3 3.3-3.3a2.4 2.4 0 0 0 0-3.4z";

    public static final String SHAPE =
        "M4 4h9v9H4V4zm10 6a5 5 0 1 1 0 10 5 5 0 0 1 0-10z";

    public static final String TEXT =
        "M4 6V4h16v2M12 4v16M9 20h6";

    public static final String UNDO =
        "M9 14L4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 0 11H11";

    public static final String REDO =
        "M15 14l5-5-5-5M20 9H9.5a5.5 5.5 0 0 0 0 11H13";

    public static final String TRASH =
        "M3 6h18M8 6V4h8v2m-9 0l1 14h8l1-14";

    public static final String COPY =
        "M9 9h11v11H9V9zM5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1";

    public static final String PASTE =
        "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2m1-1h6v3H9V3z";

    public static final String BATCH =
        "M12 2L2 7l10 5 10-5-10-5zM2 12l10 5 10-5M2 17l10 5 10-5";

    public static final String SAVE =
        "M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2zM17 21v-8H7v8M7 3v5h8";

    public static final String ROTATE_LEFT =
        "M7 7H3v4M3.5 11a8.5 8.5 0 1 1 2.2 6.2";

    public static final String ROTATE_RIGHT =
        "M17 7h4v4M20.5 11a8.5 8.5 0 1 0-2.2 6.2";

    public static final String FLIP_H =
        "M12 3v18M8 7l-5 5 5 5V7zm8 0l5 5-5 5V7z";

    public static final String FLIP_V =
        "M3 12h18M7 8l5-5 5 5H7zm0 8l5 5 5-5H7z";

    public static final String PLUS =
        "M12 5v14M5 12h14";

    public static final String LAYERS =
        "M12 3L2 8l10 5 10-5-10-5zM2 13l10 5 10-5";

    public static final String MORE_VERT =
        "M12 5a1 1 0 1 0 0.01 0M12 12a1 1 0 1 0 0.01 0M12 19a1 1 0 1 0 0.01 0";

    public static final String CLOSE =
        "M6 6l12 12M18 6L6 18";

    public static final String FILM =
        "M4 4h16v16H4V4zm4 0v16m8-16v16M4 8h4m8 0h4M4 12h16M4 16h4m8 0h4";

    public static final String PIN =
        "M15 4.5l4.5 4.5-2.5 2.5 1 3.5-4.5-4.5-5 5-1.5-1.5 5-5-4.5-4.5 3.5 1L15 4.5z";

    public static final String FILE =
        "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6zm0 0v6h6";

    public static final String SLIDERS =
        "M4 6h16M4 12h16M4 18h16M9 4v4M15 10v4M10 16v4";

    public static final String EYE =
        "M2 12s3.5-6 10-6 10 6 10 6-3.5 6-10 6-10-6-10-6zm10-3a3 3 0 1 0 0 6 3 3 0 0 0 0-6z";

    public static final String PALETTE =
        "M12 3a9 9 0 0 0 0 18h1.5a2.5 2.5 0 0 0 0-5H12a2 2 0 0 1-2-2 2 2 0 0 1 2-2h5a4 4 0 0 0 4-4c0-3-4-5-9-5z";

    public static final String HELP =
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 14h.01M9.5 9a2.5 2.5 0 0 1 5 0c0 1.5-2.5 2-2.5 3.5";

    public static final String CHECK =
        "M5 13l4 4L19 7";

    public static final String INVERT =
        "M12 3a9 9 0 1 0 0 18V3z";

    public static final String SPRITE =
        "M3 3h7v7H3V3zm11 0h7v7h-7V3zM3 14h7v7H3v-7zm11 0h7v7h-7v-7z";

    public static final String KEYBOARD =
        "M3 6h18a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zm3 4h2m3 0h2m3 0h2M7 14h10";

    public static final String INFO =
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 8v6m0-9h.01";

    public static final String MOVE_LAYER =
        "M12 2v20M2 12h20M12 2l-3 3m3-3l3 3M12 22l-3-3m3 3l3-3M2 12l3-3m-3 3l3 3M22 12l-3-3m3 3l-3 3";

    public static final String RULER =
        "M3 7h18v10H3V7zm4 0v4m4-4v3m4-3v4m4-4v3";

    public static final String LASSO =
        "M6 14c-2-2-2-6 1-8s9-2 12 1 2 7-2 9-7 1-9-1m0 0c-1 2 1 4 3 4";

    public static final String GRADIENT =
        "M4 4h16v16H4V4zm0 4h16M4 12h16M4 16h16";

    public static final String TILES =
        "M3 3h8v8H3V3zm10 0h8v8h-8V3zM3 13h8v8H3v-8zm10 0h8v8h-8v-8z";

    public static final String ONION =
        "M12 3c4 3 6 6.5 6 10a6 6 0 1 1-12 0c0-3.5 2-7 6-10zm0 4c2.5 2 3.5 4.2 3.5 6.5a3.5 3.5 0 1 1-7 0";

    public static final String NAVIGATOR =
        "M3 4h18v16H3V4zm10 7h6v7h-6v-7z";

    public static final String CLOCK =
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 4v6l4 2";

    public static final String SCISSORS =
        "M6 6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zm0 7a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zm2.5-3.5L20 5M8.5 14.5L20 19";

    public static final String COLOR_DROP =
        "M12 2.5C12 2.5 5 10.5 5 15a7 7 0 0 0 14 0c0-4.5-7-12.5-7-12.5z";

    public static final String ALIGN_CENTER =
        "M12 3v18M6 8h12M8 16h8";

    public static Node create(String svgContent, double size) {
        SVGPath path = new SVGPath();
        path.setContent(svgContent);
        path.getStyleClass().add("icon-path");
        path.setScaleX(size / 24.0);
        path.setScaleY(size / 24.0);
        return new Group(path);
    }
}
