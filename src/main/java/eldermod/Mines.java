package eldermod;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Every mine, where it is and which blocks it holds (server world map and wiki). */
final class Mines {
    /** need is a rank letter, or "P" and a prestige number. */
    record Mine(String name, String need, int x, int y, int z, List<String> blocks) {
        boolean prestigeMine() {
            return need.length() > 1;
        }

        boolean unlocked() {
            Xp xp = ElderHelper.xp;
            return prestigeMine() ? xp.prestige() >= Integer.parseInt(need.substring(1)) : xp.rank() >= need.charAt(0) - 'A';
        }

        String needs() {
            return prestigeMine() ? "Prestige " + need.substring(1) : "Rank " + need;
        }

        String label() {
            return prestigeMine() ? name : "Mine " + need + ", " + name;
        }

        double distance() {
            var player = Minecraft.getInstance().player;
            return player == null ? 0 : Math.hypot(x - player.getX(), z - player.getZ());
        }
    }

    static final List<Mine> ALL = Guide.read("/mines.txt").stream().map(line -> {
        String[] p = line.split("\\|");
        String[] at = p[2].split(" ");
        return new Mine(p[0], p[1], Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]),
            List.of(p[3].split(",")));
    }).toList();

    static List<String> blocks(String part) {
        TreeSet<String> names = new TreeSet<>();
        for (Mine m : ALL) {
            for (String block : m.blocks()) {
                if (block.toLowerCase(Locale.ROOT).contains(part)) names.add(block);
            }
        }
        return new ArrayList<>(names);
    }

    /** Mines holding a matching block: the ones you can enter first, nearest first. */
    static List<Mine> with(String part) {
        return ALL.stream()
            .filter(m -> m.blocks().stream().anyMatch(b -> b.toLowerCase(Locale.ROOT).contains(part)))
            .sorted(Comparator.comparing((Mine m) -> !m.unlocked()).thenComparingDouble(Mine::distance))
            .toList();
    }
}
