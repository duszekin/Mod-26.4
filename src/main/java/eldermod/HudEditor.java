package eldermod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Drag panels to move them. Click one to change how it looks. */
final class HudEditor extends Screen {
    private record Button(int x, int y, int w, Runnable action) {}

    private final Map<Hud.Box, Hud.Area> areas = new EnumMap<>(Hud.Box.class);
    private final List<Button> buttons = new ArrayList<>();
    private static final int[] GRIDS = {0, 4, 8, 16};
    private Hud.Box selected, dragging;
    private double grabX, grabY;

    HudEditor() {
        super(Component.literal("Screen Display Studio"));
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, boolean lit, Runnable action) {
        int accent = Theme.accent(ElderHelper.settings);
        boolean over = g.mouseX() >= x && g.mouseX() < x + w && g.mouseY() >= y && g.mouseY() < y + 14;
        g.fill(x, y, x + w, y + 14, lit ? Hud.alpha(accent, 0x90) : over ? 0xC0404656 : 0xC0181B24);
        g.outline(x, y, w, 14, lit || over ? accent : 0xFF505666);
        g.centeredText(font, Text.title(text), x + w / 2, y + 3, 0xFFFFFFFF);
        buttons.add(new Button(x, y, w, action));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Settings s = ElderHelper.settings;
        areas.clear();
        buttons.clear();
        int grid = GRIDS[Theme.pick(s, "studio.grid", 0, GRIDS.length)];
        if (s.on("studio.dim")) g.fill(0, 0, width, height, 0x90000000);
        if (grid > 0) {
            for (int x = 0; x < width; x += grid) g.fill(x, 0, x + 1, height, 0x18FFFFFF);
            for (int y = 0; y < height; y += grid) g.fill(0, y, width, y + 1, 0x18FFFFFF);
        }
        button(g, grid == 0 ? "Grid: Off" : "Grid: " + grid, 4, 4, 58, grid > 0,
            () -> s.set("studio.grid", (Theme.pick(s, "studio.grid", 0, GRIDS.length) + 1) % GRIDS.length));
        button(g, "Darken", 64, 4, 46, s.on("studio.dim"), () -> s.toggle("studio.dim"));
        int slot = Theme.pick(s, "studio.slot", 0, 3);
        button(g, "Layout " + (slot + 1), 112, 4, 54, false, () -> s.set("studio.slot", (slot + 1) % 3));
        button(g, "Save", 168, 4, 36, false, () -> layout(slot, true));
        button(g, "Load", 206, 4, 36, false, () -> layout(slot, false));
        if (dragging != null) {
            g.fill(width / 2, 0, width / 2 + 1, height, 0x40FFFFFF);
            g.fill(0, height / 2, width, height / 2 + 1, 0x40FFFFFF);
        }
        for (Hud.Box box : Hud.Box.values()) {
            if (!box.on(s)) continue;
            List<Hud.Row> rows = Hud.rows(box);
            if (rows.isEmpty()) rows = List.of(Hud.Row.of("Shows up when there is data"));
            Hud.Area a = Hud.draw(g, box, rows);
            if (box == selected) g.outline(a.x() - 3, a.y() - 3, a.w() + 6, a.h() + 6, 0xFFFFFFFF);
            areas.put(box, a);
        }

        // list of panels along the bottom
        Hud.Box[] boxes = Hud.Box.values();
        int cell = Math.min(104, (width - 8) / 6), left = (width - cell * 6) / 2;
        for (int i = 0; i < boxes.length; i++) {
            Hud.Box box = boxes[i];
            button(g, box.title, left + i % 6 * cell + 1, height - 34 + i / 6 * 16, cell - 2, box.on(s), () -> {
                box.flip(s);
                selected = box.on(s) ? box : null;
            });
        }

        if (selected != null && selected.on(s)) {
            Hud.Box box = selected;
            int y = height - 86, w = Math.min(76, (width - 8) / 5), x = (width - w * 5) / 2;
            int colour = box.colour(s);
            button(g, "Style: " + Hud.STYLES[box.style(s)], x + 1, y, w - 2, false,
                () -> s.set("hud." + box.key + ".style", (box.style(s) + 1) % Hud.STYLES.length));
            button(g, colour == 0 ? "Menu Colour" : Theme.ACCENT_NAMES[colour - 1], x + w + 1, y, w - 2, false,
                () -> s.set("hud." + box.key + ".colour", (colour + 1) % (Theme.ACCENT_NAMES.length + 1)));
            button(g, "Title", x + w * 2 + 1, y, w - 2, box.header(s), () -> s.toggle("hud." + box.key + ".header"));
            button(g, "Bars", x + w * 3 + 1, y, w - 2, box.bars(s), () -> s.toggle("hud." + box.key + ".bars"));
            button(g, "Reset", x + w * 4 + 1, y, w - 2, false, () -> box.reset(s));
            button(g, "Smaller", x + 1, y + 16, w - 2, false, () -> box.resize(s, -5));
            button(g, "Bigger", x + w + 1, y + 16, w - 2, false, () -> box.resize(s, 5));
            button(g, "Style For All", x + w * 2 + 1, y + 16, w - 2, false, () -> {
                for (Hud.Box other : Hud.Box.values()) {
                    s.set("hud." + other.key + ".style", box.style(s));
                    s.set("hud." + other.key + ".colour", box.colour(s));
                }
            });
            button(g, "Animation", x + w * 3 + 1, y + 16, w - 2, s.on("hud.animate"), () -> s.toggle("hud.animate"));
            g.centeredText(font, box.title + ", " + box.size(s) + "%", x + w * 4 + w / 2, y + 19, 0xFFFFFFFF);
            int text = box.look(s, ".text", Theme.TEXT_NAMES.length), back = box.look(s, ".back", Theme.BACK_NAMES.length);
            int opacity = box.look(s, ".opacity", Theme.OPACITY.length);
            button(g, "Text: " + (text == 0 ? "Menu" : Theme.TEXT_NAMES[text - 1]), x + 1, y + 32, w - 2, false,
                () -> s.set("hud." + box.key + ".text", (text + 1) % (Theme.TEXT_NAMES.length + 1)));
            button(g, back == 0 ? "Back: Menu" : Theme.BACK_NAMES[back - 1], x + w + 1, y + 32, w - 2, false,
                () -> s.set("hud." + box.key + ".back", (back + 1) % (Theme.BACK_NAMES.length + 1)));
            button(g, opacity == 0 ? "Solid: Menu" : "Solid: " + Theme.OPACITY[opacity - 1] + "%", x + w * 2 + 1, y + 32, w - 2, false,
                () -> s.set("hud." + box.key + ".opacity", (opacity + 1) % (Theme.OPACITY.length + 1)));
        } else {
            g.centeredText(font, Text.title("drag to move, click to style, scroll to resize, Esc when done"),
                width / 2, height - 50, 0xFFFFFFFF);
        }
        super.extractRenderState(g);
    }

    private Hud.Box at(double x, double y) {
        Hud.Box found = null;
        for (var entry : areas.entrySet()) {
            Hud.Area a = entry.getValue();
            if (x >= a.x() && x < a.x() + a.w() && y >= a.y() && y < a.y() + a.h()) found = entry.getKey();
        }
        return found;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        for (Button b : buttons) {
            if (event.x() >= b.x() && event.x() < b.x() + b.w() && event.y() >= b.y() && event.y() < b.y() + 14) {
                b.action().run();
                return true;
            }
        }
        dragging = at(event.x(), event.y());
        selected = dragging;
        if (dragging != null) {
            grabX = event.x() - areas.get(dragging).x();
            grabY = event.y() - areas.get(dragging).y();
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    /** Copies every panel's place and look into a saved layout, or back out of it. */
    private void layout(int slot, boolean save) {
        Settings s = ElderHelper.settings;
        if (!save && !s.data.containsKey("layout." + slot)) {
            ElderHelper.say("Layout " + (slot + 1) + " is empty");
            return;
        }
        for (Hud.Box box : Hud.Box.values()) {
            List<String> keys = new ArrayList<>(List.of(""));
            keys.addAll(List.of(Hud.Box.PARTS));
            for (String part : keys) {
                String live = "hud." + box.key + part, kept = "layout." + slot + "." + box.key + part;
                String from = save ? live : kept, to = save ? kept : live;
                if (s.data.containsKey(from)) s.set(to, s.data.getProperty(from));
                else s.remove(to);
            }
        }
        if (save) s.set("layout." + slot, true);
        ElderHelper.say("Layout " + (slot + 1) + (save ? " saved" : " loaded"));
    }

    /** Position in thousandths, pulled to the edges and the middle when close. */
    private static int snap(double pixel, int free) {
        int value = (int) Math.round(pixel * 1000 / free);
        value = Math.max(0, Math.min(1000, value));
        for (int stop : new int[] {0, 500, 1000}) {
            if (Math.abs(value - stop) * free / 1000 <= 5) return stop;
        }
        return value;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging == null) return super.mouseDragged(event, dragX, dragY);
        Hud.Area a = areas.get(dragging);
        if (a == null) return true;
        int grid = GRIDS[Theme.pick(ElderHelper.settings, "studio.grid", 0, GRIDS.length)];
        double px = event.x() - grabX, py = event.y() - grabY;
        if (grid > 0) {
            px = Math.round(px / grid) * grid;
            py = Math.round(py / grid) * grid;
        }
        ElderHelper.settings.set("hud." + dragging.key + ".x", snap(px, Math.max(1, width - a.w())));
        ElderHelper.settings.set("hud." + dragging.key + ".y", snap(py, Math.max(1, height - a.h())));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        Hud.Box box = at(mouseX, mouseY);
        if (box == null || scrollY == 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        box.resize(ElderHelper.settings, scrollY > 0 ? 5 : -5);
        selected = box;
        return true;
    }

    @Override
    public void removed() {
        ElderHelper.settings.save();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
