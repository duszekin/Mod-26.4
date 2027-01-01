package eldermod;

import java.util.List;
import java.util.Locale;

/** XP and blocks left to the next mine and the next prestige. */
final class Xp {
    /** XP from rank A to the last rank, by current prestige (wiki, "XP Before It"). */
    private static final int[] TOTAL = {
        69999, 107037, 148940, 196211, 249398, 309099, 375968, 418522, 447977, 479505,
        513246, 549366, 588026, 629408, 673699, 721111, 771858, 826177, 884320, 946548,
        1013160, 1084458, 1160772, 1242465, 1329897, 1423490, 1523666, 1630889, 1745657, 1868505, 1999999
    };

    private final Settings settings;

    Xp(Settings settings) {
        this.settings = settings;
    }

    int prestige() {
        return Math.max(0, Math.min(40, settings.number("prestige", 0)));
    }

    int ranks() {
        return Math.min(26, 7 + 3 * prestige());
    }

    int rank() {
        return Math.max(0, Math.min(ranks() - 1, settings.number("xp.rank", 0)));
    }

    String letter(int rank) {
        return String.valueOf((char) ('A' + rank));
    }

    int done() {
        return settings.number("xp.done", 0);
    }

    int perBlock() {
        return Math.max(1, settings.number("xp.block", 10));
    }

    void setPrestige(int value) {
        settings.set("prestige", value);
    }

    void setRank(String letter) {
        String l = letter.trim().toUpperCase(Locale.ROOT);
        if (l.length() == 1 && l.charAt(0) >= 'A' && l.charAt(0) <= 'Z') settings.set("xp.rank", l.charAt(0) - 'A');
    }

    void setDone(int value) {
        settings.set("xp.done", Math.max(0, value));
    }

    void prestiged() {
        settings.set("prestige", Math.min(40, prestige() + 1));
        settings.set("xp.rank", 0);
        settings.set("xp.done", 0);
    }

    /** XP needed to fill one rank. Ranks get up to 20% more expensive, following the wiki's first table. */
    long needed(int rank) {
        // prefer the real number when the server has shown it for this rank
        if (settings.number("xp.need.rank", -1) == prestige() * 100 + rank) return settings.number("xp.need", 1);
        int n = ranks();
        double sum = 0;
        for (int i = 0; i < n; i++) sum += Math.pow(i / (double) (n - 1), 2.4);
        double first = TOTAL[Math.min(prestige(), TOTAL.length - 1)] / (n + 0.2 * sum);
        return Math.round(first * (1 + 0.2 * Math.pow(rank / (double) (n - 1), 2.4)));
    }

    long toNextRank() {
        return Math.max(0, needed(rank()) - done());
    }

    long toPrestige() {
        long left = toNextRank();
        for (int r = rank() + 1; r < ranks(); r++) left += needed(r);
        return left;
    }

    /** Every rank of this prestige added up. */
    long prestigeTotal() {
        long all = 0;
        for (int r = 0; r < ranks(); r++) all += needed(r);
        return all;
    }

    private long alerted;

    /** Says once in a while that the last bar is full, so XP is not wasted. */
    void alert(net.minecraft.client.Minecraft mc) {
        if (mc.level == null || !settings.on("xp.ready") || !settings.data.containsKey("xp.rank") || prestige() >= 40) return;
        if (rank() < ranks() - 1 || done() < needed(rank()) || System.currentTimeMillis() - alerted < 600_000) return;
        alerted = System.currentTimeMillis();
        ElderHelper.say("Your last XP bar looks full. Check /xpinfo and prestige");
        Sounds.ping(settings, "");
    }

    void fromServer(int done, int need) {
        if (done != done()) setDone(done);
        if (need != settings.number("xp.need", 0) || settings.number("xp.need.rank", -1) != prestige() * 100 + rank()) {
            settings.set("xp.need", need);
            settings.set("xp.need.rank", prestige() * 100 + rank());
        }
    }

    /** XP the server said was just earned. */
    void add(int amount) {
        if (!settings.data.containsKey("xp.rank")) return;
        long done = done() + (long) amount;
        int rank = rank();
        while (done >= needed(rank) && rank < ranks() - 1) {
            done -= needed(rank);
            rank++;
            settings.set("xp.rank", rank);
        }
        settings.set("xp.done", Math.min(done, needed(rank)));
    }

    /** One block mined by hand. */
    void mined() {
        if (ElderHelper.server.liveXp() || !settings.on("xp.count") || !settings.data.containsKey("xp.rank")) return;
        long done = done() + perBlock();
        int rank = rank();
        while (done >= needed(rank) && rank < ranks() - 1) {
            done -= needed(rank);
            rank++;
            settings.set("xp.rank", rank);
            ElderHelper.say("You should now be rank " + letter(rank));
        }
        settings.set("xp.done", Math.min(done, needed(rank)));
    }

    String amount(long xp) {
        long blocks = (xp + perBlock() - 1) / perBlock();
        long minutes = Math.round(blocks * 0.6 / 60);
        return String.format(Locale.US, "%,d XP = %,d blocks, about ", xp, blocks)
            + (minutes >= 60 ? minutes / 60 + " h " + minutes % 60 + " min" : minutes + " min");
    }

    List<String> lines() {
        String mine = rank() < ranks() - 1
            ? "Next mine " + letter(rank() + 1) + ": " + amount(toNextRank())
            : "You are at the last rank";
        String next = prestige() < 40 ? "Prestige " + (prestige() + 1) + ": " + amount(toPrestige()) : "Max prestige reached";
        return List.of(mine, next);
    }

    boolean unlocked(int reqPrestige, String reqRank) {
        return prestige() > reqPrestige || prestige() == reqPrestige && rank() >= reqRank.charAt(0) - 'A';
    }
}
