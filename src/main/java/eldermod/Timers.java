package eldermod;

/** Elder Mine schedule from the MineBounds world map (epoch milliseconds). */
final class Timers {
    private static final long MIN = 60_000L;
    static final long OPEN = 30 * MIN;

    record Mine(String name, String key, int prestige, long start, long period) {
        long phase(long now) {
            return Math.floorMod(now - start, period);
        }

        boolean open(long now) {
            return phase(now) < OPEN;
        }

        /** Time until it closes (if open) or opens. */
        long left(long now) {
            return open(now) ? OPEN - phase(now) : period - phase(now);
        }
    }

    static final Mine[] MINES = {
        new Mine("Lakeside Grotto", "lakeside_grotto", 1, 1776211200000L, 300 * MIN),
        new Mine("Oceanic Cavern", "oceanic_cavern", 7, 1776215700000L, 300 * MIN),
        new Mine("Lair of Anubis", "lair_of_anubis", 14, 1776220200000L, 300 * MIN),
        new Mine("Magma Chamber", "magma_chamber", 21, 1776224700000L, 300 * MIN),
        new Mine("Warden's Sanctum", "wardens_sanctum", 28, 1776213000000L, 540 * MIN),
        new Mine("Depths of Despair", "depths_of_despair", 35, 1776229200000L, 540 * MIN)
    };

    private final Settings settings;
    private long lastCheck = System.currentTimeMillis();

    Timers(Settings settings) {
        this.settings = settings;
    }

    static String time(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    void print() {
        long now = System.currentTimeMillis();
        for (Mine m : MINES) {
            ElderHelper.say(m.name() + ": " + (m.open(now) ? "OPEN, closes in " : "opens in ") + time(m.left(now)));
        }
    }

    void tick() {
        long now = System.currentTimeMillis();
        if (now - lastCheck < 1000) return;
        int minutes = settings.number("warn.minutes", 5);
        long warn = minutes * MIN;
        for (Mine m : MINES) {
            if (!settings.on("alerts") || !settings.on("alert." + m.key())) continue;
            long before = m.phase(lastCheck);
            long after = m.phase(now);
            if (before < m.period() - warn && after >= m.period() - warn) {
                ElderHelper.say(m.name() + " opens in " + minutes + " min");
                Sounds.ping(settings, m.key());
            }
            if (after < before) ElderHelper.say(m.name() + " is now OPEN");
            if (before < OPEN - warn && after >= OPEN - warn && after < OPEN) ElderHelper.say(m.name() + " closes in " + minutes + " min");
        }
        lastCheck = now;
    }
}
