package com.ad_astranautics.core.client.scanner;

import net.minecraft.client.gui.GuiGraphics;

public final class Ti69HudIcons {

    private static final String[] ATMOSPHERE_GRID = {
            "..####..",
            ".#**..#.",
            "#*.#...#",
            "#.....##",
            "#....###",
            "#..#####",
            ".#.###.#",
            "..####.."
    };

    private static final String[] TEMPERATURE_GRID = {
            ".##.....",
            "#..#....",
            "#.r.#...",
            ".#.r.#..",
            "..#.rr#.",
            "...#RRR#",
            "...#RRR#",
            "....###."
    };

    private static final String[] GRAVITY_GRID = {
            "...##...",
            "..#..#..",
            "...##...",
            "...##...",
            "#..##..#",
            "#..##..#",
            ".######.",
            "..####.."
    };

    private static final String[] CHECK_GRID = {
            ".....#",
            "....##",
            "#..##.",
            "####..",
            ".##..."
    };

    private static final String[] CROSS_GRID = {
            "#...#",
            ".#.#.",
            "..#..",
            ".#.#.",
            "#...#"
    };

    private Ti69HudIcons() {}

    public static void drawAtmosphereIcon(GuiGraphics gg, int x, int y, int alpha) {
        int outline = (alpha << 24) | 0xD2DCE8;
        int highlight = (alpha << 24) | 0xF5FAFF;
        for (int py = 0; py < ATMOSPHERE_GRID.length; py++) {
            String row = ATMOSPHERE_GRID[py];
            for (int px = 0; px < row.length(); px++) {
                char ch = row.charAt(px);
                if (ch == '#') {
                    gg.fill(x + px, y + py, x + px + 1, y + py + 1, outline);
                } else if (ch == '*') {
                    gg.fill(x + px, y + py, x + px + 1, y + py + 1, highlight);
                }
            }
        }
    }

    public static void drawTemperatureIcon(GuiGraphics gg, int x, int y, int alpha) {
        int glass = (alpha << 24) | 0xDDE5EE;
        int stem = (alpha << 24) | 0xD64A4A;
        int bulb = (alpha << 24) | 0xEE5C5C;
        for (int py = 0; py < TEMPERATURE_GRID.length; py++) {
            String row = TEMPERATURE_GRID[py];
            for (int px = 0; px < row.length(); px++) {
                char ch = row.charAt(px);
                int col = switch (ch) {
                    case '#' -> glass;
                    case 'r' -> stem;
                    case 'R' -> bulb;
                    default -> 0;
                };
                if (col != 0) {
                    gg.fill(x + px, y + py, x + px + 1, y + py + 1, col);
                }
            }
        }
    }

    public static void drawGravityIcon(GuiGraphics gg, int x, int y, int alpha) {
        int col = (alpha << 24) | 0xD5DFEB;
        for (int py = 0; py < GRAVITY_GRID.length; py++) {
            String row = GRAVITY_GRID[py];
            for (int px = 0; px < row.length(); px++) {
                if (row.charAt(px) == '#') {
                    gg.fill(x + px, y + py, x + px + 1, y + py + 1, col);
                }
            }
        }
    }

    public static void drawOxygenStatusMark(GuiGraphics gg, int x, int y, boolean breathable, int alpha) {
        String[] grid = breathable ? CHECK_GRID : CROSS_GRID;
        int col = (alpha << 24) | (breathable ? 0x9BD99B : 0xD18A8A);
        for (int py = 0; py < grid.length; py++) {
            String row = grid[py];
            for (int px = 0; px < row.length(); px++) {
                if (row.charAt(px) == '#') {
                    gg.fill(x + px, y + py, x + px + 1, y + py + 1, col);
                }
            }
        }
    }
}
