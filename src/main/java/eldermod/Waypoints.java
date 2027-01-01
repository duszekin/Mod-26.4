package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The player's own markers, shared with the Places tab and the !mark command. */
final class Waypoints {
    static final int[] COLOURS = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5588FF, 0xFF55FF, 0xFFFFFF};
    static final String[] SHAPES = {"Square", "Diamond", "Cross", "Ring", "Flag"};
    private static int ticks;

    record Point(String key, String name, int x, int y, int z, int colour, int shape, boolean hidden) {}

    static List<Point> all() {
        Settings s = ElderHelper.settings;
        List<Point> out = new ArrayList<>();
        for (String key : s.data.stringPropertyNames()) {
            if (!key.startsWith("mark.")) continue;
            String[] k = key.split("\\.");
            String[] at = s.data.getProperty(key).split(",");
            try {
                out.add(new Point(key, Guide.pretty(k[1]), Integer.parseInt(at[0]), Integer.parseInt(at[1]),
                    Integer.parseInt(at[2]), COLOURS[Theme.pick(s, "wpc." + key, 0, COLOURS.length)],
                    Theme.pick(s, "wps." + key, Theme.pick(s, "minimap.shape", 0, SHAPES.length), SHAPES.length),
                    "true".equals(s.get("wph." + key, "false"))));
            } catch (RuntimeException e) {
                // a hand-edited entry that cannot be read is skipped
            }
        }
        out.sort(Comparator.comparing(Point::name).thenComparing(Point::key));
        return out;
    }

    static void add(String name, int x, int y, int z) {
        Settings s = ElderHelper.settings;
        String clean = Guide.key(name).replaceAll("[^a-z0-9_]", "");
        if (clean.isEmpty()) clean = "waypoint";
        int n = 0;
        while (s.data.containsKey("mark." + clean + "." + n)) n++;
        s.set("wpc.mark." + clean + "." + n, all().size() % COLOURS.length);
        s.set("mark." + clean + "." + n, x + "," + y + "," + z);
    }

    static void nextColour(Point p) {
        Settings s = ElderHelper.settings;
        s.set("wpc." + p.key(), (Theme.pick(s, "wpc." + p.key(), 0, COLOURS.length) + 1) % COLOURS.length);
    }

    static void nextShape(Point p) {
        ElderHelper.settings.set("wps." + p.key(), (p.shape() + 1) % SHAPES.length);
    }

    static void hide(Point p) {
        ElderHelper.settings.set("wph." + p.key(), !p.hidden());
    }

    static void remove(Point p) {
        ElderHelper.settings.remove("wps." + p.key());
        ElderHelper.settings.remove("wph." + p.key());
        ElderHelper.settings.remove(p.key());
        ElderHelper.settings.remove("wpc." + p.key());
    }

    /** A coloured pillar of dust at each nearby waypoint. */
    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || ++ticks % 10 != 0 || !ElderHelper.settings.on("waypoint.beams")) return;
        for (Point p : all()) {
            if (Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ()) > 64) continue;
            for (int i = 0; i < 20; i++) {
                mc.level.addParticle(new DustParticleOptions(p.colour(), 1.4f), p.x() + 0.5, p.y() + i * 0.6, p.z() + 0.5, 0, 0, 0);
            }
        }
    }
}
