package eldermod;

import java.util.ArrayList;
import java.util.List;

/**
 * Tries every combination of enchantments that fits the pickaxe and keeps the best one.
 * Enchantment numbers are the wiki's level 100 values. Turbo is part of every estimate.
 */
final class Builds {
    static final String[] CATEGORIES = {"Gems", "Experience", "Shards"};
    private static final int GEMS = 0, EXPERIENCE = 1;

    /** blasts = blocks broken per block you mine yourself. */
    record Ench(String name, int weight, int prestige, char rank, double blasts, boolean crumbles, String why) {}

    static final Ench[] ALL = {
        new Ench("Magnetic", 10, 0, 'A', 0, false, "Explosion drops go to your Backpack"),
        new Ench("Cavern Maker", 30, 1, 'E', 3.087, true, "Huge tunnel blasts"),
        new Ench("Pulse", 30, 1, 'A', 2.822, true, "Blasts that follow you"),
        new Ench("X Mine", 30, 0, 'A', 2.470, true, "Big X blast"),
        new Ench("Byte", 25, 0, 'A', 2.239, true, "Bigger swings"),
        new Ench("Black Hole", 25, 4, 'E', 1.930, true, "Pulls in blocks"),
        new Ench("Melter", 25, 3, 'M', 1.856, true, "Tunnel blast"),
        new Ench("Depth Charge", 30, 3, 'O', 1.769, true, "Blasts downward"),
        new Ench("Blast", 25, 0, 'A', 1.728, true, "Ball blast"),
        new Ench("Hot Streak", 30, 3, 'A', 1.678, true, "Repeating blasts"),
        new Ench("Link", 20, 3, 'K', 1.431, true, "Light weight tunnels"),
        new Ench("Mystic Projection", 20, 2, 'K', 1.404, true, "Light weight blasts"),
        new Ench("Vein Mine", 20, 0, 'A', 0.350, false, "Nothing crumbles"),
        new Ench("Scatter Mine", 15, 0, 'A', 0.204, false, "Nothing crumbles"),
        new Ench("Fortune", 20, 0, 'A', 0, false, "About 73% more hand drops"),
        new Ench("Stacked Dice", 20, 1, 'I', 0, false, "19% higher proc chance"),
        new Ench("Surge", 15, 0, 'A', 0, false, "About 14% higher proc chance"),
        new Ench("Overclock", 30, 2, 'G', 0, false, "Extra levels for the others"),
        new Ench("Salvage", 25, 2, 'I', 0, false, "Blasts crumble less"),
        new Ench("Top Up", 20, 3, 'I', 0, false, "Turbo fills faster"),
        new Ench("Recycle", 20, 2, 'I', 0, false, "Blasts charge Turbo"),
        new Ench("Tuner", 20, 2, 'M', 0, false, "Bonus XP during Turbo"),
        new Ench("Archaeologist", 30, 2, 'E', 0, false, "60% bigger shard finds"),
        new Ench("Scholar", 20, 0, 'G', 0, false, "Turns blasts into XP"),
        new Ench("Speculator", 15, 0, 'A', 0, false, "Sells your block for about 5x"),
        new Ench("Affinity", 15, 2, 'A', 0, false, "Up to 4x drops of one block"),
        new Ench("Opulence", 20, 4, 'C', 0, false, "Extra copies of costly blocks"),
        new Ench("Refine", 10, 0, 'E', 0, false, "Sells cheap blocks for 3.7x"),
        new Ench("Collector", 15, 0, 'C', 0, false, "Gems for full block sets"),
        new Ench("Prospector", 20, 0, 'E', 0, false, "Finds rare market blocks")
    };

    private static final int[] CHARGE = {468, 468, 441, 441, 418, 418, 397, 397, 377, 377, 360, 360, 344, 344,
        330, 330, 316, 316, 304, 304, 293};

    record Result(List<Ench> picked, int weight, double perHour, double turboShare) {}

    static Result best(int category, int limit, int turboUpgrades, int turboSpeed, Xp xp) {
        List<Ench> pool = new ArrayList<>();
        for (Ench e : ALL) {
            if (!fits(e.name(), category)) continue;
            if (xp == null || xp.unlocked(e.prestige(), String.valueOf(e.rank()))) pool.add(e);
        }
        Search search = new Search(category, Math.max(0, limit), Math.max(0, Math.min(20, turboUpgrades)),
            Math.max(2, Math.min(20, turboSpeed)), pool);
        search.visit(0, new ArrayList<>(), 0);
        return search.best;
    }

    /** Leaves out enchantments that cannot help the category, which also keeps the search quick. */
    private static boolean fits(String name, int category) {
        return switch (name) {
            case "Speculator", "Affinity", "Opulence", "Refine", "Collector", "Prospector", "Fortune" -> category == GEMS;
            case "Scholar", "Tuner" -> category == EXPERIENCE;
            case "Archaeologist" -> category != GEMS && category != EXPERIENCE;
            default -> true;
        };
    }

    private static final class Search {
        final int category, limit, upgrades, speed;
        final List<Ench> pool;
        Result best = new Result(List.of(), 0, 0, 0);
        double bestScore = -1;

        Search(int category, int limit, int upgrades, int speed, List<Ench> pool) {
            this.category = category;
            this.limit = limit;
            this.upgrades = upgrades;
            this.speed = speed;
            this.pool = pool;
        }

        void visit(int from, List<Ench> picked, int weight) {
            score(picked, weight);
            if (picked.size() == 8) return;
            for (int i = from; i < pool.size(); i++) {
                Ench e = pool.get(i);
                if (weight + e.weight() > limit) continue;
                picked.add(e);
                visit(i + 1, picked, weight + e.weight());
                picked.remove(picked.size() - 1);
            }
        }

        private static boolean has(List<Ench> picked, String name) {
            for (Ench e : picked) if (e.name().equals(name)) return true;
            return false;
        }

        private void score(List<Ench> picked, int weight) {
            double chance = 1 + (has(picked, "Stacked Dice") ? 0.191 : 0) + (has(picked, "Surge") ? 0.14 : 0);
            double levels = has(picked, "Overclock") ? 1.08 : 1;
            double boost = chance * levels;
            double blasts = 0, crumbling = 0;
            for (Ench e : picked) {
                blasts += e.blasts() * boost;
                if (e.crumbles()) crumbling += e.blasts() * boost;
            }
            // share of crumbling blast blocks that still drop
            double keep = has(picked, "Salvage") ? 0.49 : 0.30;

            // Turbo: fill the bar by hand (helped by Top Up and Recycle), then mine very fast for a while
            double charge = 1;
            if (has(picked, "Top Up")) charge += Math.min(1, 0.404 * boost);
            if (has(picked, "Recycle")) charge += 0.5 * 0.105 * levels * blasts;
            double normal = CHARGE[upgrades] / charge;
            double seconds = 5 + 2.5 * ((upgrades + 1) / 2);
            boolean tuner = has(picked, "Tuner");
            if (tuner) seconds /= 1.25;
            double turbo = seconds * speed;
            double time = normal * 0.6 + seconds;
            double own = (normal + turbo) / time;

            double dropped = blasts - crumbling + crumbling * keep;
            double score;
            if (category == GEMS) {
                // worth per block you mine yourself, counted in average blocks
                double magnet = has(picked, "Magnetic") ? 1 : 0.3;
                double sold = has(picked, "Speculator") ? Math.min(1, 0.128 * boost) : 0;
                double copies = has(picked, "Fortune") ? Math.min(1, 0.145 * boost) * 5 : 0;
                if (has(picked, "Affinity")) copies += 0.5 * Math.min(1.3, boost);
                if (has(picked, "Opulence")) copies += 0.55;
                double worth = sold * 5 + (1 - sold) * (1 + copies);
                if (has(picked, "Refine")) worth += 0.34;
                if (has(picked, "Collector")) worth += 0.6;
                if (has(picked, "Prospector")) worth += Math.min(1, 0.0655 * boost) * 5;
                score = own * (worth + dropped * magnet);
            } else if (category == EXPERIENCE) {
                double perBlock = 10 + dropped * 3 + (crumbling - crumbling * keep) * 0.3;
                if (has(picked, "Scholar")) perBlock += 0.003 * boost * 530;
                score = own * perBlock;
                if (tuner) score += turbo / time * Math.min(1, 0.334 * levels) * 18;
            } else {
                score = own * (has(picked, "Archaeologist") ? 1 + 0.6 * levels : 1);
            }
            // between equal sets, prefer the one that also breaks more
            double ranking = score + own * dropped * 1e-6;
            if (ranking > bestScore) {
                bestScore = ranking;
                best = new Result(List.copyOf(picked), weight, score * 3600, turbo / (normal + turbo));
            }
        }
    }
}
