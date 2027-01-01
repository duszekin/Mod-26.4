package eldermod;

import net.minecraft.client.Minecraft;

/** Countdowns for boosters. Like the real ones, they only run while you are in a world. */
final class Boost {
    static final String[] KINDS = {"Gems", "Shards", "XP", "Other"};
    static final String[] ICONS = {"emerald", "amethyst_shard", "experience_bottle", "potion"};
    private long last = System.currentTimeMillis();

    static long left(int kind) {
        try {
            return Long.parseLong(ElderHelper.settings.get("boost." + kind, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static void add(int kind, int minutes) {
        ElderHelper.settings.set("boost." + kind, left(kind) + minutes * 60_000L);
    }

    static void stop(int kind) {
        ElderHelper.settings.remove("boost." + kind);
    }

    void tick(Minecraft mc) {
        long now = System.currentTimeMillis(), passed = now - last;
        if (passed < 1000) return;
        last = now;
        if (mc.level == null || passed > 5000) return;
        for (int i = 0; i < KINDS.length; i++) {
            long left = left(i);
            if (left <= 0) continue;
            if (left <= passed) {
                stop(i);
                ElderHelper.say("Your " + KINDS[i] + " booster ran out");
                Sounds.ping(ElderHelper.settings, "");
            } else ElderHelper.settings.set("boost." + i, left - passed);
        }
    }
}
