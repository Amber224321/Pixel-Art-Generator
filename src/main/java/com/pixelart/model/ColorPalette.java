package com.pixelart.model;

import java.util.List;

public class ColorPalette {

    public enum Category {
        ALL("すべて"),
        RETRO_HARDWARE("レトロ実機"),
        UNIVERSAL("定番・汎用"),
        THEME_MOOD("雰囲気・テーマ");

        private final String displayName;
        Category(String displayName) { this.displayName = displayName; }
        public String getDisplayName() { return displayName; }
        @Override public String toString() { return displayName; }
    }

    public enum Preset {
        // === レトロハード・実機再現系 ===
        GAMEBOY("Game Boy Classic (4色)", Category.RETRO_HARDWARE, new int[]{
            0x0F380F, 0x306230, 0x8BAC0F, 0x9BBC0F
        }),
        GAMEBOY_POCKET("Game Boy Pocket モノクロ (4色)", Category.RETRO_HARDWARE, new int[]{
            0x181818, 0x5A5A5A, 0xA8A8A8, 0xE8E8E8
        }),
        GAMEBOY_COLOR("Game Boy Color ポップ (16色)", Category.RETRO_HARDWARE, new int[]{
            0x101018, 0xF8F8F8, 0xF83838, 0xF88820,
            0xF8E030, 0x40C840, 0x188838, 0x30C8E8,
            0x2868E8, 0x182888, 0x9848D8, 0xF868B8,
            0xF8B898, 0xA86038, 0x98A0A8, 0x505860
        }),
        NES("ファミコン / NES (16色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0xFCFCFC, 0xF83800, 0xE40058,
            0x980088, 0x4000B0, 0x0000A4, 0x0038A8,
            0x0078F8, 0x3CBCFC, 0x00A800, 0x00A844,
            0x58D854, 0xE45C10, 0xF8B800, 0xF8D878
        }),
        MSX("MSX / TMS9918 (15色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0x3EB849, 0x74D07D, 0x5955E0,
            0x8076F1, 0xB95E51, 0x65DBEF, 0xDB6559,
            0xFF897D, 0xCCC35E, 0xDED087, 0x3AA241,
            0xB766B5, 0xCCCCCC, 0xFFFFFF
        }),
        PC98("PC-9801 アナログ (16色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0x222233, 0x555566, 0x9999AA,
            0xEEEEF5, 0x0000BB, 0x3377FF, 0x00BBBB,
            0x008822, 0x44DD44, 0xBB0022, 0xFF4444,
            0xCC33AA, 0xFF99CC, 0xDD8822, 0xFFEE44
        }),
        SEGA_MD("メガドライブ / MD風 (16色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0x242449, 0x494992, 0x6D6DDB,
            0x92B6FF, 0xFFFFFF, 0x920000, 0xDB2424,
            0xFF6D24, 0xFFDB49, 0x246D24, 0x49B649,
            0x2492B6, 0x6D2492, 0xDB49B6, 0xB6926D
        }),
        VIRTUAL_BOY("バーチャルボーイ Red (4色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0x550000, 0xAA0000, 0xFF1A1A
        }),
        CGA("CGA Mode 1 (4色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0x55FFFF, 0xFF55FF, 0xFFFFFF
        }),
        COMMODORE64("Commodore 64 (16色)", Category.RETRO_HARDWARE, new int[]{
            0x000000, 0xFFFFFF, 0x880000, 0xAAFFEE,
            0xCC44CC, 0x00CC55, 0x0000AA, 0xEEEE77,
            0xDD8855, 0x664400, 0xFF7777, 0x333333,
            0x777777, 0xAAFF66, 0x0088FF, 0xBBBBBB
        }),

        // === ドット絵コミュニティ定番・汎用系 ===
        PICO8("PICO-8 (16色)", Category.UNIVERSAL, new int[]{
            0x000000, 0x1D2B53, 0x7E2553, 0x008751,
            0xAB5236, 0x5F574F, 0xC2C3C7, 0xFFF1E8,
            0xFF004D, 0xFFA300, 0xFFEC27, 0x00E436,
            0x29ADFF, 0x83769C, 0xFF77A8, 0xFFCCAA
        }),
        DAWNBRINGER16("DawnBringer 16 (16色)", Category.UNIVERSAL, new int[]{
            0x140C1C, 0x442434, 0x30346D, 0x4E4A4E,
            0x854C30, 0x346524, 0xD04648, 0x757161,
            0x597DCE, 0xD27D2C, 0x8595A1, 0x6DAA2C,
            0xD2AA99, 0x6DC2CA, 0xDAD45E, 0xDEEED6
        }),
        DAWNBRINGER32("DawnBringer 32 (32色)", Category.UNIVERSAL, new int[]{
            0x000000, 0x222034, 0x45283C, 0x663931,
            0x8F563B, 0xDF7126, 0xD9A066, 0xEEC39A,
            0xFBF236, 0x99E550, 0x6ABE30, 0x37946E,
            0x4B692F, 0x524B24, 0x323C39, 0x3F3F74,
            0x306082, 0x5B6EE1, 0x639BFF, 0x5FCDE4,
            0xCBDBFC, 0xFFFFFF, 0x9BADB7, 0x847E87,
            0x696A6A, 0x595652, 0x76428A, 0xAC3232,
            0xD95763, 0xD77BBA, 0x8F974A, 0x8A6F30
        }),
        ENDESGA32("Endesga 32 (32色)", Category.UNIVERSAL, new int[]{
            0xBE4A2F, 0xD77643, 0xEAD4AA, 0xE4A672,
            0xB86F50, 0x733E39, 0x3E2731, 0xA22633,
            0xE43B44, 0xF77622, 0xFEAE34, 0xFEE761,
            0x63C74D, 0x3E8948, 0x265C42, 0x193C3E,
            0x124E89, 0x0099DB, 0x2CE8F5, 0xFFFFFF,
            0xC0CBDC, 0x8B9BB4, 0x5A6988, 0x3A4466,
            0x262B44, 0x181425, 0xFF0044, 0x68386C,
            0xB55088, 0xF6757A, 0xE8B796, 0xC28569
        }),
        SWEETIE16("Sweetie 16 (16色)", Category.UNIVERSAL, new int[]{
            0x1A1C2C, 0x5D275D, 0xB13E53, 0xEF7D57,
            0xFFCD75, 0xA7F070, 0x38B764, 0x257179,
            0x29366F, 0x3B5DC9, 0x41A6F6, 0x73EFF7,
            0xF4F4F4, 0x94B0C2, 0x566C86, 0x333C57
        }),
        RESURRECT64("Resurrect 64 (64色)", Category.UNIVERSAL, new int[]{
            0x2E222F, 0x3E3546, 0x625565, 0x966C6C,
            0xAB947A, 0x694F62, 0x7F708A, 0x9BABB2,
            0xC7DCD0, 0xFFFFFF, 0x6E2727, 0xB33831,
            0xEA4F36, 0xF57D4A, 0xAE2334, 0xE83B3B,
            0xFB6B1D, 0xF79617, 0xF9C22B, 0x7A3045,
            0x9E4539, 0xCD683D, 0xE6904E, 0xFBB954,
            0x4C3E24, 0x676633, 0xA2A947, 0xD5E04B,
            0xFBFF86, 0x165A4C, 0x239063, 0x1EBC73,
            0x91DB69, 0xCDDF6C, 0x313638, 0x374E4A,
            0x547E64, 0x92A984, 0xB2BA90, 0x0B5E65,
            0x0B8A8F, 0x0EAF9B, 0x30E1B9, 0x8FF8E2,
            0x323353, 0x484A77, 0x4D65B4, 0x4D9BE6,
            0x8FD3FF, 0x45293F, 0x6B3E75, 0x905EA9,
            0xA884F3, 0xEAADED, 0x753C54, 0xA24B6F,
            0xCF657F, 0xED8099, 0x831C5D, 0xC32454,
            0xF04F78, 0xF68181, 0xFCA790, 0xFDCBB0
        }),

        // === 雰囲気・テーマ特化系 ===
        CYBERPUNK("Cyberpunk Neon (8色)", Category.THEME_MOOD, new int[]{
            0x0B001A, 0x1A0033, 0x3D0066, 0x800080,
            0xFF007F, 0x00F0FF, 0x7000FF, 0xFFF000
        }),
        UKIYO_E("和風・浮世絵 (16色)", Category.THEME_MOOD, new int[]{
            0x1B1D24, 0x263B59, 0x3B5E8C, 0x6E95B8,
            0xF2E8D5, 0xE3D1B3, 0xC9A97E, 0x8C6B48,
            0x4D3627, 0xA62B2B, 0xD94B38, 0xE88D5A,
            0xD9B44A, 0x4F6B46, 0x7E9965, 0xB8C79B
        }),
        PASTEL_DREAM("パステル / ゆめかわ (12色)", Category.THEME_MOOD, new int[]{
            0x4A3B5C, 0x7C6A99, 0xB8A6D9, 0xE6DCFA,
            0xFFB3D9, 0xFF85B3, 0xFFD1B3, 0xFFF2B3,
            0xC2F5D0, 0x9EE8D8, 0xA8D8FF, 0xFFF9FC
        }),
        SEPIA_ANTIQUE("セピア / アンティーク (8色)", Category.THEME_MOOD, new int[]{
            0x1C110A, 0x3B2416, 0x5E3B25, 0x825538,
            0xA87653, 0xC99E79, 0xE3C5A3, 0xF5E6D0
        }),
        DARK_FANTASY("ダークファンタジー (16色)", Category.THEME_MOOD, new int[]{
            0x0D0A12, 0x1E1726, 0x33283D, 0x52445E,
            0x7D6E8A, 0xB5A8BF, 0xE6DFEB, 0x4A1220,
            0x821D30, 0xBA3845, 0x263847, 0x416075,
            0x6D91A3, 0x6B5226, 0xB89146, 0xF0D278
        }),
        SUNSET_VAPOR("サンセット / ヴェイパー (12色)", Category.THEME_MOOD, new int[]{
            0x120624, 0x2D0F4F, 0x5C1673, 0x9E2180,
            0xE03A80, 0xFF6B6B, 0xFFA35C, 0xFFE07D,
            0x00C2D1, 0x3CF2FF, 0xA8F9FF, 0xFFF6F0
        }),
        FOREST_EARTH("フォレスト / アース (12色)", Category.THEME_MOOD, new int[]{
            0x171A14, 0x2B3322, 0x415232, 0x607A46,
            0x8AA665, 0xBED197, 0x3D2B1F, 0x664833,
            0x916B4F, 0xC49F7E, 0xE3CFAF, 0xF2EDE1
        }),
        GRAYSCALE16("モノクロ 16階調", Category.THEME_MOOD, createGrayscalePalette(16)),
        MONOCHROME_1BIT("モノクロ 1-bit (白黒2色)", Category.THEME_MOOD, new int[]{
            0x000000, 0xFFFFFF
        });

        private final String displayName;
        private final Category category;
        private final int[] colors;

        Preset(String displayName, Category category, int[] colors) {
            this.displayName = displayName;
            this.category = category;
            this.colors = colors;
        }

        public String getDisplayName() { return displayName; }
        public Category getCategory() { return category; }
        public int[] getColors() { return colors; }

        @Override
        public String toString() { return displayName; }
    }

    private final int[] paletteColors;

    public ColorPalette(int[] colors) {
        this.paletteColors = colors != null ? colors.clone() : new int[0];
    }

    public ColorPalette(List<Integer> colors) {
        this.paletteColors = colors.stream().mapToInt(Integer::intValue).toArray();
    }

    public int[] getColors() {
        return paletteColors;
    }

    public int size() {
        return paletteColors.length;
    }

    /**
     * 与えられたRGB色に最も近いパレット色を返します (Redmean RGB色距離法)
     */
    public int findClosestColor(int rgb) {
        if (paletteColors == null || paletteColors.length == 0) {
            return rgb;
        }

        int r1 = (rgb >> 16) & 0xFF;
        int g1 = (rgb >> 8) & 0xFF;
        int b1 = rgb & 0xFF;

        double minDistance = Double.MAX_VALUE;
        int closest = paletteColors[0];

        for (int pColor : paletteColors) {
            int r2 = (pColor >> 16) & 0xFF;
            int g2 = (pColor >> 8) & 0xFF;
            int b2 = pColor & 0xFF;

            double distance = calculateRedmeanDistance(r1, g1, b1, r2, g2, b2);
            if (distance < minDistance) {
                minDistance = distance;
                closest = pColor;
            }
        }

        int alpha = (rgb >> 24) & 0xFF;
        if (alpha == 0 && (rgb & 0xFF000000) != 0) {
            alpha = 255;
        }
        return (alpha << 24) | (closest & 0xFFFFFF);
    }

    public static double calculateRedmeanDistance(int r1, int g1, int b1, int r2, int g2, int b2) {
        long rMean = (r1 + r2) / 2;
        long dr = r1 - r2;
        long dg = g1 - g2;
        long db = b1 - b2;
        return Math.sqrt((((512 + rMean) * dr * dr) >> 8) + 4 * dg * dg + (((767 - rMean) * db * db) >> 8));
    }

    private static int[] createGrayscalePalette(int steps) {
        int[] palette = new int[steps];
        for (int i = 0; i < steps; i++) {
            int val = (int) Math.round((255.0 / (steps - 1)) * i);
            palette[i] = (val << 16) | (val << 8) | val;
        }
        return palette;
    }
}
