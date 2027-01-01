package eldermod;

/** What has happened since the game started (or since the last reset). */
final class Session {
    private long start = System.currentTimeMillis();
    private long blocks;
    private double xp;

    void mined() {
        blocks++;
    }

    void gained(double amount) {
        if (amount > 0 && amount < 10_000_000) xp += amount;
    }

    void reset() {
        start = System.currentTimeMillis();
        blocks = 0;
        xp = 0;
    }

    long blocks() {
        return blocks;
    }

    double xp() {
        return xp;
    }

    long millis() {
        return System.currentTimeMillis() - start;
    }

    private double perHour(double amount) {
        return amount * 3_600_000.0 / Math.max(60_000, millis());
    }

    double blocksPerHour() {
        return perHour(blocks);
    }

    double xpPerHour() {
        return perHour(xp);
    }
}
