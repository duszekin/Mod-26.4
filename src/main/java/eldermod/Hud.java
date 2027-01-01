package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The panels on the game screen. Each one can be switched on, moved, resized and styled. */
final class Hud {
    static final String[] TIMER_MODES = {"All Mines", "Next One Only", "Open And Next"};
    static final String[] STYLES = {"Royal", "Glass", "Neon", "Minimal"};
    private static final int GREEN = 0xFF62E07A, GREY = 0xFFAAB0C0, SOON = 0xFFFFC94A;

    /** x and y are the default place, in thousandths of the free screen space. */
    enum Box {
        TIMERS("timers", "Elder Mine Timers", false, 0, 300),
        TREASURE("treasure", "Treasure Maps", true, 1000, 20),
        XP("xp", "Prestige Progress", false, 1000, 250),
        SESSION("session", "This Session", false, 0, 20),
        STATS("stats", "Server Stats", false, 0, 550),
        BOOST("boost", "Boosters", true, 500, 0),
        MUSIC("music", "Current Song", false, 0, 750),
        COORDS("coords", "Coordinates", false, 1000, 750),
        GUIDE("guide", "Guide Target", false, 500, 120),
        MINIMAP("minimap", "Minimap", false, 1000, 0),
        REMNANTS("remnants", "Remnants", true, 500, 200);

        final String key, title;
        final boolean startsOn;
        final int x, y;

        Box(String key, String title, boolean startsOn, int x, int y) {
            this.key = key;
            this.title = title;
            this.startsOn = startsOn;
            this.x = x;
            this.y = y;
        }

        boolean on(Settings s) {
            return "true".equals(s.get("hud." + key, String.valueOf(startsOn)));
        }

        void flip(Settings s) {
            s.set("hud." + key, !on(s));
        }

        /** Size in percent. */
        int size(Settings s) {
            return Math.max(50, Math.min(200, s.number("hud." + key + ".percent", 100)));
        }

        void resize(Settings s, int by) {
            s.set("hud." + key + ".percent", Math.max(50, Math.min(200, size(s) + by)));
        }

        int style(Settings s) {
            return Theme.pick(s, "hud." + key + ".style", 0, STYLES.length);
        }

        /** 0 follows the menu colour, otherwise one of the accent colours. */
        int colour(Settings s) {
            return Theme.pick(s, "hud." + key + ".colour", 0, Theme.ACCENT_NAMES.length + 1);
        }

        int accent(Settings s) {
            int c = colour(s);
            return c == 0 ? Theme.accent(s) : Theme.accentOf(c - 1);
        }

        boolean header(Settings s) {
            return s.on("hud." + key + ".header");
        }

        boolean bars(Settings s) {
            return s.on("hud." + key + ".bars");
        }

        static final String[] PARTS = {".x", ".y", ".percent", ".style", ".colour", ".header", ".bars",
            ".text", ".back", ".opacity"};

        /** 0 follows the menu, otherwise one of the choices. */
        int look(Settings s, String part, int choices) {
            return Theme.pick(s, "hud." + key + part, 0, choices + 1);
        }

        int textColour(Settings s) {
            int c = look(s, ".text", Theme.TEXT_NAMES.length);
            return c == 0 ? Theme.text(s) : Theme.textOf(c - 1);
        }

        int background(Settings s) {
            int b = look(s, ".back", Theme.BACK_NAMES.length), o = look(s, ".opacity", Theme.OPACITY.length);
            int colour = b == 0 ? Theme.background(s) & 0xFFFFFF : Theme.backOf(b - 1);
            int alpha = o == 0 ? Theme.background(s) >>> 24 : Theme.OPACITY[o - 1] * 255 / 100;
            return alpha << 24 | colour;
        }

        void reset(Settings s) {
            for (String part : PARTS) {
                s.remove("hud." + key + part);
            }
        }

        Item icon() {
            return switch (this) {
                case TIMERS -> Items.CLOCK;
                case TREASURE -> Items.FILLED_MAP;
                case XP -> Items.NETHER_STAR;
                case SESSION -> Items.DIAMOND_PICKAXE;
                case STATS -> Items.EMERALD;
                case BOOST -> Items.EXPERIENCE_BOTTLE;
                case MUSIC -> Items.JUKEBOX;
                case COORDS -> Items.COMPASS;
                case GUIDE -> Items.ENDER_EYE;
                case MINIMAP -> Items.MAP;
                case REMNANTS -> Items.CRYING_OBSIDIAN;
            };
        }
    }

    /** One line of a panel: text on the left, value on the right and an optional bar (0 to 1, or -1). */
    record Row(String label, String value, int colour, double part) {
        static Row of(String label) {
            return new Row(label, "", 0, -1);
        }

        static Row of(String label, String value) {
            return new Row(label, value, 0, -1);
        }
    }

    /** Where a panel sits on the screen, in normal GUI pixels. */
    record Area(int x, int y, int w, int h) {}

    static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Settings s = ElderHelper.settings;
        if (mc.player == null || !s.on("hud.visible") || mc.gui.screen() instanceof HudEditor) return;
        for (Box box : Box.values()) {
            if (!box.on(s)) continue;
            List<Row> rows = rows(box);
            if (!rows.isEmpty()) draw(g, box, rows);
        }
    }

    static String shortNumber(double n) {
        String[] units = {"", "k", "M", "B", "T"};
        int u = 0;
        while (n >= 1000 && u < units.length - 1) {
            n /= 1000;
            u++;
        }
        return u == 0 ? String.valueOf((long) n) : String.format(Locale.US, n >= 100 ? "%.0f%s" : "%.1f%s", n, units[u]);
    }

    private static String duration(double hours) {
        if (hours > 999) return "a long time";
        long minutes = Math.round(hours * 60);
        return minutes >= 60 ? minutes / 60 + " h " + minutes % 60 + " min" : minutes + " min";
    }

    static List<Row> rows(Box box) {
        Minecraft mc = Minecraft.getInstance();
        Settings s = ElderHelper.settings;
        List<Row> out = new ArrayList<>();
        switch (box) {
            case TIMERS -> timers(s, out);
            case XP -> progress(out);
            case TREASURE -> {
                Treasure t = ElderHelper.treasure;
                for (String line : t.hudLines()) {
                    double part = -1;
                    for (int kind = 0; kind < Treasure.KINDS.length; kind++) {
                        if (line.toLowerCase(Locale.ROOT).contains(Treasure.KINDS[kind][0].toLowerCase(Locale.ROOT)) && t.need(kind) > 0) {
                            part = t.percent(kind) / 100.0;
                        }
                    }
                    out.add(new Row(line, "", 0, part));
                }
            }
            case SESSION -> {
                Session now = ElderHelper.session;
                out.add(Row.of("Time", duration(now.millis() / 3_600_000.0)));
                out.add(Row.of("Blocks Mined", String.format(Locale.US, "%,d", now.blocks())));
                out.add(Row.of("Blocks Per Hour", shortNumber(now.blocksPerHour())));
                if (now.xp() > 0) {
                    out.add(Row.of("XP Gained", shortNumber(now.xp())));
                    out.add(Row.of("XP Per Hour", shortNumber(now.xpPerHour())));
                }
            }
            case STATS -> ElderHelper.server.stats.forEach((name, stat) ->
                out.add(new Row(name, stat.value() + (stat.gained().isEmpty() ? "" : "  " + stat.gained()), 0, -1)));
            case BOOST -> {
                for (int i = 0; i < Boost.KINDS.length; i++) {
                    if (Boost.left(i) > 0) out.add(Row.of(Boost.KINDS[i] + " Boost", Timers.time(Boost.left(i))));
                }
            }
            case MUSIC -> {
                String song = ElderHelper.music.nowPlaying();
                if (!song.isEmpty()) out.add(Row.of(song));
            }
            case COORDS -> {
                if (mc.player != null) {
                    String[] facing = {"South", "West", "North", "East"};
                    out.add(Row.of((int) Math.floor(mc.player.getX()) + "  " + (int) Math.floor(mc.player.getY()) + "  "
                        + (int) Math.floor(mc.player.getZ()), facing[Math.floorMod(Math.round(mc.player.getYRot() / 90f), 4)]));
                }
            }
            case MINIMAP -> out.add(Row.of(""));
            case REMNANTS -> {
                Remnants r = ElderHelper.remnants;
                if (r.count() > 0) out.add(Row.of(r.count() + (r.count() == 1 ? " remnant" : " remnants"), r.nearest()));
            }
            case GUIDE -> {
                Guide guide = ElderHelper.guide;
                if (guide.active()) out.add(Row.of(Guide.pretty(guide.targetName()), String.valueOf(guide.distance(guide.targetName()))));
            }
        }
        return out;
    }

    private static void progress(List<Row> out) {
        Xp xp = ElderHelper.xp;
        double perHour = ElderHelper.session.xpPerHour();
        if (perHour <= 0) perHour = ElderHelper.session.blocksPerHour() * xp.perBlock();
        long need = Math.max(1, xp.needed(xp.rank()));
        double inRank = Math.min(1, xp.done() / (double) need);
        out.add(new Row("Prestige " + xp.prestige(), "Rank " + xp.letter(xp.rank()), SOON, -1));
        if (xp.rank() < xp.ranks() - 1) {
            out.add(new Row("To Rank " + xp.letter(xp.rank() + 1), (int) (inRank * 100) + "%", 0, inRank));
            out.add(new Row("  " + shortNumber(xp.toNextRank()) + " XP left",
                perHour > 0 ? duration(xp.toNextRank() / perHour) : "", GREY, -1));
        }
        if (xp.prestige() < 40) {
            long total = xp.toPrestige();
            long all = 0;
            for (int r = 0; r < xp.ranks(); r++) all += xp.needed(r);
            double part = Math.max(0, Math.min(1, 1 - total / (double) Math.max(1, all)));
            out.add(new Row("To Prestige " + (xp.prestige() + 1), (int) (part * 100) + "%", 0, part));
            out.add(new Row("  " + shortNumber(total) + " XP left", perHour > 0 ? duration(total / perHour) : "", GREY, -1));
        } else {
            out.add(new Row("Max Prestige", "", SOON, -1));
        }
        out.add(new Row(ElderHelper.server.status(), "", ElderHelper.server.liveXp() ? GREEN : GREY, -1));
    }

    private static void timers(Settings s, List<Row> out) {
        long now = System.currentTimeMillis();
        int mode = Theme.pick(s, "hud.timers.mode", 0, TIMER_MODES.length);
        long warn = s.number("warn.minutes", 5) * 60_000L;
        Timers.Mine next = null;
        for (Timers.Mine m : Timers.MINES) {
            if (!s.on("hud.mine." + m.key())) continue;
            if (!m.open(now) && (next == null || m.left(now) < next.left(now))) next = m;
        }
        for (Timers.Mine m : Timers.MINES) {
            if (!s.on("hud.mine." + m.key())) continue;
            boolean open = m.open(now);
            if (mode == 1 && m != next || mode == 2 && m != next && !open) continue;
            double total = open ? Timers.OPEN : m.period() - Timers.OPEN;
            int colour = open ? GREEN : m.left(now) <= warn ? SOON : 0;
            out.add(new Row(m.name(), (open ? "OPEN " : "") + Timers.time(m.left(now)), colour, 1 - m.left(now) / total));
        }
    }

    /** Draws one panel and returns where it ended up. */
    static Area draw(GuiGraphicsExtractor g, Box box, List<Row> rows) {
        Settings s = ElderHelper.settings;
        Font font = Minecraft.getInstance().font;
        int style = box.style(s), accent = box.accent(s);
        boolean header = box.header(s), bars = box.bars(s), moving = s.on("hud.animate");
        String title = box.title;

        int width = header ? font.width(title) + 24 : 40;
        for (Row row : rows) {
            int w = font.width(Text.title(row.label())) + (row.value().isEmpty() ? 0 : font.width(Text.title(row.value())) + 14);
            width = Math.max(width, w);
        }
        boolean minimap = box == Box.MINIMAP;
        if (minimap) width = Math.max(width, 96);
        int pad = 7, w = width + pad * 2, top = header ? 22 : 5;
        int h = top + 3;
        for (Row row : rows) h += bars && row.part() >= 0 ? 16 : 11;
        if (minimap) h = top + width + 7;

        float scale = box.size(s) / 100f;
        int freeX = Math.max(0, g.guiWidth() - (int) Math.ceil(w * scale));
        int freeY = Math.max(0, g.guiHeight() - (int) Math.ceil(h * scale));
        int x = freeX * Math.max(0, Math.min(1000, s.number("hud." + box.key + ".x", box.x))) / 1000;
        int y = freeY * Math.max(0, Math.min(1000, s.number("hud." + box.key + ".y", box.y))) / 1000;

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        frame(g, box.background(s), style, accent, w, h);
        if (header) {
            if (style != 3) g.fillGradient(2, 2, w - 2, 19, alpha(accent, 0x70), alpha(accent, 0x10));
            g.pose().pushMatrix();
            g.pose().translate(5, 4);
            g.pose().scale(0.8f, 0.8f);
            g.item(new ItemStack(box.icon()), 0, 0);
            g.pose().popMatrix();
            g.text(font, title, 22, 7, mix(accent, 0xFFFFFFFF, 0.35), true);
            g.fillGradient(4, 19, w - 4, 20, accent, accent);
        }
        if (minimap) minimap(g, s, pad, top, w - pad * 2);
        int at = top;
        for (Row row : minimap ? List.<Row>of() : rows) {
            int colour = row.colour() != 0 ? row.colour() : box.textColour(s);
            g.text(font, Text.title(row.label()), pad, at, colour, true);
            if (!row.value().isEmpty()) {
                String value = Text.title(row.value());
                g.text(font, value, w - pad - font.width(value), at, row.colour() != 0 ? row.colour() : accent, true);
            }
            at += 11;
            if (bars && row.part() >= 0) {
                bar(g, pad, at - 1, w - pad * 2, Math.max(0, Math.min(1, row.part())),
                    row.colour() != 0 ? row.colour() : accent, moving);
                at += 5;
            }
        }
        g.pose().popMatrix();
        return new Area(x, y, (int) Math.ceil(w * scale), (int) Math.ceil(h * scale));
    }

    private static void minimap(GuiGraphicsExtractor g, Settings s, int x, int y, int size) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        double zoom = new double[] {0.5, 1, 2}[Theme.pick(s, "minimap.zoom", 1, 3)];
        ElderHelper.map.draw(g, x, y, size, size, player.getX(), player.getZ(), zoom);
        int half = size / 2, edge = half - 3;
        int r = 1 + Theme.pick(s, "minimap.size", 0, 3), words = Theme.pick(s, "minimap.labels", 0, 4);
        var font = Minecraft.getInstance().font;
        if (s.on("minimap.waypoints")) {
            for (Waypoints.Point p : Waypoints.all()) {
                if (p.hidden()) continue;
                double offX = (p.x() - player.getX()) * zoom, offZ = (p.z() - player.getZ()) * zoom;
                boolean outside = Math.abs(offX) > edge || Math.abs(offZ) > edge;
                if (outside && !s.on("minimap.edge")) continue;
                // waypoints off the map stick to its edge, pointing the way
                int dx = (int) Math.max(-edge, Math.min(edge, offX)), dz = (int) Math.max(-edge, Math.min(edge, offZ));
                WorldMap.marker(g, x + half + dx, y + half + dz, p.colour(), r, p.shape());
                if (words == 0 || outside) continue;
                String text = words == 1 ? Text.title(p.name())
                    : (int) Math.hypot(p.x() - player.getX(), p.z() - player.getZ()) + "m";
                if (words == 3) text = Text.title(p.name()) + " " + text;
                g.pose().pushMatrix();
                g.pose().translate(x + half + dx, y + half + dz + r + 2);
                g.pose().scale(0.6f, 0.6f);
                g.centeredText(font, text, 0, 0, 0xFF000000 | p.colour());
                g.pose().popMatrix();
            }
        }
        if ("true".equals(s.get("minimap.mines", "false"))) {
            for (Mines.Mine mine : Mines.ALL) {
                int dx = (int) ((mine.x() - player.getX()) * zoom), dz = (int) ((mine.z() - player.getZ()) * zoom);
                if (Math.abs(dx) < edge && Math.abs(dz) < edge) {
                    WorldMap.pin(g, x + half + dx, y + half + dz, mine.unlocked() ? 0x6CE66C : 0x9BA0AE, 1);
                }
            }
        }
        WorldMap.arrow(g, x + half, y + half, player.getYRot());
        g.centeredText(Minecraft.getInstance().font, "N", x + half, y + 2, 0xFFFFFFFF);
    }

    private static void frame(GuiGraphicsExtractor g, int back, int style, int accent, int w, int h) {
        switch (style) {
            case 0 -> { // Royal: double trim with corner jewels
                g.fillGradient(0, 0, w, h, back, mix(back, 0xFF000000, 0.35) & 0x00FFFFFF | back & 0xFF000000);
                g.outline(0, 0, w, h, mix(accent, 0xFF000000, 0.45));
                g.outline(1, 1, w - 2, h - 2, accent);
                for (int cx : new int[] {-1, w - 3}) {
                    for (int cy : new int[] {-1, h - 3}) {
                        g.fill(cx, cy, cx + 4, cy + 4, mix(accent, 0xFF000000, 0.4));
                        g.fill(cx + 1, cy + 1, cx + 3, cy + 3, mix(accent, 0xFFFFFFFF, 0.5));
                    }
                }
            }
            case 1 -> { // Glass
                g.fillGradient(0, 0, w, h, alpha(back, 0x90), alpha(back, 0x50));
                g.fill(0, 0, w, 1, 0x60FFFFFF);
                g.fill(0, h - 1, w, h, alpha(accent, 0x90));
            }
            case 2 -> { // Neon
                g.outline(-2, -2, w + 4, h + 4, alpha(accent, 0x30));
                g.outline(-1, -1, w + 2, h + 2, alpha(accent, 0x70));
                g.fill(0, 0, w, h, back);
                g.outline(0, 0, w, h, accent);
            }
            default -> { // Minimal
                g.fill(0, 0, w, h, back);
                g.fill(0, 0, 2, h, accent);
            }
        }
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int w, double part, int colour, boolean moving) {
        g.fill(x, y, x + w, y + 4, 0xA0000000);
        int filled = (int) Math.round(w * part);
        if (filled <= 0) return;
        g.fillGradient(x, y, x + filled, y + 4, mix(colour, 0xFFFFFFFF, 0.4), mix(colour, 0xFF000000, 0.3));
        if (moving) {
            int shine = (int) (System.currentTimeMillis() % 2200 * (w + 30) / 2200) - 15;
            int from = Math.max(0, shine), to = Math.min(filled, shine + 10);
            if (to > from) g.fill(x + from, y, x + to, y + 4, 0x50FFFFFF);
        }
    }

    static int alpha(int colour, int alpha) {
        return alpha << 24 | colour & 0xFFFFFF;
    }

    static int mix(int a, int b, double part) {
        int r = (int) ((a >> 16 & 255) * (1 - part) + (b >> 16 & 255) * part);
        int gr = (int) ((a >> 8 & 255) * (1 - part) + (b >> 8 & 255) * part);
        int bl = (int) ((a & 255) * (1 - part) + (b & 255) * part);
        return 0xFF000000 | r << 16 | gr << 8 | bl;
    }
}
