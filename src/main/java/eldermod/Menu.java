package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The menu opened with B: a rail of groups, a row of pages and cards that follow the chosen colours. */
final class Menu extends Screen {
    private static final String[] GROUPS = {"Mines", "Explore", "Progress", "Build", "Music", "Settings"};
    private static final String[] GROUP_ICONS = {"diamond_pickaxe", "compass", "nether_star", "anvil", "jukebox", "comparator"};
    private static final String[][] PAGES = {
        {"Timers", "Blocks", "Remnants"},
        {"Mobs", "NPCs", "Places", "Minimap", "Map"},
        {"Progress", "Treasure", "Strategy", "Boosters"},
        {"Pickaxe", "Recipes", "Wiki"},
        {"Music"},
        {"Screen", "Look", "Decor", "Alerts"}
    };
    private static final String[] STYLES = {"", "melee", "ranged", "magic"};
    private static final String[] FILTERS = {"All", "Melee", "Ranged", "Magic", "Armour", "Potions", "Food", "Other"};
    private static final int RAIL = 56;
    private static final String[] ROOMS = {"Compact", "Normal", "Large"};
    private static final int[][] ROOM = {{370, 232}, {430, 256}, {500, 300}};
    private static final String[] TOPICS = {"Gems", "Shards", "XP", "Prestige"};
    private static final String[] ANIMATIONS = {"Zoom", "Slide", "Drop", "Off"};
    private static final int GREY = 0xFF9BA0AE, GREEN = 0xFF6CE66C, CARD = 0x16FFFFFF, HOVER = 0x2CFFFFFF;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private record Recipe(String name, String[] materials, String kind, String level) {}

    private static final List<Recipe> RECIPES = Guide.read("/recipes.txt").stream().map(l -> l.split("\\|", -1))
        .map(p -> new Recipe(p[0], p[1].split(", "), p[2], p[3])).toList();

    private final Settings settings = ElderHelper.settings;
    private final Guide guide = ElderHelper.guide;
    private final Treasure treasure = ElderHelper.treasure;
    private final Xp xp = ElderHelper.xp;
    private final List<Hit> hits = new ArrayList<>();
    private final List<int[]> fields = new ArrayList<>();

    private int px, py, pw, ph, cx, cw, top;
    private int page, pages = 1;
    private String search = "";
    private String category = "";
    private String filter = "All";
    private Recipe open;
    private boolean editing;
    private int build;
    private int topic, boost;
    private String newName = "waypoint";
    private float zoom = 1;
    private int mx, my;
    private long openedAt = System.currentTimeMillis(), closedAt;
    private String buildKey = "";
    private Builds.Result result;

    Menu() {
        super(Component.literal("Project Elder"));
    }

    private int group() {
        return Math.floorMod(settings.number("menu.group", 0), GROUPS.length);
    }

    private String current() {
        String[] list = PAGES[group()];
        return list[Math.floorMod(settings.number("menu.page." + group(), 0), list.length)];
    }

    @Override
    protected void init() {
        int room = Theme.pick(settings, "menu.room", 1, ROOMS.length);
        float wanted = Math.max(70, Math.min(140, settings.number("menu.size", 100))) / 100f;
        // never so big that the pages stop fitting on the screen
        zoom = Math.min(wanted, Math.max(1, Math.min(width / 352f, height / 240f)));
        int sw = (int) (width / zoom), sh = (int) (height / zoom);
        // leave space at the sides for the charms when there is room
        int sides = Decor.on(settings, "icons") && sw >= 410 ? 60 : 12;
        pw = Math.min(sw - sides, ROOM[room][0]);
        ph = Math.min(sh - 12, ROOM[room][1]);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + RAIL + 8;
        cw = pw - RAIL - 16;
        top = py + 46;
        fields.clear();

        switch (current()) {
            case "Mobs" -> {
                box(cx + 24, top, 30, String.valueOf(settings.number("level", 1)), v -> {
                    settings.set("level", Math.max(1, parse(v)));
                    page = 0;
                });
                searchBox(cx + 130, top, cw - 130, "Search All Mobs");
            }
            case "NPCs" -> searchBox(cx, top, cw, "Search Name Or What You Need");
            case "Places" -> searchBox(cx, top, cw - 70, "Search, Or Name A Marker");
            case "Blocks" -> searchBox(cx, top, cw, "Type A Block, Like Diamond");
            case "Recipes" -> {
                if (open == null) searchBox(cx, top, cw, "Search Item Or Material");
            }
            case "Minimap" -> box(cx, top + 66, cw - 84, newName, v -> newName = v);
            case "Progress" -> {
                if (editing) {
                    box(cx + 90, top + 20, 50, String.valueOf(xp.prestige()), v -> xp.setPrestige(parse(v)));
                    box(cx + 90, top + 40, 50, xp.letter(xp.rank()), v -> xp.setRank(v));
                    box(cx + 90, top + 60, 70, String.valueOf(xp.done()), v -> xp.setDone(parse(v)));
                    box(cx + 90, top + 80, 50, String.valueOf(xp.perBlock()),
                        v -> settings.set("xp.block", Math.max(1, parse(v))));
                }
            }
            case "Treasure" -> {
                int kind = treasure.selected();
                box(cx + 44, top + 108, 50, String.valueOf(treasure.need(kind)),
                    v -> treasure.set(kind, parse(v), treasure.done(kind)));
                box(cx + 140, top + 108, 50, String.valueOf(treasure.done(kind)),
                    v -> treasure.set(kind, treasure.need(kind), parse(v)));
            }
            case "Pickaxe" -> {
                box(cx + 40, top + 40, 30, String.valueOf(settings.number("pick.weight", 100)),
                    v -> settings.set("pick.weight", parse(v)));
                box(cx + 110, top + 40, 24, String.valueOf(settings.number("turbo.upgrades", 0)),
                    v -> settings.set("turbo.upgrades", Math.min(20, parse(v))));
                box(cx + 186, top + 40, 24, String.valueOf(settings.number("turbo.speed", 8)),
                    v -> settings.set("turbo.speed", parse(v)));
            }
            case "Alerts" -> box(cx + 52, top + 100, cw - 52,
                settings.get("sound.id", "minecraft:entity.experience_orb.pickup"),
                v -> settings.set("sound.id", v.trim())).setMaxLength(100);
            default -> {
            }
        }
    }

    /** A text field on a rounded backing, 16 high. */
    private EditBox box(int x, int y, int w, String value, Consumer<String> changed) {
        fields.add(new int[] {x, y, w});
        EditBox box = new EditBox(font, x + 4, y + 4, w - 8, 10, Component.literal("Input"));
        box.setBordered(false);
        box.setMaxLength(40);
        box.setValue(value);
        box.setResponder(changed);
        return addRenderableWidget(box);
    }

    private void searchBox(int x, int y, int w, String hint) {
        box(x, y, w, search, v -> {
            search = v.toLowerCase(Locale.ROOT).trim();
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

    private void open(int group, int sub) {
        if (PAGES[group][sub].equals("Map")) {
            Minecraft.getInstance().gui.setScreen(new MapScreen());
            return;
        }
        settings.set("menu.group", group);
        settings.set("menu.page." + group, sub);
        page = 0;
        search = "";
        category = "";
        this.open = null;
        editing = false;
        rebuildWidgets();
    }

    private void go(String name) {
        guide.go(name);
        onClose();
    }

    // ---- drawing helpers ----

    private int accent() {
        return Theme.accent(settings);
    }

    private int white() {
        return Theme.text(settings);
    }

    private void label(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int colour) {
        g.text(font, font.plainSubstrByWidth(Text.title(text), Math.max(0, maxWidth)), x, y, colour, true);
    }

    private void right(GuiGraphicsExtractor g, String text, int x, int y, int colour) {
        String shown = Text.title(text);
        g.text(font, shown, x - font.width(shown), y, colour, true);
    }

    private void big(GuiGraphicsExtractor g, String text, int x, int y, float scale, int colour) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, Text.title(text), 0, 0, colour, true);
        g.pose().popMatrix();
    }

    private boolean over(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Ui.round(g, x, y, w, h, CARD);
    }

    /** A card that can be clicked. */
    private void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean selected, Runnable action) {
        Ui.round(g, x, y, w, h, over(g, x, y, w, h) ? HOVER : CARD);
        if (selected) g.fill(x + 4, y + h - 2, x + w - 4, y + h - 1, accent());
        hits.add(new Hit(x, y, w, h, action));
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, int h, boolean selected, Runnable action) {
        boolean over = over(g, x, y, w, h);
        Ui.round(g, x, y, w, h, selected ? accent() & 0x50FFFFFF : over ? HOVER : CARD);
        String shown = font.plainSubstrByWidth(Text.title(text), w - 4);
        g.text(font, shown, x + (w - font.width(shown)) / 2, y + (h - 8) / 2, selected ? 0xFFFFFFFF : white(), true);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, Runnable action) {
        button(g, text, x, y, w, 16, false, action);
    }

    /** A card with a name on the left and a switch on the right. */
    private void toggle(GuiGraphicsExtractor g, String text, int x, int y, int w, boolean on, Runnable action) {
        tile(g, x, y, w, 18, false, action);
        label(g, text, x + 6, y + 5, w - 30, white());
        Ui.toggle(g, x + w - 22, y + 4, on, accent());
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
        if (pages > 1) {
            int y = py + ph - 18;
            right(g, (page + 1) + " / " + pages, cx + cw - 46, y + 3, GREY);
            button(g, "<", cx + cw - 40, y, 18, 14, false, () -> page--);
            button(g, ">", cx + cw - 18, y, 18, 14, false, () -> page++);
        }
        return page * perPage;
    }

    /** How many rows of a height fit between y and the page buttons. */
    private int rows(int y, int height) {
        return Math.max(1, (py + ph - 20 - y) / height);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        hits.clear();
        pages = 1;
        int accent = accent();
        mx = (int) toMenuX(g.mouseX());
        my = (int) toMenuY(g.mouseY());
        int animation = Theme.pick(settings, "menu.animation", 0, ANIMATIONS.length);
        float shown = animation == 3 ? 1 : Math.min(1, (System.currentTimeMillis() - openedAt) / 220f);
        if (closedAt != 0) shown = Math.max(0, 1 - (System.currentTimeMillis() - closedAt) / 160f);
        float ease = 1 - (1 - shown) * (1 - shown) * (1 - shown);
        float grow = animation == 0 ? 0.6f + 0.4f * ease : 1;
        float slideX = animation == 1 ? (1 - ease) * -width : 0, slideY = animation == 2 ? (1 - ease) * -height : 0;
        g.pose().pushMatrix();
        g.pose().translate(width / 2f + slideX, height / 2f + slideY + (animation == 0 ? (1 - ease) * 14 : 0));
        g.pose().scale(zoom * grow, zoom * grow);
        g.pose().translate(-width / 2f, -height / 2f);
        // fully gone: nothing left to draw while the screen is about to close
        if (closedAt != 0 && shown <= 0) {
            g.pose().popMatrix();
            return;
        }
        Decor.draw(g, settings, px, py, pw, ph);
        Ui.round(g, px - 1, py - 1, pw + 2, ph + 2, accent & 0x60FFFFFF);
        Ui.round(g, px, py, pw, ph, Theme.background(settings));
        Ui.round(g, px + 3, py + 3, RAIL - 2, ph - 6, 0x30000000);

        label(g, "PROJECT ELDER", cx, py + 8, cw, accent);
        if (guide.active()) {
            label(g, "Guiding: " + Guide.pretty(guide.targetName()), cx + 90, py + 8, cw - 136, GREEN);
            button(g, "Stop", px + pw - 40, py + 5, 34, 14, false, guide::stop);
        }

        int step = Math.min(38, (ph - 12) / GROUPS.length);
        for (int i = 0; i < GROUPS.length; i++) {
            int index = i, y = py + 6 + i * step;
            boolean on = i == group();
            Ui.round(g, px + 6, y, RAIL - 8, step - 3,
                on ? accent & 0x48FFFFFF : over(g, px + 6, y, RAIL - 8, step - 3) ? HOVER : 0);
            Ui.item(g, Ui.icon(GROUP_ICONS[i]), px + 6 + (RAIL - 24) / 2, y + Math.max(0, (step - 30) / 2) + 1);
            if (step >= 30) {
                String name = GROUPS[i];
                g.centeredText(font, name, px + 4 + RAIL / 2, y + step - 13, on ? 0xFFFFFFFF : GREY);
            }
            hits.add(new Hit(px + 6, y, RAIL - 8, step - 3,
                () -> open(index, Math.floorMod(settings.number("menu.page." + index, 0), PAGES[index].length))));
        }

        String[] list = PAGES[group()];
        int tabW = Math.min(72, (cw - (list.length - 1) * 3) / list.length);
        for (int i = 0; i < list.length; i++) {
            int index = i;
            button(g, list[i], cx + i * (tabW + 3), py + 22, tabW, 16, list[i].equals(current()), () -> open(group(), index));
        }

        for (int[] f : fields) Ui.round(g, f[0], f[1], f[2], 16, 0x50000000);

        switch (current()) {
            case "Timers" -> timers(g);
            case "Blocks" -> blocks(g);
            case "Remnants" -> remnants(g);
            case "Mobs" -> mobs(g);
            case "NPCs" -> npcs(g);
            case "Places" -> places(g);
            case "Progress" -> progress(g);
            case "Treasure" -> treasureTab(g);
            case "Strategy" -> strategy(g);
            case "Boosters" -> boosters(g);
            case "Minimap" -> minimap(g);
            case "Decor" -> decor(g);
            case "Pickaxe" -> pickaxe(g);
            case "Recipes" -> recipes(g);
            case "Wiki" -> wiki(g);
            case "Music" -> music(g);
            case "Screen" -> screen(g);
            case "Look" -> look(g);
            default -> alerts(g);
        }
        super.extractRenderState(g);
        g.pose().popMatrix();
    }

    private double toMenuX(double x) {
        return (x - width / 2.0) / zoom + width / 2.0;
    }

    private double toMenuY(double y) {
        return (y - height / 2.0) / zoom + height / 2.0;
    }

    /** Plays the closing animation first; the screen goes away in tick. */
    @Override
    public void onClose() {
        if (Theme.pick(settings, "menu.animation", 0, ANIMATIONS.length) == 3) super.onClose();
        else if (closedAt == 0) closedAt = System.currentTimeMillis();
    }

    @Override
    public void tick() {
        if (closedAt != 0 && System.currentTimeMillis() - closedAt >= 160) super.onClose();
    }

    // ---- mines ----

    private void timers(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        int w = (cw - 4) / 2, h = Math.min(62, (py + ph - 6 - top) / 3 - 4);
        String[] icons = {"prismarine_shard", "nautilus_shell", "gold_ingot", "magma_cream", "echo_shard", "sculk_catalyst"};
        for (int i = 0; i < Timers.MINES.length; i++) {
            Timers.Mine m = Timers.MINES[i];
            int x = cx + (i % 2) * (w + 4), y = top + (i / 2) * (h + 4);
            boolean isOpen = m.open(now);
            card(g, x, y, w, h);
            Ui.item(g, Ui.icon(icons[i]), x + 4, y + 3);
            label(g, m.name(), x + 24, y + 3, w - 28, white());
            label(g, "P" + m.prestige() + (w < 160 ? "" : isOpen ? ", open" : ", opens in"), x + 24, y + 13, w - 28, isOpen ? GREEN : GREY);
            right(g, Timers.time(m.left(now)), x + w - 5, y + 13, isOpen ? GREEN : accent());
            double total = isOpen ? Timers.OPEN : m.period() - Timers.OPEN;
            Ui.bar(g, x + 5, y + h - 23, w - 10, 3, 1 - m.left(now) / total, isOpen ? GREEN : accent());
            button(g, "\u266a " + Sounds.label(settings, m.key()), x + 5, y + h - 17, w - 48, 14, false,
                () -> Sounds.next(settings, m.key()));
            button(g, "Go", x + w - 40, y + h - 17, 35, 14, false, () -> go(m.key()));
        }
    }

    private void blocks(GuiGraphicsExtractor g) {
        int y0 = top + 20;
        if (search.isEmpty()) {
            List<String> names = Mines.blocks("");
            int cols = cw < 320 ? 2 : 3, w = (cw - (cols - 1) * 4) / cols, per = rows(y0, 22) * cols;
            int from = paging(g, names.size(), per);
            for (int i = from; i < Math.min(names.size(), from + per); i++) {
                String block = names.get(i);
                int x = cx + (i - from) % cols * (w + 4), y = y0 + (i - from) / cols * 22;
                tile(g, x, y, w, 20, false, () -> {
                    search = block.toLowerCase(Locale.ROOT);
                    page = 0;
                    rebuildWidgets();
                });
                Ui.item(g, Ui.block(block), x + 3, y + 2);
                label(g, block, x + 23, y + 6, w - 25, white());
            }
            return;
        }
        List<Mines.Mine> found = Mines.with(search);
        if (found.isEmpty()) label(g, "No mine has that block.", cx, y0 + 6, cw, GREY);
        button(g, "< All Blocks", cx, py + ph - 18, 74, 14, false, () -> {
            search = "";
            page = 0;
            rebuildWidgets();
        });
        int size = rows(y0, 28);
        int from = paging(g, found.size(), size);
        for (int i = from; i < Math.min(found.size(), from + size); i++) {
            Mines.Mine mine = found.get(i);
            int y = y0 + (i - from) * 28;
            List<String> has = mine.blocks().stream().filter(b -> b.toLowerCase(Locale.ROOT).contains(search)).toList();
            card(g, cx, y, cw, 26);
            Ui.item(g, Ui.block(has.get(0)), cx + 5, y + 5);
            label(g, mine.label(), cx + 26, y + 4, cw - 70, mine.unlocked() ? GREEN : white());
            label(g, (mine.unlocked() ? "" : "Needs " + mine.needs() + ", ") + (int) mine.distance() + " blocks away, "
                + String.join(", ", has), cx + 26, y + 15, cw - 70, GREY);
            button(g, "Go", cx + cw - 40, y + 5, 35, () -> {
                guide.goTo(mine.name(), mine.x(), mine.y(), mine.z());
                onClose();
            });
        }
    }

    private void remnants(GuiGraphicsExtractor g) {
        card(g, cx, top, cw, 56);
        Ui.item(g, Ui.block("Mutated Remnants"), cx + 6, top + 6);
        label(g, "Mutated Remnant Spotter", cx + 28, top + 6, cw - 32, white());
        label(g, "Sparkles on remnants in plain sight.", cx + 28, top + 18, cw - 32, GREY);
        label(g, "Never through walls (X-ray is banned).", cx + 28, top + 30, cw - 32, GREY);
        label(g, Remnants.target().isEmpty() ? "Not set up yet" : ElderHelper.remnants.count() + " in sight",
            cx + 28, top + 42, cw - 32, Remnants.target().isEmpty() ? 0xFFFFB050 : GREEN);
        toggle(g, "Sparkle On Remnants In Sight", cx, top + 60, cw, settings.on("remnant.show"),
            () -> settings.toggle("remnant.show"));
        toggle(g, "Show Count On Screen", cx, top + 80, cw, Hud.Box.REMNANTS.on(settings),
            () -> Hud.Box.REMNANTS.flip(settings));
        button(g, "Use Block I Look At", cx, top + 102, cw, Remnants::learn);
        label(g, "Look at a remnant, then press the button.", cx, top + 124, cw, GREY);
    }

    // ---- explore ----

    private void row(GuiGraphicsExtractor g, int y, ItemStack icon, String first, String second, int right, int colour) {
        card(g, cx, y, cw, 24);
        Ui.item(g, icon, cx + 5, y + 4);
        label(g, first, cx + 26, y + 3, cw - right - 30, colour);
        label(g, second, cx + 26, y + 13, cw - right - 30, GREY);
    }

    private void mobs(GuiGraphicsExtractor g) {
        label(g, "Lvl", cx + 2, top + 4, 22, GREY);
        String style = settings.get("style", "");
        button(g, style.isEmpty() ? "Any Style" : style, cx + 60, top, 64, () -> {
            int i = 0;
            while (i < STYLES.length - 1 && !STYLES[i].equals(style)) i++;
            settings.set("style", STYLES[(i + 1) % STYLES.length]);
            page = 0;
        });
        List<String> list = search.isEmpty()
            ? guide.best(settings.number("level", 1), style)
            : guide.mobs(Guide.key(search));
        int y0 = top + 20, size = rows(y0, 26);
        int from = paging(g, list.size(), size);
        for (int i = from; i < Math.min(list.size(), from + size); i++) {
            String mob = list.get(i);
            int y = y0 + (i - from) * 26;
            String worth = guide.xp(mob);
            ItemStack icon = Ui.icon(Guide.key(mob) + "_spawn_egg");
            if (icon.isEmpty()) icon = Ui.icon("iron_sword");
            row(g, y, icon, Guide.pretty(mob), "Level " + guide.level(mob) + (worth.isEmpty() ? "" : ", " + worth + " XP")
                + ", " + guide.distance(mob), 44, white());
            button(g, "Go", cx + cw - 40, y + 4, 35, () -> go(mob));
        }
    }

    private void npcs(GuiGraphicsExtractor g) {
        List<String[]> list = Guide.read("/npcs.txt").stream()
            .filter(l -> l.toLowerCase(Locale.ROOT).contains(search)).map(l -> l.split("\\|", -1)).toList();
        int y0 = top + 20, size = rows(y0, 37);
        int from = paging(g, list.size(), size);
        for (int i = from; i < Math.min(list.size(), from + size); i++) {
            String[] n = list.get(i);
            int y = y0 + (i - from) * 37;
            card(g, cx, y, cw, 35);
            Ui.item(g, Ui.icon("player_head"), cx + 5, y + 9);
            label(g, n[0], cx + 26, y + 4, cw - 72, accent());
            label(g, n[1], cx + 26, y + 14, cw - 72, white());
            label(g, n[2], cx + 26, y + 24, cw - 72, GREY);
            if (!n[3].isEmpty()) button(g, "Go", cx + cw - 40, y + 9, 35, () -> go(n[3]));
        }
    }

    private void places(GuiGraphicsExtractor g) {
        button(g, "Mark Here", cx + cw - 66, top, 66, () -> guide.mark(Guide.key(search)));
        List<String> list = guide.places(Guide.key(search));
        int y0 = top + 20, size = rows(y0, 26);
        int from = paging(g, list.size(), size);
        for (int i = from; i < Math.min(list.size(), from + size); i++) {
            String place = list.get(i);
            int y = y0 + (i - from) * 26;
            row(g, y, Ui.icon(guide.favourite(place) ? "filled_map" : "compass"), Guide.pretty(place),
                guide.distance(place), 66, guide.favourite(place) ? accent() : white());
            button(g, "\u2605", cx + cw - 62, y + 4, 20, 16, guide.favourite(place), () -> guide.toggleFavourite(place));
            button(g, "Go", cx + cw - 40, y + 4, 35, () -> go(place));
        }
    }

    // ---- progress ----

    private void progress(GuiGraphicsExtractor g) {
        if (editing) {
            label(g, "Correct anything that is wrong", cx, top + 4, cw - 60, GREY);
            button(g, "Done", cx + cw - 50, top, 50, () -> {
                editing = false;
                rebuildWidgets();
            });
            String[] names = {"Prestige", "Rank", "XP In Rank", "XP Per Block"};
            for (int i = 0; i < names.length; i++) label(g, names[i], cx + 2, top + 24 + i * 20, 86, white());
            toggle(g, "Count My Blocks", cx, top + 102, cw, settings.on("xp.count"), () -> settings.toggle("xp.count"));
            toggle(g, "Read From Server", cx, top + 122, cw, settings.on("xp.auto"), () -> settings.toggle("xp.auto"));
            button(g, "I Prestiged", cx, top + 144, (cw - 4) / 2, () -> {
                xp.prestiged();
                rebuildWidgets();
            });
            button(g, "Save Server Report", cx + (cw - 4) / 2 + 4, top + 144, (cw - 4) / 2, () -> ElderHelper.server.dump());
            return;
        }
        card(g, cx, top, cw, 38);
        big(g, "P" + xp.prestige() + "-" + xp.letter(xp.rank()), cx + 8, top + 6, 2, accent());
        int textX = cx + 22 + font.width("P40-W") * 2;
        label(g, "Prestige " + xp.prestige() + ", rank " + xp.letter(xp.rank()) + " of " + xp.letter(xp.ranks() - 1),
            textX, top + 8, cx + cw - textX - 4, white());
        label(g, ElderHelper.server.status(), textX, top + 21, cx + cw - textX - 4, ElderHelper.server.liveXp() ? GREEN : GREY);

        boolean last = xp.rank() >= xp.ranks() - 1;
        goal(g, top + 42, "experience_bottle", last ? "Last rank reached" : "Next mine " + xp.letter(xp.rank() + 1),
            last ? 1 : xp.done() / (double) Math.max(1, xp.needed(xp.rank())), xp.toNextRank());
        long total = Math.max(1, xp.prestigeTotal());
        goal(g, top + 88, "nether_star", xp.prestige() < 40 ? "Prestige " + (xp.prestige() + 1) : "Max prestige",
            1 - xp.toPrestige() / (double) total, xp.toPrestige());

        int w = (cw - 4) / 2;
        toggle(g, "Show On Screen", cx, top + 134, w, Hud.Box.XP.on(settings), () -> Hud.Box.XP.flip(settings));
        button(g, "Edit Or Fix", cx + w + 4, top + 134, w, 18, false, () -> {
            editing = true;
            rebuildWidgets();
        });
        label(g, "Estimate. /xpinfo corrects it.", cx, top + 158, cw, GREY);
    }

    private void goal(GuiGraphicsExtractor g, int y, String icon, String name, double part, long left) {
        card(g, cx, y, cw, 42);
        Ui.item(g, Ui.icon(icon), cx + 6, y + 5);
        label(g, name, cx + 28, y + 5, cw - 70, white());
        right(g, (int) (Math.max(0, Math.min(1, part)) * 100) + "%", cx + cw - 6, y + 5, accent());
        label(g, xp.amount(left), cx + 28, y + 17, cw - 34, GREY);
        Ui.bar(g, cx + 6, y + 31, cw - 12, 6, part, accent());
    }

    private void treasureTab(GuiGraphicsExtractor g) {
        int kind = treasure.selected();
        int w = (cw - 16) / Treasure.KINDS.length;
        String[] icons = {"map", "filled_map", "chest", "dead_bush", "ender_chest"};
        for (int i = 0; i < Treasure.KINDS.length; i++) {
            int index = i, x = cx + i * (w + 4);
            tile(g, x, top, w, 38, i == kind, () -> {
                settings.set("treasure.selected", index);
                rebuildWidgets();
            });
            Ui.item(g, Ui.icon(icons[i]), x + (w - 16) / 2, top + 3);
            g.centeredText(font, font.plainSubstrByWidth(Treasure.KINDS[i][0], w - 2), x + w / 2, top + 21,
                i == kind ? 0xFFFFFFFF : GREY);
            Ui.bar(g, x + 5, top + 32, w - 10, 3, treasure.percent(i) / 100.0, accent());
        }
        card(g, cx, top + 42, cw, 60);
        big(g, treasure.percent(kind) + "%", cx + 8, top + 50, 2.5f, accent());
        int textX = cx + 20 + (int) (font.width("100%") * 2.5f);
        label(g, Treasure.KINDS[kind][0] + " Map", textX, top + 50, cx + cw - textX - 4, white());
        label(g, treasure.need(kind) == 0 ? "Type its blocks below" : String.format(Locale.US, "%,d blocks left",
            treasure.left(kind)), textX, top + 62, cx + cw - textX - 4, white());
        label(g, "Usually " + Treasure.KINDS[kind][1], textX, top + 74, cx + cw - textX - 4, GREY);
        Ui.bar(g, cx + 6, top + 90, cw - 12, 6, treasure.percent(kind) / 100.0, accent());

        label(g, "Need", cx + 16, top + 112, 30, GREY);
        label(g, "Mined", cx + 108, top + 112, 34, GREY);
        button(g, "Reset", cx + 196, top + 108, 40, () -> {
            treasure.set(kind, treasure.need(kind), 0);
            rebuildWidgets();
        });
        int half = (cw - 4) / 2;
        toggle(g, "Count Blocks", cx, top + 128, half, settings.on("treasure.count"), () -> settings.toggle("treasure.count"));
        toggle(g, "Show On Screen", cx + half + 4, top + 128, half, settings.on("hud.treasure"), treasure::toggleText);
        int bw = kind == 4 ? half : cw;
        button(g, "Read My Maps", cx, top + 150, bw, () -> {
            if (!treasure.readMaps(Minecraft.getInstance())) {
                ElderHelper.say("No block count found on your maps. Type the numbers in.");
            }
            rebuildWidgets();
        });
        if (kind == 4) {
            String only = settings.get("treasure.block", "");
            button(g, only.isEmpty() ? "Use Block I Look At" : "Only " + only + " (Clear)", cx + half + 4, top + 150, half, () -> {
                Minecraft mc = Minecraft.getInstance();
                if (!only.isEmpty()) settings.set("treasure.block", "");
                else if (mc.level != null && mc.hitResult instanceof BlockHitResult hit
                        && hit.getType() == HitResult.Type.BLOCK) {
                    settings.set("treasure.block", mc.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString());
                }
            });
        }
    }

    private void strategy(GuiGraphicsExtractor g) {
        int w = (cw - 9) / 4;
        for (int i = 0; i < TOPICS.length; i++) {
            int index = i;
            button(g, TOPICS[i], cx + i * (w + 3), top, w, 16, i == topic, () -> {
                topic = index;
                page = 0;
            });
        }
        List<List<String>> tips = Guide.read("/strategies.txt").stream().filter(l -> l.startsWith(TOPICS[topic] + "|"))
            .map(l -> wrap(l.substring(l.indexOf('|') + 1), cw - 30)).toList();
        // fill each page with as many whole tips as fit
        List<List<Integer>> sheets = new ArrayList<>();
        int used = Integer.MAX_VALUE / 2, room = py + ph - 22 - (top + 20);
        for (int i = 0; i < tips.size(); i++) {
            int tall = tips.get(i).size() * 11 + 9;
            if (used + tall > room) {
                sheets.add(new ArrayList<>());
                used = 0;
            }
            sheets.get(sheets.size() - 1).add(i);
            used += tall;
        }
        int from = paging(g, sheets.size(), 1);
        if (topic < 3) {
            button(g, "Best " + TOPICS[topic] + " Pickaxe", cx, py + ph - 18, 120, 14, false, () -> {
                build = topic;
                open(3, 0);
            });
        }
        int y = top + 20;
        for (int i : sheets.isEmpty() ? List.<Integer>of() : sheets.get(from)) {
            int tall = tips.get(i).size() * 11 + 7;
            card(g, cx, y, cw, tall);
            label(g, String.valueOf(i + 1), cx + 6, y + 4, 14, accent());
            for (int n = 0; n < tips.get(i).size(); n++) label(g, tips.get(i).get(n), cx + 22, y + 4 + n * 11, cw - 26, white());
            y += tall + 2;
        }
    }

    private void boosters(GuiGraphicsExtractor g) {
        int w = (cw - 12) / 4;
        for (int i = 0; i < Boost.KINDS.length; i++) {
            int index = i, x = cx + i * (w + 4);
            tile(g, x, top, w, 46, i == boost, () -> boost = index);
            Ui.item(g, Ui.icon(Boost.ICONS[i]), x + (w - 16) / 2, top + 3);
            g.centeredText(font, Boost.KINDS[i], x + w / 2, top + 21, i == boost ? 0xFFFFFFFF : GREY);
            long left = Boost.left(i);
            g.centeredText(font, left > 0 ? Timers.time(left) : "Off", x + w / 2, top + 33, left > 0 ? GREEN : GREY);
        }
        label(g, "Used a " + Boost.KINDS[boost] + " booster? Start it:", cx, top + 52, cw, GREY);
        int[] minutes = {30, 60, 180};
        String[] names = {"+30 Min", "+1 Hour", "+3 Hours", "Stop"};
        for (int i = 0; i < names.length; i++) {
            int index = i;
            button(g, names[i], cx + i * (w + 4), top + 64, w, 18, false, () -> {
                if (index == 3) Boost.stop(boost);
                else Boost.add(boost, minutes[index]);
            });
        }
        toggle(g, "Show On Screen", cx, top + 88, cw, Hud.Box.BOOST.on(settings), () -> Hud.Box.BOOST.flip(settings));
        label(g, "It pauses while you are away.", cx, top + 112, cw, GREY);
    }

    // ---- minimap ----

    private void choice(GuiGraphicsExtractor g, int x, int y, int w, String name, String[] values, String key, int fallback) {
        int now = Theme.pick(settings, key, fallback, values.length);
        tile(g, x, y, w, 20, false, () -> settings.set(key, (now + 1) % values.length));
        label(g, name, x + 5, y + 6, w / 2, GREY);
        right(g, values[now], x + w - 5, y + 6, accent());
    }

    private void minimap(GuiGraphicsExtractor g) {
        int half = (cw - 4) / 2;
        choice(g, cx, top, half, "Markers", new String[] {"Small", "Medium", "Big"}, "minimap.size", 0);
        choice(g, cx + half + 4, top, half, "Shape", Waypoints.SHAPES, "minimap.shape", 0);
        choice(g, cx, top + 22, half, "Labels", new String[] {"None", "Name", "Distance", "Both"}, "minimap.labels", 0);
        choice(g, cx + half + 4, top + 22, half, "Zoom", new String[] {"Far", "Normal", "Near"}, "minimap.zoom", 1);
        int third = (cw - 8) / 3;
        button(g, "Minimap", cx, top + 45, third, 16, Hud.Box.MINIMAP.on(settings), () -> Hud.Box.MINIMAP.flip(settings));
        button(g, "Far On Edge", cx + third + 4, top + 45, third, 16, settings.on("minimap.edge"),
            () -> settings.toggle("minimap.edge"));
        boolean mines = "true".equals(settings.get("minimap.mines", "false"));
        button(g, "Show Mines", cx + (third + 4) * 2, top + 45, third, 16, mines, () -> settings.set("minimap.mines", !mines));
        button(g, "Add Here", cx + cw - 80, top + 66, 80, () -> {
            var player = Minecraft.getInstance().player;
            if (player != null) Waypoints.add(newName, player.getBlockX(), player.getBlockY(), player.getBlockZ());
        });
        List<Waypoints.Point> points = Waypoints.all();
        int y0 = top + 86, size = rows(y0, 20);
        int from = paging(g, points.size(), size);
        if (points.isEmpty()) label(g, "No waypoints yet. Name one and press Add Here.", cx, y0 + 4, cw, GREY);
        for (int i = from; i < Math.min(points.size(), from + size); i++) {
            Waypoints.Point p = points.get(i);
            int y = y0 + (i - from) * 20;
            card(g, cx, y, cw, 18);
            WorldMap.marker(g, cx + 9, y + 9, p.colour(), 3, p.shape());
            label(g, p.name(), cx + 18, y + 5, cw - 168, p.hidden() ? GREY : white());
            button(g, "Colour", cx + cw - 146, y + 2, 42, 14, false, () -> Waypoints.nextColour(p));
            button(g, "Shape", cx + cw - 102, y + 2, 38, 14, false, () -> Waypoints.nextShape(p));
            button(g, p.hidden() ? "Show" : "Hide", cx + cw - 62, y + 2, 32, 14, false, () -> Waypoints.hide(p));
            button(g, "X", cx + cw - 28, y + 2, 24, 14, false, () -> Waypoints.remove(p));
        }
    }

    // ---- build ----

    private void pickaxe(GuiGraphicsExtractor g) {
        int w = (cw - 8) / 3;
        String[] icons = {"emerald", "experience_bottle", "amethyst_shard"};
        for (int i = 0; i < Builds.CATEGORIES.length; i++) {
            int index = i, x = cx + i * (w + 4);
            tile(g, x, top, w, 36, i == build, () -> {
                build = index;
                page = 0;
            });
            Ui.item(g, Ui.icon(icons[i]), x + (w - 16) / 2, top + 3);
            g.centeredText(font, Builds.CATEGORIES[i], x + w / 2, top + 22, i == build ? 0xFFFFFFFF : GREY);
        }
        label(g, "Weight", cx + 2, top + 44, 38, GREY);
        label(g, "Turbo", cx + 78, top + 44, 32, GREY);
        label(g, "Blk/s", cx + 152, top + 44, 32, GREY);
        boolean unlocked = settings.on("pick.unlocked");
        button(g, unlocked ? "Unlocked" : "All", cx + 216, top + 40, cw - 216, () -> settings.toggle("pick.unlocked"));

        int limit = settings.number("pick.weight", 100);
        int upgrades = settings.number("turbo.upgrades", 0), speed = settings.number("turbo.speed", 8);
        // only search again when something changed
        String key = build + " " + limit + " " + upgrades + " " + speed + " " + unlocked + " " + xp.prestige() + " " + xp.rank();
        if (!key.equals(buildKey)) {
            buildKey = key;
            result = Builds.best(build, limit, upgrades, speed, unlocked ? xp : null);
        }
        int half = (cw - 4) / 2, y0 = top + 60;
        for (int i = 0; i < result.picked().size(); i++) {
            Builds.Ench e = result.picked().get(i);
            int x = cx + (i % 2) * (half + 4), y = y0 + (i / 2) * 26;
            card(g, x, y, half, 24);
            Ui.item(g, Ui.icon("enchanted_book"), x + 4, y + 4);
            label(g, e.name(), x + 24, y + 3, half - 44, white());
            right(g, String.valueOf(e.weight()), x + half - 5, y + 3, accent());
            label(g, e.why(), x + 24, y + 13, half - 28, GREY);
        }
        String[] units = {"gem value", "XP", "shard score"};
        int y = y0 + (result.picked().size() + 1) / 2 * 26 + 2;
        label(g, "Weight " + result.weight() + "/" + limit + ", Turbo " + Math.round(result.turboShare() * 100)
            + "% of hand blocks", cx, y, cw, accent());
        label(g, "About " + String.format(Locale.US, "%,d", Math.round(result.perHour())) + " " + units[build]
            + " an hour (estimate)", cx, y + 11, cw, GREY);
    }

    private static boolean matches(String filter, String kind) {
        return switch (filter) {
            case "Melee" -> kind.startsWith("Melee");
            case "Ranged" -> kind.startsWith("Ranged");
            case "Magic" -> kind.startsWith("Magic");
            case "Armour" -> kind.equals("Plating") || kind.equals("Weave");
            case "Potions" -> kind.equals("Potion");
            case "Food" -> kind.startsWith("Food") || kind.startsWith("Healing");
            case "Other" -> kind.equals("Material") || kind.equals("Single Use");
            default -> true;
        };
    }

    private static ItemStack kindIcon(String kind) {
        return Ui.icon(switch (kind) {
            case "Melee Weapon" -> "iron_sword";
            case "Ranged Weapon" -> "bow";
            case "Magic Weapon" -> "blaze_rod";
            case "Plating" -> "iron_chestplate";
            case "Weave" -> "string";
            case "Potion" -> "potion";
            case "Food with an Effect" -> "cooked_beef";
            case "Healing Drink" -> "honey_bottle";
            case "Single Use" -> "fire_charge";
            default -> "crafting_table";
        });
    }

    private static Recipe recipe(String name) {
        return RECIPES.stream().filter(r -> r.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private void recipes(GuiGraphicsExtractor g) {
        if (open != null) {
            card(g, cx, top, cw, 30);
            Ui.item(g, kindIcon(open.kind()), cx + 7, top + 7);
            label(g, open.name(), cx + 28, top + 5, cw - 90, accent());
            label(g, open.kind() + (open.level().isEmpty() ? "" : ", level " + open.level()), cx + 28, top + 17, cw - 90, GREY);
            button(g, "Back", cx + cw - 46, top + 7, 40, () -> {
                open = null;
                rebuildWidgets();
            });
            label(g, "You need", cx + 2, top + 36, cw, GREY);
            int step = Math.min(22, (py + ph - 6 - top - 48) / Math.max(1, open.materials().length));
            for (int i = 0; i < open.materials().length; i++) {
                String[] part = open.materials()[i].split(" ", 2);
                int y = top + 47 + i * step;
                Recipe inner = part.length > 1 ? recipe(part[1]) : null;
                card(g, cx, y, cw, step - 2);
                label(g, part[0] + " x", cx + 8, y + (step - 10) / 2, 30, accent());
                label(g, part.length > 1 ? part[1] : "", cx + 40, y + (step - 10) / 2, cw - 110, white());
                if (inner != null) button(g, "Recipe", cx + cw - 56, y + 1, 52, step - 4, false, () -> open = inner);
            }
            return;
        }
        int across = cw < 330 ? 4 : FILTERS.length, w = (cw - (across - 1) * 2) / across;
        for (int i = 0; i < FILTERS.length; i++) {
            String f = FILTERS[i];
            button(g, f, cx + i % across * (w + 2), top + 19 + i / across * 16, w, 14, f.equals(filter), () -> {
                filter = f;
                page = 0;
            });
        }
        List<Recipe> list = RECIPES.stream().filter(r -> matches(filter, r.kind())
            && (r.name() + " " + String.join(" ", r.materials())).toLowerCase(Locale.ROOT).contains(search)).toList();
        int y0 = top + 21 + (FILTERS.length + across - 1) / across * 16, half = (cw - 4) / 2, size = rows(y0, 28) * 2;
        int from = paging(g, list.size(), size);
        label(g, list.size() + " recipes", cx, py + ph - 14, 90, GREY);
        for (int i = from; i < Math.min(list.size(), from + size); i++) {
            Recipe r = list.get(i);
            int x = cx + (i - from) % 2 * (half + 4), y = y0 + (i - from) / 2 * 28;
            tile(g, x, y, half, 26, false, () -> {
                open = r;
                rebuildWidgets();
            });
            Ui.item(g, kindIcon(r.kind()), x + 4, y + 5);
            label(g, r.name(), x + 24, y + 4, half - 28, white());
            label(g, (r.level().isEmpty() ? "" : "Lv " + r.level() + ", ") + String.join(", ", r.materials()),
                x + 24, y + 15, half - 28, GREY);
        }
    }

    private void wiki(GuiGraphicsExtractor g) {
        List<String[]> entries = Guide.read("/wiki.txt").stream().map(l -> l.split("\\|", -1)).toList();
        if (category.isEmpty()) {
            var names = new LinkedHashSet<String>();
            entries.forEach(e -> names.add(e[0]));
            int cols = cw < 320 ? 2 : 3, w = (cw - (cols - 1) * 4) / cols;
            int h = Math.max(14, Math.min(30, (py + ph - 6 - top) / Math.max(1, (names.size() + cols - 1) / cols) - 2));
            int i = 0;
            for (String name : names) {
                int x = cx + (i % cols) * (w + 4), y = top + (i / cols) * (h + 2);
                tile(g, x, y, w, h, false, () -> {
                    category = name;
                    page = 0;
                });
                boolean icon = h >= 16 && font.width(Text.title(name)) <= w - 26;
                if (icon) Ui.item(g, Ui.icon("book"), x + 4, y + (h - 16) / 2);
                label(g, name, x + (icon ? 23 : 4), y + (h - 8) / 2, w - (icon ? 25 : 6), white());
                i++;
            }
            return;
        }
        button(g, "< Back", cx + cw - 50, top, 50, () -> {
            category = "";
            page = 0;
        });
        label(g, category, cx, top + 4, cw - 60, accent());
        List<String> lines = new ArrayList<>();
        for (String[] e : entries) {
            if (!e[0].equals(category)) continue;
            lines.addAll(wrap("- " + e[1], cw - 12));
            lines.add("");
        }
        int y0 = top + 20, size = rows(y0 + 8, 11);
        int from = paging(g, lines.size(), size);
        card(g, cx, y0, cw, size * 11 + 6);
        for (int i = from; i < Math.min(lines.size(), from + size); i++) {
            label(g, lines.get(i), cx + 6, y0 + 4 + (i - from) * 11, cw - 8, white());
        }
    }

    // ---- music ----

    private void music(GuiGraphicsExtractor g) {
        Music music = ElderHelper.music;
        int volume = settings.number("music.volume", 60);
        card(g, cx, top, cw, 44);
        Ui.item(g, Ui.icon("jukebox"), cx + 6, top + 5);
        label(g, music.nowPlaying().isEmpty() ? "Nothing Playing" : music.nowPlaying(), cx + 28, top + 9, cw - 34, accent());
        button(g, "<<", cx + 6, top + 25, 26, 15, false, music::previous);
        button(g, music.playing() ? "Pause" : "Play", cx + 34, top + 25, 40, 15, false, music::toggle);
        button(g, ">>", cx + 76, top + 25, 26, 15, false, music::next);
        button(g, "Stop", cx + 104, top + 25, 32, 15, false, music::stop);
        button(g, "-", cx + 142, top + 25, 16, 15, false, () -> settings.set("music.volume", Math.max(0, volume - 10)));
        label(g, volume + "%", cx + 161, top + 29, 28, white());
        button(g, "+", cx + 190, top + 25, 16, 15, false, () -> settings.set("music.volume", Math.min(100, volume + 10)));
        int half = (cw - 4) / 2;
        toggle(g, "Shuffle", cx, top + 48, half, settings.on("music.shuffle"), () -> settings.toggle("music.shuffle"));
        toggle(g, "Show On Screen", cx + half + 4, top + 48, half, Hud.Box.MUSIC.on(settings),
            () -> Hud.Box.MUSIC.flip(settings));
        button(g, "Open Music Folder", cx, top + 70, cw, music::openFolder);
        List<String> songs = music.songs();
        if (songs.isEmpty()) {
            label(g, "Drop in MP3, OGG or WAV files, then reopen.", cx, top + 92, cw, GREY);
            return;
        }
        int size = rows(top + 90, 18);
        int from = paging(g, songs.size(), size);
        for (int i = from; i < Math.min(songs.size(), from + size); i++) {
            int index = i;
            button(g, songs.get(i), cx, top + 90 + (i - from) * 18, cw, 16,
                songs.get(i).equals(music.current()), () -> music.play(index));
        }
    }

    // ---- settings ----

    private void screen(GuiGraphicsExtractor g) {
        button(g, "Open Display Studio (H)", cx, top, cw, 18, true,
            () -> Minecraft.getInstance().gui.setScreen(new HudEditor()));
        int w = (cw - 8) / 3;
        Hud.Box[] boxes = Hud.Box.values();
        // squeeze the rows so the timer choices below still fit
        int row = Math.max(20, Math.min(30, (py + ph - 4 - top - 20 - 50) / ((boxes.length + 2) / 3)));
        for (int i = 0; i < boxes.length; i++) {
            Hud.Box box = boxes[i];
            int x = cx + (i % 3) * (w + 4), y = top + 20 + (i / 3) * row;
            boolean on = box.on(settings);
            tile(g, x, y, w, row - 2, on, () -> box.flip(settings));
            if (row >= 27) {
                Ui.item(g, new ItemStack(box.icon()), x + 3, y + 5);
                label(g, box.title, x + 22, y + 4, w - 24, on ? white() : GREY);
                Ui.toggle(g, x + w - 22, y + 14, on, accent());
            } else {
                label(g, box.title, x + 4, y + (row - 10) / 2, w - 26, on ? white() : GREY);
                Ui.toggle(g, x + w - 21, y + (row - 12) / 2, on, accent());
            }
        }
        int y = top + 20 + (boxes.length + 2) / 3 * row;
        int mode = Theme.pick(settings, "hud.timers.mode", 0, Hud.TIMER_MODES.length);
        button(g, "Timer Box Shows: " + Hud.TIMER_MODES[mode], cx, y, cw,
            () -> settings.set("hud.timers.mode", (mode + 1) % Hud.TIMER_MODES.length));
        for (int i = 0; i < Timers.MINES.length && y + 32 + i / 3 * 16 <= py + ph - 2; i++) {
            Timers.Mine m = Timers.MINES[i];
            boolean on = settings.on("hud.mine." + m.key());
            button(g, m.name(), cx + (i % 3) * (w + 4), y + 18 + (i / 3) * 16, w, 14, on,
                () -> settings.toggle("hud.mine." + m.key()));
        }
    }

    private void cycle(GuiGraphicsExtractor g, int slot, String name, String[] values, String key, int fallback) {
        int now = Theme.pick(settings, key, fallback, values.length);
        setting(g, slot, name, values[now], () -> settings.set(key, (now + 1) % values.length));
    }

    private void flip(GuiGraphicsExtractor g, int slot, String name, String key) {
        int w = (cw - 4) / 2;
        toggle(g, name, cx + (slot % 2) * (w + 4), top + (slot / 2) * 22, w, settings.on(key), () -> settings.toggle(key));
    }

    private void setting(GuiGraphicsExtractor g, int slot, String name, String value, Runnable action) {
        int w = (cw - 4) / 2, x = cx + (slot % 2) * (w + 4), y = top + (slot / 2) * 22;
        tile(g, x, y, w, 18, false, action);
        label(g, name, x + 6, y + 5, w / 2, GREY);
        right(g, value, x + w - 6, y + 5, accent());
    }

    private void look(GuiGraphicsExtractor g) {
        cycle(g, 0, "Accent", Theme.ACCENT_NAMES, "accent", 0);
        cycle(g, 1, "Background", Theme.BACK_NAMES, "background", 0);
        cycle(g, 2, "Text", Theme.TEXT_NAMES, "text", 0);
        int opacity = Theme.pick(settings, "opacity", 2, Theme.OPACITY.length);
        setting(g, 3, "Opacity", Theme.OPACITY[opacity] + "%",
            () -> settings.set("opacity", (opacity + 1) % Theme.OPACITY.length));
        cycle(g, 4, "Trail", Theme.TRAIL_NAMES, "trail.color", 0);
        cycle(g, 5, "Trail Style", Guide.trailStyles(), "trail.style", 0);
        cycle(g, 6, "Trail Size", Theme.SIZE_NAMES, "trail.size", 1);
        flip(g, 7, "Guide Trail", "trail");
        cycle(g, 8, "Animation", ANIMATIONS, "menu.animation", 0);
        cycle(g, 9, "Room", ROOMS, "menu.room", 1);

        int size = Math.max(70, Math.min(140, settings.number("menu.size", 100)));
        card(g, cx, top + 112, cw, 20);
        label(g, "Menu Size", cx + 6, top + 118, 60, GREY);
        label(g, size + "%" + (zoom * 100 < size - 1 ? " (screen fits " + Math.round(zoom * 100) + "%)" : ""),
            cx + 70, top + 118, cw - 128, accent());
        button(g, "-", cx + cw - 46, top + 114, 20, 16, false, () -> resize(size - 10));
        button(g, "+", cx + cw - 22, top + 114, 20, 16, false, () -> resize(size + 10));
        button(g, "Reset Look", cx, top + 134, cw, () -> {
            for (String key : new String[] {"accent", "background", "text", "opacity", "trail.color", "trail.size",
                "trail.style", "menu.size", "menu.room", "menu.animation", "hud.size"}) settings.remove(key);
            for (Hud.Box box : Hud.Box.values()) box.reset(settings);
            rebuildWidgets();
        });
    }

    private void resize(int size) {
        settings.set("menu.size", Math.max(70, Math.min(140, size)));
        rebuildWidgets();
    }

    private void decor(GuiGraphicsExtractor g) {
        label(g, "Decorations around the menu. Mix any of them.", cx, top + 2, cw, GREY);
        int half = (cw - 4) / 2;
        for (int i = 0; i < Decor.PARTS.length; i++) {
            String[] part = Decor.PARTS[i];
            boolean on = Decor.on(settings, part[0]);
            toggle(g, part[1], cx + (i % 2) * (half + 4), top + 16 + (i / 2) * 22, half, on,
                () -> settings.set("decor." + part[0], !on));
        }
        int colour = Theme.pick(settings, "decor.colour", 0, Theme.ACCENT_NAMES.length + 1);
        button(g, "Colour: " + (colour == 0 ? "Same As Menu" : Theme.ACCENT_NAMES[colour - 1]), cx, top + 86, cw, 18, false,
            () -> settings.set("decor.colour", (colour + 1) % (Theme.ACCENT_NAMES.length + 1)));
        choice(g, cx, top + 108, half, "Amount", Decor.AMOUNTS, "decor.amount", 1);
        choice(g, cx + half + 4, top + 108, half, "Charms", Decor.CHARMS, "decor.charms", 0);
        button(g, "All Off", cx, top + 132, cw, () -> {
            for (String[] part : Decor.PARTS) settings.set("decor." + part[0], false);
        });
    }

    private void alerts(GuiGraphicsExtractor g) {
        flip(g, 0, "Mine Alerts", "alerts");
        int warn = settings.number("warn.minutes", 5);
        setting(g, 1, "Warn", warn + " min before",
            () -> settings.set("warn.minutes", warn == 1 ? 3 : warn == 3 ? 5 : warn == 5 ? 10 : warn == 10 ? 15 : 1));
        int sound = Theme.pick(settings, "sound.default", 0, Sounds.NAMES.length);
        setting(g, 2, "Ping", Sounds.NAMES[sound], () -> {
            settings.set("sound.default", (sound + 1) % Sounds.NAMES.length);
            Sounds.ping(settings, "");
        });
        int volume = settings.number("sound.volume", 100);
        setting(g, 3, "Volume", volume + "%", () -> {
            settings.set("sound.volume", volume >= 100 ? 25 : volume + 25);
            Sounds.ping(settings, "");
        });
        flip(g, 4, "Map Text", "hud.treasure");
        flip(g, 5, "Action Bar %", "treasure.actionbar");
        flip(g, 6, "Prestige Ready", "xp.ready");
        label(g, "Custom sound, picked with Ping: Custom", cx, top + 90, cw, GREY);
        label(g, "Sound ID", cx + 2, top + 104, 48, white());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (closedAt != 0) return true;
        double x = toMenuX(event.x()), y = toMenuY(event.y());
        for (Hit h : List.copyOf(hits)) {
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(new MouseButtonEvent(x, y, event.buttonInfo()), doubled);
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
