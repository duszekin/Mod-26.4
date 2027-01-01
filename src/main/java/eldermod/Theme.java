package eldermod;

/** Colours and sizes the player can pick. */
final class Theme {
    static final String[] ACCENT_NAMES = {"Gold", "Aqua", "Green", "Purple", "Red", "Pink", "Blue", "Orange", "White", "Rainbow"};
    private static final int[] ACCENTS = {0xFFB52E, 0x35D0E8, 0x5BD75B, 0xB57BFF, 0xFF6464, 0xFF7AC8, 0x5B8CFF, 0xFF8A30, 0xF0F0F0};
    static final String[] BACK_NAMES = {"Midnight", "Black", "Navy", "Forest", "Plum", "Slate", "Crimson"};
    private static final int[] BACKS = {0x14161E, 0x050505, 0x0D1733, 0x0F2418, 0x24102E, 0x2C333F, 0x2E0F14};
    static final String[] TEXT_NAMES = {"White", "Yellow", "Aqua", "Green", "Pink"};
    private static final int[] TEXTS = {0xFFFFFF, 0xFFF07A, 0x9CF0FF, 0xA8FFA8, 0xFFC0E0};
    static final String[] TRAIL_NAMES = {"Rainbow", "Match Accent", "Gold", "Aqua", "Green", "Purple", "Red", "White"};
    private static final int[] TRAILS = {0xFFB52E, 0x35D0E8, 0x5BD75B, 0xB57BFF, 0xFF3030, 0xFFFFFF};
    static final String[] SIZE_NAMES = {"Small", "Medium", "Large"};
    static final int[] OPACITY = {60, 75, 90, 100};

    static int pick(Settings s, String key, int fallback, int length) {
        return Math.floorMod(s.number(key, fallback), length);
    }

    /** A colour that moves through the rainbow as time passes. */
    static int rainbow(double offset) {
        double h = ((System.currentTimeMillis() % 2500) / 2500.0 + offset) % 1 * 6;
        int up = (int) ((h % 1) * 255), down = 255 - up;
        return switch ((int) h) {
            case 0 -> 0xFF0000 | up << 8;
            case 1 -> down << 16 | 0x00FF00;
            case 2 -> 0x00FF00 | up;
            case 3 -> down << 8 | 0x0000FF;
            case 4 -> up << 16 | 0x0000FF;
            default -> 0xFF0000 | down;
        };
    }

    static int accent(Settings s) {
        int i = pick(s, "accent", 0, ACCENT_NAMES.length);
        return 0xFF000000 | (i < ACCENTS.length ? ACCENTS[i] : rainbow(0));
    }

    static int accentOf(int i) {
        return 0xFF000000 | (i < ACCENTS.length ? ACCENTS[i] : rainbow(0));
    }

    static int textOf(int i) {
        return 0xFF000000 | TEXTS[i];
    }

    static int backOf(int i) {
        return BACKS[i];
    }

    static int text(Settings s) {
        return 0xFF000000 | TEXTS[pick(s, "text", 0, TEXTS.length)];
    }

    static int background(Settings s) {
        int alpha = OPACITY[pick(s, "opacity", 2, OPACITY.length)] * 255 / 100;
        return alpha << 24 | BACKS[pick(s, "background", 0, BACKS.length)];
    }

    static int trail(Settings s, int index) {
        int i = pick(s, "trail.color", 0, TRAIL_NAMES.length);
        if (i == 0) return rainbow(index * 0.07);
        if (i == 1) return accent(s) & 0xFFFFFF;
        return TRAILS[i - 2];
    }

    static float trailSize(Settings s) {
        return 0.7f + 0.5f * pick(s, "trail.size", 1, SIZE_NAMES.length);
    }
}
