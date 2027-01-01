package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** The boxes on the game screen. Each one can be switched on, moved and resized. */
final class Hud {
    static final float[] SCALES = {0.6f, 0.75f, 1f, 1.25f, 1.5f};
    static final String[] SCALE_NAMES = {"Tiny", "Small", "Normal", "Large", "Huge"};
    static final String[] TIMER_MODES = {"All Mines", "Next One Only", "Open And Next"};

    /** x and y are the default place, in thousandths of the free screen space. */
    enum Box {
        TIMERS("timers", "Elder Mine Timers", false, 0, 300),
        TREASURE("treasure", "Treasure Maps", true, 1000, 20),
        XP("xp", "XP And Blocks Left", false, 1000, 250),
        STEPS("steps", "Next Step", false, 500, 0),
        MUSIC("music", "Current Song", false, 0, 750),
        COORDS("coords", "Coordinates", false, 1000, 750),
        GUIDE("guide", "Guide Target", false, 500, 120);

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

        int scaleIndex(Settings s) {
            // older versions had one size for everything, used here until this box gets its own
            int old = s.number("hud.size", 0) + 1;
            return Math.max(0, Math.min(SCALES.length - 1, s.number("hud." + key + ".scale", old)));
        }
    }

    /** Where a box sits on the screen, in normal GUI pixels. */
    record Area(int x, int y, int w, int h) {}

    static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Settings s = ElderHelper.settings;
        if (mc.player == null || !s.on("hud.visible") || mc.gui.screen() instanceof HudEditor) return;
        for (Box box : Box.values()) {
            if (!box.on(s)) continue;
            List<String> lines = lines(box);
            if (!lines.isEmpty()) draw(g, box, lines);
        }
    }

    static List<String> lines(Box box) {
        Minecraft mc = Minecraft.getInstance();
        Settings s = ElderHelper.settings;
        List<String> out = new ArrayList<>();
        switch (box) {
            case TIMERS -> timers(s, out);
            case TREASURE -> out.addAll(ElderHelper.treasure.hudLines());
            case XP -> out.addAll(ElderHelper.xp.lines());
            case STEPS -> {
                var open = ElderHelper.steps.open();
                if (!open.isEmpty()) out.add("Next: " + open.get(0).text());
            }
            case MUSIC -> {
                String song = "true".equals(s.get("music.spotify", "false")) && ElderHelper.spotify.connected()
                    ? ElderHelper.spotify.nowPlaying() : ElderHelper.music.nowPlaying();
                if (!song.isEmpty()) out.add("Playing: " + song);
            }
            case COORDS -> {
                if (mc.player != null) {
                    String[] facing = {"South", "West", "North", "East"};
                    out.add("XYZ " + (int) Math.floor(mc.player.getX()) + " " + (int) Math.floor(mc.player.getY()) + " "
                        + (int) Math.floor(mc.player.getZ()) + ", " + facing[Math.floorMod(Math.round(mc.player.getYRot() / 90f), 4)]);
                }
            }
            case GUIDE -> {
                Guide guide = ElderHelper.guide;
                if (guide.active()) out.add("Guiding: " + Guide.pretty(guide.targetName()) + ", " + guide.distance(guide.targetName()));
            }
        }
        return out;
    }

    private static void timers(Settings s, List<String> out) {
        long now = System.currentTimeMillis();
        int mode = Theme.pick(s, "hud.timers.mode", 0, TIMER_MODES.length);
        Timers.Mine next = null;
        for (Timers.Mine m : Timers.MINES) {
            if (!s.on("hud.mine." + m.key())) continue;
            if (!m.open(now) && (next == null || m.left(now) < next.left(now))) next = m;
        }
        for (Timers.Mine m : Timers.MINES) {
            if (!s.on("hud.mine." + m.key())) continue;
            if (mode == 1 && m != next || mode == 2 && m != next && !m.open(now)) continue;
            out.add(m.name() + ": " + (m.open(now) ? "OPEN " : "") + Timers.time(m.left(now)));
        }
    }

    /** Draws one box and returns where it ended up. */
    static Area draw(GuiGraphicsExtractor g, Box box, List<String> lines) {
        Settings s = ElderHelper.settings;
        Font font = Minecraft.getInstance().font;
        float scale = SCALES[box.scaleIndex(s)];
        List<String> shown = lines.stream().map(Text::title).toList();
        int width = 0;
        for (String line : shown) width = Math.max(width, font.width(line));
        int w = width + 8, h = shown.size() * 11 + 5;
        int freeX = Math.max(0, g.guiWidth() - (int) Math.ceil(w * scale));
        int freeY = Math.max(0, g.guiHeight() - (int) Math.ceil(h * scale));
        int x = freeX * Math.max(0, Math.min(1000, s.number("hud." + box.key + ".x", box.x))) / 1000;
        int y = freeY * Math.max(0, Math.min(1000, s.number("hud." + box.key + ".y", box.y))) / 1000;

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.fill(0, 0, w, h, Theme.background(s));
        g.fill(0, 0, 2, h, Theme.accent(s));
        for (int i = 0; i < shown.size(); i++) g.text(font, shown.get(i), 5, 4 + i * 11, Theme.text(s), true);
        g.pose().popMatrix();
        return new Area(x, y, (int) Math.ceil(w * scale), (int) Math.ceil(h * scale));
    }
}
