package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Mob advice by level and navigation to camps and places (data: MineBounds wiki and world map). */
final class Guide {
    // level you need, style ("" = any), mobs, XP each (wiki, Combat Level page)
    private static final String[][] BEST = {
        {"1", "", "zombie_miner", "150"},
        {"10", "", "kobold_grunt", "230"},
        {"15", "", "pillager_vindicator pillager_archer", "280"},
        {"20", "", "crystal_elk", "340"},
        {"30", "", "kobold_hoarder skeletal_acolyte", "400-440"},
        {"40", "melee magic", "ent", "650"},
        {"50", "", "husked_miner", "550"},
        {"55", "ranged magic", "skeletal_sorcerer", "700"},
        {"60", "", "water_elemental", "850"},
        {"70", "melee ranged", "crazed_zombie_miner", "880"},
        {"70", "ranged magic", "vulture", "820"},
        {"80", "", "albino_rat", "1340"},
        {"100", "melee ranged", "skeletal_magus", "1950"},
        {"100", "", "crasher", "1750"},
        {"120", "", "dragon_shrimp lava_crawler", "2220-2580"},
        {"130", "melee magic", "swamp_beast", "1640-2420"}
    };

    private final Map<String, List<int[]>> spots = new LinkedHashMap<>();
    private final Map<String, Integer> mobLevels = new TreeMap<>();
    private final Settings settings;
    private int[] target;
    private String targetName;
    private int ticks;

    Guide(Settings settings) {
        this.settings = settings;
        for (String line : read("/camps.txt")) {
            String[] p = line.split("\\|");
            mobLevels.put(p[0], Integer.parseInt(p[1]));
            spots.put(p[0], parse(p[2]));
        }
        for (String line : read("/places.txt")) {
            String[] p = line.split("\\|");
            spots.put(p[0], parse(p[1]));
        }
    }

    static List<String> read(String name) {
        try (InputStream in = Guide.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(l -> l.contains("|")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<int[]> parse(String coords) {
        return Arrays.stream(coords.split(";"))
            .map(c -> Arrays.stream(c.trim().split(" ")).mapToInt(Integer::parseInt).toArray()).toList();
    }

    static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replace("'", "").replace(' ', '_');
    }

    static String pretty(String key) {
        return key.replace('_', ' ');
    }

    /** The highest-level good mobs first. */
    List<String> best(int level, String style) {
        List<String> out = new ArrayList<>();
        for (int i = BEST.length - 1; i >= 0; i--) {
            String[] b = BEST[i];
            if (Integer.parseInt(b[0]) > level) continue;
            if (!style.isEmpty() && !b[1].isEmpty() && !b[1].contains(style)) continue;
            out.addAll(Arrays.asList(b[2].split(" ")));
        }
        return out;
    }

    String xp(String mob) {
        for (String[] b : BEST) {
            if (Arrays.asList(b[2].split(" ")).contains(mob)) return b[3];
        }
        return "";
    }

    List<String> mobs(String part) {
        return mobLevels.keySet().stream().filter(k -> k.contains(part)).toList();
    }

    int level(String mob) {
        return mobLevels.getOrDefault(mob, 0);
    }

    /** Places that are not mobs, plus the player's own markers. Favourites come first. */
    List<String> places(String part) {
        Set<String> names = new LinkedHashSet<>(spots.keySet());
        names.removeAll(mobLevels.keySet());
        for (String k : settings.data.stringPropertyNames()) {
            if (k.startsWith("mark.")) names.add(k.split("\\.")[1]);
        }
        return names.stream().filter(k -> k.contains(part))
            .sorted(Comparator.comparing((String k) -> !favourite(k))).toList();
    }

    boolean favourite(String name) {
        return settings.data.containsKey("fav." + name);
    }

    void toggleFavourite(String name) {
        if (favourite(name)) settings.remove("fav." + name);
        else settings.set("fav." + name, true);
    }

    private static final String[] TRAIL_STYLES = {"Serpent", "Twin Helix", "Comets", "Simple"};

    static String[] trailStyles() {
        return TRAIL_STYLES;
    }

    private void dust(Minecraft client, int index, float size, double x, double y, double z) {
        client.level.addParticle(new DustParticleOptions(Theme.trail(settings, index), size), x, y, z, 0, 0, 0);
    }

    /** A stream that flows towards the target, with a beacon and spinning rings at the end. */
    private void trail(Minecraft client, double fx, double fz, double dist) {
        var p = client.player;
        int style = Theme.pick(settings, "trail.style", 0, TRAIL_STYLES.length);
        float size = Theme.trailSize(settings);
        double time = ticks * 0.05, reach = Math.min(16, dist), y = p.getY() + 0.6;
        // sideways from the way you need to go
        double sx = -fz, sz = fx;
        if (ticks % 2 == 0) {
            for (double at = 1.5 + time * 6 % 0.7; at < reach; at += 0.7) {
                double phase = at * 0.9 - time * 7, side = 0, up = 0;
                float pulse = size * (float) (1 + 0.45 * Math.sin(at * 1.4 - time * 12));
                if (style == 0) {
                    side = Math.sin(phase) * 0.45;
                    up = Math.sin(phase * 0.5) * 0.2;
                } else if (style == 1) {
                    side = Math.sin(phase * 1.6) * 0.45;
                    up = Math.cos(phase * 1.6) * 0.45;
                    dust(client, (int) (at * 2) + 5, pulse * 0.8f, p.getX() + fx * at - sx * side, y - up,
                        p.getZ() + fz * at - sz * side);
                } else if (style == 2 && (at + reach - time * 9 % 4) % 4 > 1.6) continue;
                dust(client, (int) (at * 2), pulse, p.getX() + fx * at + sx * side, y + up, p.getZ() + fz * at + sz * side);
            }
        }
        // a bright spark that races ahead and starts over
        double head = 1.5 + time * 11 % Math.max(1, reach - 1);
        client.level.addParticle(ParticleTypes.END_ROD, p.getX() + fx * head, y + 0.2 * Math.sin(time * 9),
            p.getZ() + fz * head, fx * 0.08, 0, fz * 0.08);
        if (dist > 64 || ticks % 2 != 0) return;
        double bx = target[0] + 0.5, by = target[1], bz = target[2] + 0.5;
        for (int i = 0; i < 28; i++) {
            double turn = time * 5 + i * 0.55;
            double wide = 0.7 * (1 - i / 32.0);
            dust(client, i, size * 1.3f, bx + Math.cos(turn) * wide, by + i * 0.45, bz + Math.sin(turn) * wide);
        }
        double ring = 0.6 + time * 2 % 1.8;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8 + time;
            dust(client, i, size, bx + Math.cos(a) * ring, by + 0.15, bz + Math.sin(a) * ring);
        }
        if (ticks % 8 == 0) client.level.addParticle(ParticleTypes.END_ROD, bx, by + 13, bz, 0, 0.12, 0);
    }

    private List<int[]> all(String name) {
        List<int[]> list = new ArrayList<>(spots.getOrDefault(name, List.of()));
        for (String k : settings.data.stringPropertyNames()) {
            if (k.startsWith("mark." + name + "."))
                list.add(Arrays.stream(settings.data.getProperty(k).split(",")).mapToInt(Integer::parseInt).toArray());
        }
        return list;
    }

    int[] nearest(String name) {
        var player = Minecraft.getInstance().player;
        if (player == null) return null;
        return all(name).stream().min(Comparator.comparingDouble(
            s -> Math.hypot(s[0] - player.getX(), s[2] - player.getZ()))).orElse(null);
    }

    String distance(String name) {
        int[] s = nearest(name);
        var player = Minecraft.getInstance().player;
        return s == null || player == null ? "" : (int) Math.hypot(s[0] - player.getX(), s[2] - player.getZ()) + " blocks";
    }

    boolean active() {
        return target != null;
    }

    String targetName() {
        return targetName;
    }

    void stop() {
        target = null;
        ElderHelper.say("Guide stopped");
    }

    void go(String name) {
        target = nearest(name);
        targetName = name;
        ElderHelper.say(target == null
            ? "Unknown name: " + name
            : "Guiding to " + pretty(name) + " at " + target[0] + " " + target[1] + " " + target[2]);
    }

    void goTo(String name, int x, int y, int z) {
        target = new int[] {x, y, z};
        targetName = name;
        ElderHelper.say("Guiding to " + name + " at " + x + " " + y + " " + z);
    }

    void mark(String name) {
        var player = Minecraft.getInstance().player;
        if (player == null || !name.matches("[a-z0-9_]+")) {
            ElderHelper.say("Give the marker a name using letters and numbers");
            return;
        }
        int n = 0;
        while (settings.data.containsKey("mark." + name + "." + n)) n++;
        settings.set("mark." + name + "." + n,
            (int) Math.floor(player.getX()) + "," + (int) Math.floor(player.getY()) + "," + (int) Math.floor(player.getZ()));
        ElderHelper.say("Saved " + pretty(name) + " here");
    }

    void unmark(String name) {
        settings.data.stringPropertyNames().stream()
            .filter(k -> k.startsWith("mark." + name + ".")).forEach(settings::remove);
        ElderHelper.say("Removed your markers for " + pretty(name));
    }

    void tick(Minecraft client) {
        if (target == null || client.player == null || client.level == null) return;
        var p = client.player;
        double dx = target[0] + 0.5 - p.getX(), dz = target[2] + 0.5 - p.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 5 && Math.abs(target[1] - p.getY()) < 5) {
            ElderHelper.say("You arrived: " + pretty(targetName));
            target = null;
            return;
        }
        ticks++;
        if (settings.on("trail")) trail(client, dx / Math.max(0.1, dist), dz / Math.max(0.1, dist), dist);
        if (ticks % 3 != 0) return;
        double turn = ((Math.toDegrees(Math.atan2(-dx, dz)) - p.getYRot()) % 360 + 540) % 360 - 180;
        String way = Math.abs(turn) < 30 ? "ahead" : Math.abs(turn) > 150 ? "behind you" : turn > 0 ? "right" : "left";
        int up = target[1] - (int) Math.floor(p.getY());
        p.sendOverlayMessage(Component.literal(Text.title(pretty(targetName) + ": " + (int) dist + " blocks " + way
            + (up > 3 ? ", " + up + " up" : up < -3 ? ", " + -up + " down" : ""))));
    }
}
