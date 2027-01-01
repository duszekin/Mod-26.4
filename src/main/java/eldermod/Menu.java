package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The menu opened with B. */
final class Menu extends Screen {
    private static final String[] TABS = {"Timers", "Mobs", "Places", "Recipes", "Treasure", "Settings"};
    private static final String[] ACCENT_NAMES = {"Gold", "Aqua", "Green", "Purple", "Red"};
    private static final int[] ACCENTS = {0xFFFFB52E, 0xFF35D0E8, 0xFF5BD75B, 0xFFB57BFF, 0xFFFF6464};
    private static final String[] STYLES = {"", "melee", "ranged", "magic"};
    private static final int[] OPACITY = {60, 75, 90, 100};
    private static final int WHITE = 0xFFFFFFFF, GREY = 0xFFA0A4B0, GREEN = 0xFF6CE66C, ROW = 0x30FFFFFF;

    private final Settings settings = ElderHelper.settings;
    private final Guide guide = ElderHelper.guide;
    private final Treasure treasure = ElderHelper.treasure;

    private int px, py, pw, ph, cx, cw;
    private int page;
    private String search = "";
    private List<String> rows = List.of();
    private final List<Button> first = new ArrayList<>();
    private final List<Button> second = new ArrayList<>();

    Menu() {
        super(Component.literal("Elder Helper"));
    }

    private int tab() {
        return Math.floorMod(settings.number("menu.tab", 0), TABS.length);
    }

    private int accent() {
        return ACCENTS[Math.floorMod(settings.number("accent", 0), ACCENTS.length)];
    }

    private int perPage() {
        return Math.max(1, (ph - 78) / 22);
    }

    private Button button(String label, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
            .bounds(x, y, w, 18).build());
    }

    /** A button whose label shows the current value and updates when clicked. */
    private void option(int x, int y, int w, Supplier<String> label, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label.get()), b -> {
            action.run();
            b.setMessage(Component.literal(label.get()));
        }).bounds(x, y, w, 18).build());
    }

    private EditBox box(int x, int y, int w, String value, Consumer<String> changed) {
        EditBox box = new EditBox(font, x, y, w, 18, Component.literal("input"));
        box.setMaxLength(40);
        box.setValue(value);
        box.setResponder(changed);
        return addRenderableWidget(box);
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.replace(",", "").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 420);
        ph = Math.min(height - 12, 236);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + 88;
        cw = pw - 96;
        first.clear();
        second.clear();

        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            button(TABS[i], px + 6, py + 28 + i * 22, 74, () -> {
                settings.set("menu.tab", index);
                page = 0;
                search = "";
                rebuildWidgets();
            });
        }
        if (guide.active()) button("Stop guide", px + 6, py + ph - 24, 74, () -> {
            guide.stop();
            rebuildWidgets();
        });

        switch (tab()) {
            case 0 -> initTimers();
            case 1 -> initMobs();
            case 2 -> initPlaces();
            case 3 -> initRecipes();
            case 4 -> initTreasure();
            default -> initSettings();
        }
        refresh();
    }

    private void go(String name) {
        guide.go(name);
        onClose();
    }

    private int timerRow() {
        return Math.min(31, (ph - 34) / Timers.MINES.length);
    }

    private void initTimers() {
        for (int i = 0; i < Timers.MINES.length; i++) {
            Timers.Mine m = Timers.MINES[i];
            int y = py + 28 + i * timerRow() + 4;
            option(cx + cw - 96, y, 56, () -> settings.on("alert." + m.key()) ? "Alert on" : "Muted",
                () -> settings.toggle("alert." + m.key()));
            button("Go", cx + cw - 36, y, 36, () -> go(m.key()));
        }
    }

    private void pager() {
        button("<", cx + cw - 44, py + ph - 24, 20, () -> turn(-1));
        button(">", cx + cw - 20, py + ph - 24, 20, () -> turn(1));
    }

    private void turn(int by) {
        int pages = Math.max(1, (rows.size() + perPage() - 1) / perPage());
        page = Math.floorMod(page + by, pages);
        refresh();
    }

    private String row(int i) {
        int index = page * perPage() + i;
        return index < rows.size() ? rows.get(index) : null;
    }

    private void initMobs() {
        box(cx + 34, py + 26, 36, String.valueOf(settings.number("level", 1)), v -> {
            settings.set("level", Math.max(1, parse(v)));
            page = 0;
            refresh();
        });
        option(cx + 74, py + 26, 58, () -> {
            String s = settings.get("style", "");
            return s.isEmpty() ? "any style" : s;
        }, () -> {
            String now = settings.get("style", "");
            int i = 0;
            while (i < STYLES.length - 1 && !STYLES[i].equals(now)) i++;
            settings.set("style", STYLES[(i + 1) % STYLES.length]);
            page = 0;
            refresh();
        });
        box(cx + 138, py + 26, cw - 138, search, v -> {
            search = Guide.key(v);
            page = 0;
            refresh();
        }).setHint(Component.literal("search all mobs"));
        for (int i = 0; i < perPage(); i++) {
            int n = i;
            first.add(button("Go", cx + cw - 36, py + 50 + i * 22, 36, () -> go(row(n))));
        }
        pager();
    }

    private void initPlaces() {
        box(cx, py + 26, cw - 70, search, v -> {
            search = Guide.key(v);
            page = 0;
            refresh();
        }).setHint(Component.literal("search, or name a marker"));
        button("Mark here", cx + cw - 66, py + 26, 66, () -> {
            guide.mark(search);
            refresh();
        });
        for (int i = 0; i < perPage(); i++) {
            int n = i;
            first.add(button("Go", cx + cw - 36, py + 50 + i * 22, 36, () -> go(row(n))));
            second.add(button("\u2605", cx + cw - 58, py + 50 + i * 22, 20, () -> {
                guide.toggleFavourite(row(n));
                refresh();
            }));
        }
        pager();
    }

    private void initRecipes() {
        box(cx, py + 26, cw, search, v -> {
            search = v.toLowerCase().trim();
            page = 0;
            refresh();
        }).setHint(Component.literal("search item or material"));
        pager();
    }

    private void initTreasure() {
        int kind = treasure.selected();
        for (int i = 0; i < Treasure.KINDS.length; i++) {
            int index = i;
            int w = cw / Treasure.KINDS.length;
            Button b = button(Treasure.KINDS[i][0], cx + i * w, py + 26, w - 2, () -> {
                settings.set("treasure.selected", index);
                rebuildWidgets();
            });
            b.active = i != kind;
        }
        box(cx + 92, py + 108, 60, String.valueOf(treasure.need(kind)),
            v -> treasure.set(kind, parse(v), treasure.done(kind)));
        box(cx + 92, py + 130, 60, String.valueOf(treasure.done(kind)),
            v -> treasure.set(kind, treasure.need(kind), parse(v)));
        button("Reset", cx + 158, py + 130, 44, () -> {
            treasure.set(kind, treasure.need(kind), 0);
            rebuildWidgets();
        });
        button("Read my maps", cx, py + 154, 100, () -> {
            if (!treasure.readMaps(Minecraft.getInstance())) {
                ElderHelper.say("No block count found on your maps. Type the numbers in.");
            }
            rebuildWidgets();
        });
        option(cx + 104, py + 154, 100, () -> settings.on("treasure.count") ? "Counting: on" : "Counting: off",
            () -> settings.toggle("treasure.count"));
        if (kind == 4) {
            option(cx, py + 176, 204, () -> {
                String only = settings.get("treasure.block", "");
                return only.isEmpty() ? "Use block I look at" : "Only: " + only + " (clear)";
            }, () -> {
                Minecraft mc = Minecraft.getInstance();
                if (!settings.get("treasure.block", "").isEmpty()) settings.set("treasure.block", "");
                else if (mc.level != null && mc.hitResult instanceof BlockHitResult hit
                        && hit.getType() == HitResult.Type.BLOCK) {
                    settings.set("treasure.block", mc.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString());
                }
            });
        }
    }

    private void initSettings() {
        int w = Math.min(cw, 220);
        option(cx, py + 28, w, () -> "Colour: " + ACCENT_NAMES[Math.floorMod(settings.number("accent", 0), ACCENTS.length)],
            () -> settings.set("accent", (settings.number("accent", 0) + 1) % ACCENTS.length));
        option(cx, py + 50, w, () -> "Background: " + OPACITY[Math.floorMod(settings.number("opacity", 2), OPACITY.length)] + "%",
            () -> settings.set("opacity", (settings.number("opacity", 2) + 1) % OPACITY.length));
        option(cx, py + 72, w, () -> "Mine alerts: " + onOff("alerts"), () -> settings.toggle("alerts"));
        option(cx, py + 94, w, () -> "Warn me " + settings.number("warn.minutes", 5) + " min before", () -> {
            int m = settings.number("warn.minutes", 5);
            settings.set("warn.minutes", m == 1 ? 3 : m == 3 ? 5 : m == 5 ? 10 : m == 10 ? 15 : 1);
        });
        option(cx, py + 116, w, () -> "Particle trail: " + onOff("trail"), () -> settings.toggle("trail"));
        option(cx, py + 138, w, () -> "Map % while mining: " + onOff("treasure.actionbar"),
            () -> settings.toggle("treasure.actionbar"));
    }

    private String onOff(String key) {
        return settings.on(key) ? "on" : "off";
    }

    /** Rebuild the list for the current tab and show only the buttons that have a row. */
    private void refresh() {
        rows = switch (tab()) {
            case 1 -> search.isEmpty()
                ? guide.best(settings.number("level", 1), settings.get("style", ""))
                : guide.mobs(search);
            case 2 -> guide.places(search);
            case 3 -> Guide.read("/recipes.txt").stream().filter(r -> r.toLowerCase().contains(search)).toList();
            default -> List.of();
        };
        for (int i = 0; i < first.size(); i++) first.get(i).setVisible(row(i) != null);
        for (int i = 0; i < second.size(); i++) second.get(i).setVisible(row(i) != null);
    }

    private void label(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int colour) {
        g.text(font, font.plainSubstrByWidth(text, Math.max(0, maxWidth)), x, y, colour, true);
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, double part, int colour) {
        g.fill(x, y, x + w, y + 4, ROW);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, part))), y + 4, colour);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int alpha = OPACITY[Math.floorMod(settings.number("opacity", 2), OPACITY.length)] * 255 / 100;
        g.fill(px, py, px + pw, py + ph, alpha << 24 | 0x14161E);
        g.fill(px, py, px + pw, py + 2, accent());
        g.fill(px + 84, py + 24, px + 85, py + ph - 6, ROW);
        g.fill(px + 2, py + 28 + tab() * 22, px + 4, py + 46 + tab() * 22, accent());
        label(g, "ELDER HELPER", px + 8, py + 10, 100, accent());
        label(g, TABS[tab()], cx, py + 10, cw, WHITE);
        if (guide.active()) label(g, "Guiding: " + Guide.pretty(guide.targetName()), cx + 60, py + 10, cw - 60, GREEN);

        switch (tab()) {
            case 0 -> drawTimers(g);
            case 1, 2, 3 -> drawList(g);
            case 4 -> drawTreasure(g);
            default -> label(g, "Change the B key in Options, Controls", cx, py + 166, cw, GREY);
        }
        super.extractRenderState(g);
    }

    private void drawTimers(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < Timers.MINES.length; i++) {
            Timers.Mine m = Timers.MINES[i];
            int y = py + 28 + i * timerRow();
            boolean open = m.open(now);
            label(g, "P" + m.prestige() + " " + m.name(), cx, y + 3, cw - 100, WHITE);
            label(g, (open ? "OPEN, closes in " : "opens in ") + Timers.time(m.left(now)), cx, y + 14, cw - 100,
                open ? GREEN : GREY);
            double total = open ? Timers.OPEN : m.period() - Timers.OPEN;
            bar(g, cx, y + 24, cw - 100, 1 - m.left(now) / total, open ? GREEN : accent());
        }
    }

    private void drawList(GuiGraphicsExtractor g) {
        int tab = tab();
        if (tab == 1) label(g, "Lvl", cx + 8, py + 31, 26, GREY);
        for (int i = 0; i < perPage(); i++) {
            String row = row(i);
            if (row == null) break;
            int y = py + 50 + i * 22;
            g.fill(cx, y, cx + cw, y + 20, ROW);
            if (tab == 1) {
                String xp = guide.xp(row);
                label(g, Guide.pretty(row), cx + 4, y + 2, cw - 44, WHITE);
                label(g, "lvl " + guide.level(row) + (xp.isEmpty() ? "" : "  " + xp + " XP") + "  " + guide.distance(row),
                    cx + 4, y + 11, cw - 44, GREY);
            } else if (tab == 2) {
                label(g, Guide.pretty(row), cx + 4, y + 2, cw - 66, guide.favourite(row) ? accent() : WHITE);
                label(g, guide.distance(row), cx + 4, y + 11, cw - 66, GREY);
            } else {
                int cut = row.indexOf('|');
                label(g, row.substring(0, cut), cx + 4, y + 2, cw - 8, WHITE);
                label(g, row.substring(cut + 1), cx + 4, y + 11, cw - 8, GREY);
            }
        }
        if (rows.isEmpty()) label(g, "Nothing found", cx + 4, py + 54, cw, GREY);
        int pages = Math.max(1, (rows.size() + perPage() - 1) / perPage());
        label(g, "Page " + (page + 1) + " of " + pages, cx, py + ph - 19, cw - 50, GREY);
    }

    private void drawTreasure(GuiGraphicsExtractor g) {
        int kind = treasure.selected();
        label(g, Treasure.KINDS[kind][0] + " map: " + Treasure.KINDS[kind][1] + " blocks", cx, py + 50, cw, GREY);
        label(g, treasure.percent(kind) + "% done", cx, py + 64, cw, accent());
        bar(g, cx, py + 78, cw, treasure.percent(kind) / 100.0, accent());
        label(g, treasure.need(kind) == 0 ? "Type how many blocks your map asks for"
            : treasure.left(kind) + " blocks left to mine", cx, py + 90, cw, WHITE);
        label(g, "Blocks needed", cx, py + 113, 90, GREY);
        label(g, "Blocks mined", cx, py + 135, 90, GREY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab() >= 1 && tab() <= 3 && scrollY != 0) {
            turn(scrollY < 0 ? 1 : -1);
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
