package eldermod;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The optional decorations around the outside of the menu. */
final class Decor {
    /** Settings key and name of each decoration. */
    static final String[][] PARTS = {
        {"glow", "Soft Glow"}, {"corners", "Corner Gems"}, {"runner", "Running Light"},
        {"embers", "Floating Embers"}, {"icons", "Side Charms"}, {"crown", "Crown On Top"}
    };
    static final String[] AMOUNTS = {"Few", "Some", "Lots"};
    static final String[] CHARMS = {"Gems", "Mining", "Elder", "Treasure"};
    private static final String[][] ITEMS = {
        {"emerald", "diamond", "amethyst_shard"},
        {"diamond_pickaxe", "torch", "raw_gold"},
        {"echo_shard", "heart_of_the_sea", "nether_star"},
        {"filled_map", "gold_ingot", "ender_chest"}
    };

    static boolean on(Settings s, String part) {
        return "true".equals(s.get("decor." + part, part.equals("glow") || part.equals("corners") ? "true" : "false"));
    }

    static int colour(Settings s) {
        int c = Theme.pick(s, "decor.colour", 0, Theme.ACCENT_NAMES.length + 1);
        return c == 0 ? Theme.accent(s) : Theme.accentOf(c - 1);
    }

    static void draw(GuiGraphicsExtractor g, Settings s, int x, int y, int w, int h) {
        int colour = colour(s) & 0xFFFFFF;
        long time = System.currentTimeMillis();
        int amount = Theme.pick(s, "decor.amount", 1, AMOUNTS.length);
        if (on(s, "glow")) {
            double pulse = 0.75 + 0.25 * Math.sin(time / 500.0);
            for (int i = 1; i <= 6; i++) {
                Ui.round(g, x - i, y - i, w + i * 2, h + i * 2, (int) ((30 - i * 4) * pulse) << 24 | colour);
            }
        }
        if (on(s, "embers")) {
            int count = new int[] {14, 30, 60}[amount];
            for (int i = 0; i < count; i++) {
                // each ember climbs one side of the menu, swaying as it goes
                double rise = (time / (2600.0 + i * 97 % 1900) + i * 0.6180339) % 1;
                int side = i % 2 == 0 ? x - 6 - i * 13 % 34 : x + w + 5 + i * 17 % 34;
                int ex = side + (int) (Math.sin(time / 400.0 + i) * 4);
                int ey = y + h + 8 - (int) (rise * (h + 16));
                int size = i % 5 == 0 ? 3 : 2;
                g.fill(ex, ey, ex + size, ey + size, (int) (230 * Math.sin(rise * Math.PI)) << 24 | colour);
            }
        }
        if (on(s, "corners")) {
            for (int c = 0; c < 4; c++) {
                int dx = c % 2 == 0 ? 1 : -1, dy = c < 2 ? 1 : -1;
                int cx = c % 2 == 0 ? x - 5 : x + w + 4, cy = c < 2 ? y - 5 : y + h + 4;
                g.fill(Math.min(cx, cx + dx * 20), cy, Math.max(cx, cx + dx * 20) + 1, cy + 1, 0xFF000000 | colour);
                g.fill(cx, Math.min(cy, cy + dy * 20), cx + 1, Math.max(cy, cy + dy * 20) + 1, 0xFF000000 | colour);
                gem(g, cx, cy, 4, 0xFF000000 | colour);
            }
        }
        if (on(s, "crown")) {
            int mid = x + w / 2, bob = (int) Math.round(Math.sin(time / 600.0) * 1.5);
            gem(g, mid, y - 7 + bob, 6, 0xFF000000 | colour);
            gem(g, mid - 15, y - 4 - bob, 3, 0xFF000000 | colour);
            gem(g, mid + 15, y - 4 - bob, 3, 0xFF000000 | colour);
            g.fill(mid - 34, y - 3, mid + 35, y - 2, 0x90000000 | colour);
        }
        if (on(s, "runner")) {
            int round = 2 * (w + h), lights = amount + 1;
            for (int n = 0; n < lights; n++) {
                int head = (int) ((time / 6 + (long) round * n / lights) % round);
                for (int i = 0; i < 26; i++) {
                    int p = Math.floorMod(head - i * 2, round);
                    int px, py;
                    if (p < w) {
                        px = x + p;
                        py = y - 2;
                    } else if (p < w + h) {
                        px = x + w;
                        py = y + p - w;
                    } else if (p < 2 * w + h) {
                        px = x + w - (p - w - h);
                        py = y + h;
                    } else {
                        px = x - 2;
                        py = y + h - (p - 2 * w - h);
                    }
                    g.fill(px, py, px + 2, py + 2, (255 - i * 9) << 24 | colour);
                }
            }
        }
        if (on(s, "icons")) {
            String[] set = ITEMS[Theme.pick(s, "decor.charms", 0, CHARMS.length)];
            for (int i = 0; i < 6; i++) {
                int ix = i < 3 ? x - 26 : x + w + 10;
                int iy = y + h / 6 + (i % 3) * (h / 3) - 8 + (int) Math.round(Math.sin(time / 450.0 + i * 1.7) * 3);
                Ui.item(g, Ui.icon(set[(i + i / 3) % set.length]), ix, iy);
            }
        }
    }

    private static void gem(GuiGraphicsExtractor g, int x, int y, int r, int colour) {
        for (int i = -r; i <= r; i++) {
            int half = r - Math.abs(i);
            g.fill(x - half, y + i, x + half + 1, y + i + 1, i < 0 ? Hud.mix(colour, 0xFFFFFFFF, 0.45) : colour);
        }
    }
}
