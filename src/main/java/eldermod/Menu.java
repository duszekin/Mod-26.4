package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/** The menu opened with B. Buttons are drawn by the mod so they follow the chosen colours. */
final class Menu extends Screen {
    private static final String[] TABS = {"Timers", "Mobs", "NPCs", "Places", "Next Step", "Progress", "Pickaxe", "Wiki", "Treasure", "Recipes", "Music", "Display", "Settings", "Blocks", "World Map"};
    private static final String[] STYLES = {"", "melee", "ranged", "magic"};
    private static final int GREY = 0xFFA8ACB8, GREEN = 0xFF6CE66C, ROW = 0x28FFFFFF, HOVER = 0x50FFFFFF;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private final Settings settings = ElderHelper.settings;
    private final Guide guide = ElderHelper.guide;
    private final Treasure treasure = ElderHelper.treasure;
    private final Steps steps = ElderHelper.steps;
    private final List<Hit> hits = new ArrayList<>();

    private int px, py, pw, ph, cx, cw;
    private int page, pages = 1;
    private String search = "";
    private String category = "";
    private int build;
    private String buildKey = "";
    private Builds.Result result;
    private final Xp xp = ElderHelper.xp;

    Menu() {
        super(Component.literal("Minebounds"));
    }

    private int tab() {
        return Math.floorMod(settings.number("menu.tab", 0), TABS.length);
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 440);
        ph = Math.min(height - 12, 240);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + 88;
        cw = pw - 96;

        switch (tab()) {
            case 1 -> {
                box(cx + 34, py + 26, 36, String.valueOf(settings.number("level", 1)), v -> {
                    settings.set("level", Math.max(1, parse(v)));
                    page = 0;
                });
                searchBox(cx + 138, cw - 138, "Search All Mobs");
            }
            case 2 -> searchBox(cx, cw, "Search Name Or What You Need");
            case 3 -> searchBox(cx, cw - 70, "Search, Or Name A Marker");
            case 4 -> box(cx + 52, py + 26, 30, String.valueOf(steps.prestige()), v -> {
                settings.set("prestige", parse(v));
                page = 0;
            });
            case 5 -> {
                box(cx + 110, py + 26, 30, String.valueOf(xp.prestige()), v -> xp.setPrestige(parse(v)));
                box(cx + 110, py + 46, 30, xp.letter(xp.rank()), v -> xp.setRank(v));
                box(cx + 110, py + 66, 60, String.valueOf(xp.done()), v -> xp.setDone(parse(v)));
                box(cx + 110, py + 86, 30, String.valueOf(xp.perBlock()), v -> settings.set("xp.block", Math.max(1, parse(v))));
            }
            case 6 -> {
                box(cx + cw - 40, py + 26, 38, String.valueOf(settings.number("pick.weight", 100)),
                    v -> settings.set("pick.weight", parse(v)));
                box(cx + 86, py + 46, 26, String.valueOf(settings.number("turbo.upgrades", 0)),
                    v -> settings.set("turbo.upgrades", Math.min(20, parse(v))));
                box(cx + 178, py + 46, 26, String.valueOf(settings.number("turbo.speed", 8)),
                    v -> settings.set("turbo.speed", parse(v)));
            }
            case 8 -> {
                int kind = treasure.selected();
                box(cx + 92, py + 108, 60, String.valueOf(treasure.need(kind)),
                    v -> treasure.set(kind, parse(v), treasure.done(kind)));
                box(cx + 92, py + 130, 60, String.valueOf(treasure.done(kind)),
                    v -> treasure.set(kind, treasure.need(kind), parse(v)));
            }
            case 9 -> searchBox(cx, cw, "Search Item Or Material");
            case 10 -> {
                if (spotifySource()) box(cx + 60, py + 78, cw - 60, settings.get("spotify.client", ""),
                    v -> settings.set("spotify.client", v.trim())).setMaxLength(64);
            }
            case 13 -> searchBox(cx, cw, "Type A Block, Like Diamond");
            case 12 -> box(cx + 70, py + 206, cw - 70, settings.get("sound.id", "minecraft:entity.experience_orb.pickup"),
                v -> settings.set("sound.id", v.trim())).setMaxLength(100);
            default -> {
            }
        }
    }

    private EditBox box(int x, int y, int w, String value, Consumer<String> changed) {
        EditBox box = new EditBox(font, x, y, w, 16, Component.literal("Input"));
        box.setMaxLength(40);
        box.setValue(value);
        box.setResponder(changed);
        return addRenderableWidget(box);
    }

    private void searchBox(int x, int w, String hint) {
        box(x, py + 26, w, search, v -> {
            search = v.toLowerCase().trim();
            page = 0;
        }).setHint(Component.literal(hint));
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.replace(",", "").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void show(int tab) {
        if (TABS[tab].equals("World Map")) {
            Minecraft.getInstance().gui.setScreen(new MapScreen());
            return;
        }
        settings.set("menu.tab", tab);
        page = 0;
        search = "";
        category = "";
        rebuildWidgets();
    }

    private void go(String name) {
        guide.go(name);
        onClose();
    }

    // ---- drawing helpers ----

    private void label(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int colour) {
        g.text(font, font.plainSubstrByWidth(Text.title(text), Math.max(0, maxWidth)), x, y, colour, true);
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, int h, boolean selected, Runnable action) {
        boolean over = g.mouseX() >= x && g.mouseX() < x + w && g.mouseY() >= y && g.mouseY() < y + h;
        int accent = Theme.accent(settings);
        g.fill(x, y, x + w, y + h, over ? HOVER : ROW);
        if (selected) g.fill(x, y, x + 2, y + h, accent);
        if (over) g.outline(x, y, w, h, accent);
        String shown = font.plainSubstrByWidth(Text.title(text), w - 4);
        g.text(font, shown, x + (w - font.width(shown)) / 2, y + (h - 8) / 2,
            selected ? accent : Theme.text(settings), true);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, Runnable action) {
        button(g, text, x, y, w, 16, false, action);
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, double part, int colour) {
        g.fill(x, y, x + w, y + 4, ROW);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, part))), y + 4, colour);
    }

    private List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : Text.title(text).split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(longer) > width) {
                lines.add(line);
                line = word;
            } else line = longer;
        }
        if (!line.isEmpty()) lines.add(line);
        return lines;
    }

    /** Draws the page buttons and returns the first index on this page. */
    private int paging(GuiGraphicsExtractor g, int count, int perPage) {
        pages = Math.max(1, (count + perPage - 1) / perPage);
        page = Math.floorMod(page, pages);
        label(g, "Page " + (page + 1) + " Of " + pages + "  (Scroll)", cx, py + ph - 18, cw - 50, GREY);
        button(g, "<", cx + cw - 42, py + ph - 22, 20, () -> page--);
        button(g, ">", cx + cw - 20, py + ph - 22, 20, () -> page++);
        return page * perPage;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        hits.clear();
        int accent = Theme.accent(settings);
        g.fill(px, py, px + pw, py + ph, Theme.background(settings));
        g.outline(px, py, pw, ph, accent);
        g.fill(px, py, px + pw, py + 3, accent);
        g.fill(px + 84, py + 24, px + 85, py + ph - 6, ROW);
        label(g, "MINEBOUNDS", px + 10, py + 10, 100, accent);
        label(g, TABS[tab()], cx, py + 10, cw, Theme.text(settings));
        if (guide.active()) {
            label(g, "Guiding: " + Guide.pretty(guide.targetName()), cx + 60, py + 10, cw - 104, GREEN);
            button(g, "Stop", px + pw - 40, py + 6, 34, guide::stop);
        }
        int step = Math.min(21, (ph - 30) / TABS.length);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            button(g, TABS[i], px + 6, py + 26 + i * step, 74, step - 2, i == tab(), () -> show(index));
        }

        switch (tab()) {
            case 0 -> timers(g);
            case 1 -> mobs(g);
            case 2 -> npcs(g);
            case 3 -> places(g);
            case 4 -> nextStep(g);
            case 5 -> progress(g);
            case 6 -> pickaxe(g);
            case 7 -> wiki(g);
            case 8 -> treasureTab(g);
            case 9 -> recipes(g);
            case 10 -> music(g);
            case 11 -> display(g);
            case 13 -> blocks(g);
            default -> settingsTab(g);
        }
        super.extractRenderState(g);
    }

    private void timers(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        int row = Math.min(32, (ph - 30) / Timers.MINES.length);
        for (int i = 0; i < Timers.MINES.length; i++) {
            Timers.Mine m = Timers.MINES[i];
            int y = py + 26 + i * row;
            boolean open = m.open(now);
            label(g, "P" + m.prestige() + " " + m.name(), cx, y + 2, cw - 110, Theme.text(settings));
            label(g, (open ? "OPEN, closes in " : "opens in ") + Timers.time(m.left(now)), cx, y + 13, cw - 110,
                open ? GREEN : GREY);
            double total = open ? Timers.OPEN : m.period() - Timers.OPEN;
            bar(g, cx, y + 23, cw - 110, 1 - m.left(now) / total, open ? GREEN : Theme.accent(settings));
            button(g, Sounds.label(settings, m.key()), cx + cw - 106, y + 5, 66, () -> Sounds.next(settings, m.key()));
            button(g, "Go", cx + cw - 36, y + 5, 36, () -> go(m.key()));
        }
    }

    private void listRow(GuiGraphicsExtractor g, int y, String first, String second, int right, int colour) {
        g.fill(cx, y, cx + cw, y + 22, ROW);
        label(g, first, cx + 4, y + 3, cw - right - 6, colour);
        label(g, second, cx + 4, y + 13, cw - right - 6, GREY);
    }

    private int listSize() {
        return Math.max(1, (ph - 72) / 24);
    }

    private void mobs(GuiGraphicsExtractor g) {
        label(g, "Lvl", cx + 8, py + 30, 26, GREY);
        String style = settings.get("style", "");
        button(g, style.isEmpty() ? "Any Style" : style, cx + 74, py + 26, 60, () -> {
            int i = 0;
            while (i < STYLES.length - 1 && !STYLES[i].equals(style)) i++;
            settings.set("style", STYLES[(i + 1) % STYLES.length]);
            page = 0;
        });
        List<String> rows = search.isEmpty()
            ? guide.best(settings.number("level", 1), style)
            : guide.mobs(Guide.key(search));
        int from = paging(g, rows.size(), listSize());
        for (int i = from; i < Math.min(rows.size(), from + listSize()); i++) {
            String mob = rows.get(i);
            int y = py + 46 + (i - from) * 24;
            String xp = guide.xp(mob);
            listRow(g, y, Guide.pretty(mob),
                "Level " + guide.level(mob) + (xp.isEmpty() ? "" : ", " + xp + " XP") + ", " + guide.distance(mob),
                40, Theme.text(settings));
            button(g, "Go", cx + cw - 38, y + 3, 36, () -> go(mob));
        }
    }

    private void npcs(GuiGraphicsExtractor g) {
        List<String[]> rows = Guide.read("/npcs.txt").stream()
            .filter(l -> l.toLowerCase().contains(search)).map(l -> l.split("\\|", -1)).toList();
        int size = Math.max(1, (ph - 72) / 35);
        int from = paging(g, rows.size(), size);
        for (int i = from; i < Math.min(rows.size(), from + size); i++) {
            String[] n = rows.get(i);
            int y = py + 46 + (i - from) * 35;
            g.fill(cx, y, cx + cw, y + 33, ROW);
            label(g, n[0], cx + 4, y + 3, cw - 46, Theme.accent(settings));
            label(g, "Where: " + n[1], cx + 4, y + 13, cw - 46, Theme.text(settings));
            label(g, n[2], cx + 4, y + 23, cw - 46, GREY);
            if (!n[3].isEmpty()) button(g, "Go", cx + cw - 38, y + 8, 36, () -> go(n[3]));
        }
    }

    private void blocks(GuiGraphicsExtractor g) {
        if (search.isEmpty()) {
            List<String> names = Mines.blocks("");
            int w = (cw - 8) / 3, perPage = Math.max(1, (ph - 72) / 16) * 3;
            int from = paging(g, names.size(), perPage);
            for (int i = from; i < Math.min(names.size(), from + perPage); i++) {
                String block = names.get(i);
                button(g, block, cx + (i - from) % 3 * (w + 4), py + 46 + (i - from) / 3 * 16, w, 14, false, () -> {
                    search = block.toLowerCase(Locale.ROOT);
                    page = 0;
                    rebuildWidgets();
                });
            }
            return;
        }
        List<Mines.Mine> found = Mines.with(search);
        if (found.isEmpty()) label(g, "No mine has that block.", cx, py + 50, cw, GREY);
        int from = paging(g, found.size(), listSize());
        for (int i = from; i < Math.min(found.size(), from + listSize()); i++) {
            Mines.Mine mine = found.get(i);
            int y = py + 46 + (i - from) * 24;
            String has = String.join(", ", mine.blocks().stream()
                .filter(b -> b.toLowerCase(Locale.ROOT).contains(search)).toList());
            g.fill(cx, y, cx + cw, y + 22, ROW);
            label(g, mine.label(), cx + 4, y + 3, cw - 46, mine.unlocked() ? GREEN : GREY);
            label(g, (mine.unlocked() ? "" : "Needs " + mine.needs() + ", ") + (int) mine.distance() + " blocks, " + has,
                cx + 4, y + 13, cw - 46, Theme.text(settings));
            button(g, "Go", cx + cw - 38, y + 3, 36, () -> {
                guide.goTo(mine.name(), mine.x(), mine.y(), mine.z());
                onClose();
            });
        }
    }

    private void places(GuiGraphicsExtractor g) {
        button(g, "Mark Here", cx + cw - 66, py + 26, 66, () -> guide.mark(Guide.key(search)));
        List<String> rows = guide.places(Guide.key(search));
        int from = paging(g, rows.size(), listSize());
        for (int i = from; i < Math.min(rows.size(), from + listSize()); i++) {
            String place = rows.get(i);
            int y = py + 46 + (i - from) * 24;
            listRow(g, y, Guide.pretty(place), guide.distance(place), 66,
                guide.favourite(place) ? Theme.accent(settings) : Theme.text(settings));
            button(g, "\u2605", cx + cw - 60, y + 3, 20, 16, guide.favourite(place), () -> guide.toggleFavourite(place));
            button(g, "Go", cx + cw - 38, y + 3, 36, () -> go(place));
        }
    }

    private void nextStep(GuiGraphicsExtractor g) {
        label(g, "Prestige", cx, py + 30, 50, GREY);
        boolean onScreen = "true".equals(settings.get("hud.steps", "false"));
        button(g, onScreen ? "On Screen: On" : "On Screen: Off", cx + 86, py + 26, 88, 16, onScreen,
            () -> settings.set("hud.steps", !onScreen));
        button(g, "Skip Older", cx + 178, py + 26, 62, steps::skipOlder);
        button(g, "Reset", cx + 244, py + 26, 40, steps::reset);
        List<Steps.Step> open = steps.open();
        if (open.isEmpty()) label(g, "All done for your prestige!", cx, py + 52, cw, GREEN);
        int from = paging(g, open.size(), 4);
        for (int i = from; i < Math.min(open.size(), from + 4); i++) {
            Steps.Step s = open.get(i);
            int y = py + 46 + (i - from) * 41;
            g.fill(cx, y, cx + cw, y + 39, ROW);
            List<String> lines = wrap((i + 1) + ". " + s.text(), cw - 50);
            for (int n = 0; n < Math.min(3, lines.size()); n++) {
                label(g, lines.get(n), cx + 4, y + 4 + n * 11, cw - 48, Theme.text(settings));
            }
            button(g, "Done", cx + cw - 40, y + 11, 38, () -> steps.done(s));
        }
    }

    private void progress(GuiGraphicsExtractor g) {
        label(g, "Prestige", cx, py + 30, 100, GREY);
        label(g, "Rank (A To " + xp.letter(xp.ranks() - 1) + ")", cx, py + 50, 105, GREY);
        label(g, "XP Done In Rank", cx, py + 70, 105, GREY);
        label(g, "XP Per Block", cx, py + 90, 105, GREY);
        boolean onScreen = "true".equals(settings.get("hud.xp", "false"));
        button(g, onScreen ? "On Screen: On" : "On Screen: Off", cx + cw - 92, py + 26, 92, 16, onScreen,
            () -> settings.set("hud.xp", !onScreen));
        button(g, settings.on("xp.count") ? "Counting: On" : "Counting: Off", cx + cw - 92, py + 46, 92,
            () -> settings.toggle("xp.count"));
        button(g, "I Prestiged", cx + cw - 92, py + 66, 92, () -> {
            xp.prestiged();
            rebuildWidgets();
        });
        button(g, settings.on("xp.auto") ? "Auto: On" : "Auto: Off", cx + cw - 92, py + 86, 92,
            () -> settings.toggle("xp.auto"));
        label(g, ElderHelper.server.status(), cx, py + 106, cw - 124, GREY);
        button(g, "Save Server Report", cx + cw - 120, py + 104, 120, () -> ElderHelper.server.dump());
        int y = py + 122;
        for (String line : xp.lines()) {
            for (String part : wrap(line, cw - 4)) {
                label(g, part, cx, y, cw, Theme.accent(settings));
                y += 12;
            }
            y += 4;
        }
        label(g, "Estimate. Use /xpinfo to correct it.", cx, py + ph - 18, cw, GREY);
    }

    private void pickaxe(GuiGraphicsExtractor g) {
        for (int i = 0; i < Builds.CATEGORIES.length; i++) {
            int index = i;
            button(g, Builds.CATEGORIES[i], cx + i * 62, py + 26, 60, 16, i == build, () -> build = index);
        }
        label(g, "Weight", cx + cw - 82, py + 30, 40, GREY);
        label(g, "Turbo Upgrades", cx, py + 50, 84, GREY);
        label(g, "Blocks/Sec", cx + 118, py + 50, 58, GREY);
        boolean unlocked = settings.on("pick.unlocked");
        button(g, unlocked ? "Unlocked Only" : "All Enchants", cx + 210, py + 46, cw - 210,
            () -> settings.toggle("pick.unlocked"));

        int limit = settings.number("pick.weight", 100);
        int upgrades = settings.number("turbo.upgrades", 0), speed = settings.number("turbo.speed", 8);
        // only search again when something changed
        String key = build + " " + limit + " " + upgrades + " " + speed + " " + unlocked + " " + xp.prestige() + " " + xp.rank();
        if (!key.equals(buildKey)) {
            buildKey = key;
            result = Builds.best(build, limit, upgrades, speed, unlocked ? xp : null);
        }
        int w = (cw - 4) / 2;
        for (int i = 0; i < result.picked().size(); i++) {
            Builds.Ench e = result.picked().get(i);
            int x = cx + (i % 2) * (w + 4), y = py + 66 + (i / 2) * 26;
            g.fill(x, y, x + w, y + 24, ROW);
            label(g, e.name() + " (" + e.weight() + ")", x + 4, y + 3, w - 6, Theme.text(settings));
            label(g, e.why(), x + 4, y + 14, w - 6, GREY);
        }
        String[] units = {"blocks", "XP", "shard score"};
        label(g, "Weight " + result.weight() + "/" + limit + ", Turbo is " + Math.round(result.turboShare() * 100)
            + "% of your hand blocks", cx, py + 174, cw, Theme.accent(settings));
        label(g, "About " + String.format("%,d", Math.round(result.perHour())) + " " + units[build] + " per hour",
            cx, py + 186, cw, Theme.accent(settings));
        label(g, "Estimate with level 100 enchants and no mutations", cx, py + ph - 28, cw, GREY);
        label(g, "Prestige and rank come from the Progress tab", cx, py + ph - 16, cw, GREY);
    }

    private boolean spotifySource() {
        return "true".equals(settings.get("music.spotify", "false"));
    }

    private void music(GuiGraphicsExtractor g) {
        boolean spotifyTab = spotifySource();
        button(g, "My Files", cx, py + 26, 70, 16, !spotifyTab, () -> {
            settings.set("music.spotify", false);
            rebuildWidgets();
        });
        button(g, "Spotify", cx + 72, py + 26, 70, 16, spotifyTab, () -> {
            settings.set("music.spotify", true);
            page = 0;
            rebuildWidgets();
        });
        boolean onScreen = "true".equals(settings.get("hud.music", "false"));
        button(g, onScreen ? "On Screen: On" : "On Screen: Off", cx + cw - 90, py + 26, 90, 16, onScreen,
            () -> settings.set("hud.music", !onScreen));
        int volume = settings.number("music.volume", 60);

        if (!spotifyTab) {
            Music music = ElderHelper.music;
            button(g, "<<", cx, py + 46, 26, music::previous);
            button(g, music.playing() ? "Pause" : "Play", cx + 28, py + 46, 40, music::toggle);
            button(g, ">>", cx + 70, py + 46, 26, music::next);
            button(g, "Stop", cx + 98, py + 46, 32, music::stop);
            button(g, "-", cx + 134, py + 46, 16, () -> settings.set("music.volume", Math.max(0, volume - 10)));
            label(g, volume + "%", cx + 153, py + 50, 28, Theme.text(settings));
            button(g, "+", cx + 182, py + 46, 16, () -> settings.set("music.volume", Math.min(100, volume + 10)));
            button(g, "Folder", cx + cw - 44, py + 46, 44, music::openFolder);
            button(g, settings.on("music.shuffle") ? "Shuffle: On" : "Shuffle: Off", cx, py + 64, 78,
                () -> settings.toggle("music.shuffle"));
            label(g, music.nowPlaying().isEmpty() ? "Nothing Playing" : "Playing: " + music.nowPlaying(),
                cx + 82, py + 68, cw - 82, Theme.accent(settings));
            List<String> songs = music.songs();
            if (songs.isEmpty()) {
                label(g, "Press Folder, drop in MP3, OGG or WAV files,", cx, py + 90, cw, Theme.text(settings));
                label(g, "then open this tab again.", cx, py + 102, cw, Theme.text(settings));
                return;
            }
            int size = Math.max(1, (ph - 108) / 18);
            int from = paging(g, songs.size(), size);
            for (int i = from; i < Math.min(songs.size(), from + size); i++) {
                int index = i;
                button(g, songs.get(i), cx, py + 84 + (i - from) * 18, cw, 16,
                    songs.get(i).equals(music.current()), () -> music.play(index));
            }
            return;
        }

        Spotify spotify = ElderHelper.spotify;
        label(g, "Needs Spotify Premium. Make an app at developer.spotify.com", cx, py + 50, cw, GREY);
        label(g, "and give it this Redirect URI, then paste its Client ID:", cx, py + 62, cw, GREY);
        label(g, "Client ID", cx, py + 83, 58, GREY);
        g.text(font, Spotify.REDIRECT, cx, py + 100, Theme.accent(settings), true);
        button(g, "Copy Address", cx + cw - 80, py + 96, 80, spotify::copyRedirect);
        button(g, spotify.connected() ? "Reconnect" : "Connect", cx, py + 116, 80, spotify::login);
        button(g, "Log Out", cx + 84, py + 116, 60, spotify::logout);
        label(g, spotify.status(), cx, py + 140, cw, Theme.text(settings));
        if (!spotify.connected()) return;
        label(g, spotify.nowPlaying().isEmpty() ? "Nothing Playing" : spotify.nowPlaying(), cx, py + 154, cw,
            Theme.accent(settings));
        button(g, "<<", cx, py + 170, 30, spotify::previous);
        button(g, spotify.playing() ? "Pause" : "Play", cx + 32, py + 170, 44, spotify::toggle);
        button(g, ">>", cx + 78, py + 170, 30, spotify::next);
        button(g, "Vol -", cx + 114, py + 170, 36, () -> spotify.volume(-10));
        button(g, "Vol +", cx + 152, py + 170, 36, () -> spotify.volume(10));
    }

    private void display(GuiGraphicsExtractor g) {
        label(g, "Pick what stays on your screen, then move it.", cx, py + 28, cw, GREY);
        int third = (cw - 8) / 3;
        Hud.Box[] boxes = Hud.Box.values();
        for (int i = 0; i < boxes.length; i++) {
            Hud.Box box = boxes[i];
            boolean on = box.on(settings);
            button(g, box.title, cx + (i % 3) * (third + 4), py + 40 + (i / 3) * 18, third, 16, on,
                () -> box.flip(settings));
        }
        int w = (cw - 4) / 2;
        button(g, "Open Display Studio (H)", cx, py + 112, cw, 16, false,
            () -> Minecraft.getInstance().gui.setScreen(new HudEditor()));
        int mode = Theme.pick(settings, "hud.timers.mode", 0, Hud.TIMER_MODES.length);
        label(g, "Timer Box Shows:", cx, py + 134, 100, Theme.accent(settings));
        button(g, Hud.TIMER_MODES[mode], cx + 104, py + 130, cw - 104,
            () -> settings.set("hud.timers.mode", (mode + 1) % Hud.TIMER_MODES.length));
        for (int i = 0; i < Timers.MINES.length; i++) {
            Timers.Mine m = Timers.MINES[i];
            boolean on = settings.on("hud.mine." + m.key());
            button(g, m.name(), cx + (i % 2) * (w + 4), py + 148 + (i / 2) * 18, w, 16, on,
                () -> settings.toggle("hud.mine." + m.key()));
        }
        label(g, settings.on("hud.visible") ? "J hides everything on screen" : "Screen display is hidden. Press J",
            cx, py + ph - 16, cw, GREY);
    }

    private void wiki(GuiGraphicsExtractor g) {
        List<String[]> entries = Guide.read("/wiki.txt").stream().map(l -> l.split("\\|", -1)).toList();
        if (category.isEmpty()) {
            var names = new LinkedHashSet<String>();
            entries.forEach(e -> names.add(e[0]));
            int i = 0;
            int w = (cw - 8) / 3;
            for (String name : names) {
                button(g, name, cx + (i % 3) * (w + 4), py + 28 + (i / 3) * 26, w, 22, false, () -> {
                    category = name;
                    page = 0;
                });
                i++;
            }
            return;
        }
        button(g, "< Back", cx + cw - 50, py + 24, 50, () -> {
            category = "";
            page = 0;
        });
        label(g, category, cx, py + 28, cw - 60, Theme.accent(settings));
        List<String> lines = new ArrayList<>();
        for (String[] e : entries) {
            if (!e[0].equals(category)) continue;
            for (String line : wrap("- " + e[1], cw - 4)) lines.add(line);
            lines.add("");
        }
        int size = Math.max(1, (ph - 72) / 11);
        int from = paging(g, lines.size(), size);
        for (int i = from; i < Math.min(lines.size(), from + size); i++) {
            label(g, lines.get(i), cx, py + 44 + (i - from) * 11, cw, Theme.text(settings));
        }
    }

    private void treasureTab(GuiGraphicsExtractor g) {
        int kind = treasure.selected();
        int w = cw / Treasure.KINDS.length;
        for (int i = 0; i < Treasure.KINDS.length; i++) {
            int index = i;
            button(g, Treasure.KINDS[i][0], cx + i * w, py + 26, w - 2, 16, i == kind, () -> {
                settings.set("treasure.selected", index);
                rebuildWidgets();
            });
        }
        label(g, Treasure.KINDS[kind][0] + " Map: " + Treasure.KINDS[kind][1] + " Blocks", cx, py + 50, cw, GREY);
        label(g, treasure.percent(kind) + "% Done", cx, py + 64, cw, Theme.accent(settings));
        bar(g, cx, py + 78, cw, treasure.percent(kind) / 100.0, Theme.accent(settings));
        label(g, treasure.need(kind) == 0 ? "Type how many blocks your map asks for"
            : treasure.left(kind) + " blocks left to mine", cx, py + 90, cw, Theme.text(settings));
        label(g, "Blocks Needed", cx, py + 112, 90, GREY);
        label(g, "Blocks Mined", cx, py + 134, 90, GREY);
        button(g, "Reset", cx + 158, py + 130, 44, () -> {
            treasure.set(kind, treasure.need(kind), 0);
            rebuildWidgets();
        });
        button(g, "Read My Maps", cx, py + 154, 100, () -> {
            if (!treasure.readMaps(Minecraft.getInstance())) {
                ElderHelper.say("No block count found on your maps. Type the numbers in.");
            }
            rebuildWidgets();
        });
        button(g, settings.on("treasure.count") ? "Counting: On" : "Counting: Off", cx + 104, py + 154, 100,
            () -> settings.toggle("treasure.count"));
        if (kind == 4) {
            String only = settings.get("treasure.block", "");
            button(g, only.isEmpty() ? "Use Block I Look At" : "Only: " + only + " (Clear)", cx, py + 174, 204, () -> {
                Minecraft mc = Minecraft.getInstance();
                if (!only.isEmpty()) settings.set("treasure.block", "");
                else if (mc.level != null && mc.hitResult instanceof BlockHitResult hit
                        && hit.getType() == HitResult.Type.BLOCK) {
                    settings.set("treasure.block", mc.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString());
                }
            });
        }
    }

    private void recipes(GuiGraphicsExtractor g) {
        List<String> rows = Guide.read("/recipes.txt").stream().filter(r -> r.toLowerCase().contains(search)).toList();
        int from = paging(g, rows.size(), listSize());
        for (int i = from; i < Math.min(rows.size(), from + listSize()); i++) {
            String row = rows.get(i);
            int cut = row.indexOf('|');
            listRow(g, py + 46 + (i - from) * 24, row.substring(0, cut), row.substring(cut + 1), 0, Theme.text(settings));
        }
    }

    private void cycle(GuiGraphicsExtractor g, int slot, String name, String[] values, String key, int fallback) {
        int now = Theme.pick(settings, key, fallback, values.length);
        setting(g, slot, name + ": " + values[now], () -> settings.set(key, (now + 1) % values.length));
    }

    private void flip(GuiGraphicsExtractor g, int slot, String name, String key) {
        setting(g, slot, name + ": " + (settings.on(key) ? "On" : "Off"), () -> settings.toggle(key));
    }

    private void setting(GuiGraphicsExtractor g, int slot, String text, Runnable action) {
        int w = (cw - 4) / 2;
        button(g, text, cx + (slot % 2) * (w + 4), py + 28 + (slot / 2) * 22, w, 18, false, action);
    }

    private void settingsTab(GuiGraphicsExtractor g) {
        cycle(g, 0, "Accent", Theme.ACCENT_NAMES, "accent", 0);
        cycle(g, 1, "Background", Theme.BACK_NAMES, "background", 0);
        cycle(g, 2, "Text", Theme.TEXT_NAMES, "text", 0);
        int opacity = Theme.pick(settings, "opacity", 2, Theme.OPACITY.length);
        setting(g, 3, "Opacity: " + Theme.OPACITY[opacity] + "%",
            () -> settings.set("opacity", (opacity + 1) % Theme.OPACITY.length));
        cycle(g, 4, "Trail", Theme.TRAIL_NAMES, "trail.color", 0);
        cycle(g, 5, "Smoke Size", Theme.SIZE_NAMES, "trail.size", 1);
        flip(g, 6, "Smoke Trail", "trail");
        flip(g, 7, "Map Text", "hud.treasure");
        setting(g, 8, "Move Screen Display", () -> Minecraft.getInstance().gui.setScreen(new HudEditor()));
        flip(g, 9, "Screen Display", "hud.visible");
        int zoom = Theme.pick(settings, "minimap.zoom", 1, 3);
        setting(g, 10, "Minimap Zoom: " + new String[] {"Far", "Normal", "Close"}[zoom],
            () -> settings.set("minimap.zoom", (zoom + 1) % 3));
        flip(g, 11, "Record Map", "map.record");
        flip(g, 10, "Mine Alerts", "alerts");
        int warn = settings.number("warn.minutes", 5);
        setting(g, 11, "Warn: " + warn + " Min Before",
            () -> settings.set("warn.minutes", warn == 1 ? 3 : warn == 3 ? 5 : warn == 5 ? 10 : warn == 10 ? 15 : 1));
        flip(g, 12, "Action Bar %", "treasure.actionbar");
        setting(g, 13, "Reset Look", () -> {
            for (String key : new String[] {"accent", "background", "text", "opacity", "trail.color", "trail.size",
                "hud.size"}) settings.remove(key);
            for (Hud.Box box : Hud.Box.values()) {
                for (String part : new String[] {".x", ".y", ".scale"}) settings.remove("hud." + box.key + part);
            }
        });
        int sound = Theme.pick(settings, "sound.default", 0, Sounds.NAMES.length);
        setting(g, 14, "Ping: " + Sounds.NAMES[sound], () -> {
            settings.set("sound.default", (sound + 1) % Sounds.NAMES.length);
            Sounds.ping(settings, "");
        });
        int volume = settings.number("sound.volume", 100);
        setting(g, 15, "Volume: " + volume + "%", () -> {
            settings.set("sound.volume", volume >= 100 ? 25 : volume + 25);
            Sounds.ping(settings, "");
        });
        label(g, "Sound ID", cx, py + 210, 66, GREY);
        label(g, "Keys: Options, Controls", cx, py + ph - 14, cw, GREY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        for (Hit h : List.copyOf(hits)) {
            if (event.x() >= h.x() && event.x() < h.x() + h.w() && event.y() >= h.y() && event.y() < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && pages > 1) {
            page += scrollY < 0 ? 1 : -1;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!(getFocused() instanceof EditBox) && ElderHelper.OPEN_MENU.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        settings.save();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
