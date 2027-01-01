package eldermod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** The full map: drag to move, scroll to zoom, click a pin to be guided, right-click to add a waypoint. */
final class MapScreen extends Screen {
    private static final int SIDE = 150;

    private record Hit(int x, int y, int w, int h, Runnable action) {}
    private record Pin(int x, int y, String name, String detail, int bx, int by, int bz) {}

    private final List<Hit> hits = new ArrayList<>();
    private final List<Pin> pins = new ArrayList<>();
    private EditBox name;
    private double centreX, centreZ, zoom = 1, pressX, pressY, moved;
    private boolean pressed;
    private int page;

    MapScreen() {
        super(Component.literal("Project Elder Map"));
    }

    @Override
    protected void init() {
        name = new EditBox(font, width - SIDE + 6, 24, SIDE - 12, 16, Component.literal("Waypoint Name"));
        name.setMaxLength(24);
        name.setHint(Component.literal("Waypoint Name"));
        addRenderableWidget(name);
        centre();
    }

    private void centre() {
        var player = minecraft.player;
        if (player != null) {
            centreX = player.getX();
            centreZ = player.getZ();
        }
    }

    private int mapWidth() {
        return width - SIDE;
    }

    private int sx(double blockX) {
        return (int) Math.round(mapWidth() / 2.0 + (blockX - centreX) * zoom);
    }

    private int sy(double blockZ) {
        return (int) Math.round(height / 2.0 + (blockZ - centreZ) * zoom);
    }

    private void button(GuiGraphicsExtractor g, String text, int x, int y, int w, boolean lit, Runnable action) {
        int accent = Theme.accent(ElderHelper.settings);
        boolean over = g.mouseX() >= x && g.mouseX() < x + w && g.mouseY() >= y && g.mouseY() < y + 14;
        g.fill(x, y, x + w, y + 14, lit ? Hud.alpha(accent, 0x90) : over ? 0xE0404656 : 0xE0181B24);
        g.outline(x, y, w, 14, lit || over ? accent : 0xFF505666);
        g.centeredText(font, Text.title(text), x + w / 2, y + 3, 0xFFFFFFFF);
        hits.add(new Hit(x, y, w, 14, action));
    }

    private void addPin(GuiGraphicsExtractor g, String label, String detail, int x, int y, int z, int colour, int size) {
        int px = sx(x), py = sy(z);
        if (px < 0 || py < 0 || px >= mapWidth() || py >= height) return;
        WorldMap.pin(g, px, py, colour, size);
        pins.add(new Pin(px, py, label, detail, x, y, z));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Settings s = ElderHelper.settings;
        hits.clear();
        pins.clear();
        ElderHelper.map.draw(g, 0, 0, mapWidth(), height, centreX, centreZ, zoom);

        if (s.on("map.mines")) {
            for (Mines.Mine m : Mines.ALL) {
                addPin(g, m.label(), (m.unlocked() ? "" : "Needs " + m.needs() + ". ") + String.join(", ", m.blocks()),
                    m.x(), m.y(), m.z(), m.unlocked() ? 0x62E07A : 0x808894, 2);
                if (zoom >= 1.5) {
                    g.centeredText(font, m.prestigeMine() ? m.name() : m.need(), sx(m.x()), sy(m.z()) - 13, 0xFFFFFFFF);
                }
            }
        }
        List<Waypoints.Point> points = Waypoints.all();
        if (s.on("map.waypoints")) {
            for (Waypoints.Point p : points) {
                addPin(g, Text.title(p.name()), "Your waypoint", p.x(), p.y(), p.z(), p.colour(), 3);
                g.centeredText(font, Text.title(p.name()), sx(p.x()), sy(p.z()) + 6, 0xFF000000 | p.colour());
            }
        }
        if (minecraft.player != null) {
            WorldMap.arrow(g, sx(minecraft.player.getX()), sy(minecraft.player.getZ()), minecraft.player.getYRot());
        }

        button(g, "Mines", 4, 4, 50, s.on("map.mines"), () -> s.toggle("map.mines"));
        button(g, "Waypoints", 56, 4, 64, s.on("map.waypoints"), () -> s.toggle("map.waypoints"));
        button(g, "Beams", 122, 4, 44, s.on("waypoint.beams"), () -> s.toggle("waypoint.beams"));
        button(g, "Centre On Me", 168, 4, 80, false, this::centre);
        int mini = Theme.pick(s, "minimap.zoom", 1, 3);
        button(g, "Minimap: " + (Hud.Box.MINIMAP.on(s) ? "On" : "Off"), 4, 20, 80, Hud.Box.MINIMAP.on(s),
            () -> Hud.Box.MINIMAP.flip(s));
        button(g, "Zoom: " + new String[] {"Far", "Normal", "Close"}[mini], 86, 20, 80, false,
            () -> s.set("minimap.zoom", (mini + 1) % 3));
        button(g, "Website Map", 168, 20, 80, s.on("map.website"), () -> s.toggle("map.website"));
        button(g, "Update Map", 4, 36, 80, false, () -> ElderHelper.map.site.refresh());
        if (s.on("map.website") && !ElderHelper.map.site.status().isEmpty()) {
            g.text(font, Text.title(ElderHelper.map.site.status()), 90, 39, 0xFFFFF07A, true);
        }

        // side panel with the waypoint list
        int left = width - SIDE;
        g.fill(left, 0, width, height, 0xF014161E);
        g.fill(left, 0, left + 1, height, Theme.accent(s));
        g.text(font, Text.title("waypoints"), left + 6, 8, Theme.accent(s), true);
        button(g, "Add Where I Stand", left + 6, 44, SIDE - 12, false, () -> {
            var player = minecraft.player;
            if (player != null) {
                Waypoints.add(name.getValue(), player.getBlockX(), player.getBlockY(), player.getBlockZ());
                name.setValue("");
            }
        });
        int perPage = Math.max(1, (height - 110) / 30);
        int pages = Math.max(1, (points.size() + perPage - 1) / perPage);
        page = Math.floorMod(page, pages);
        for (int i = page * perPage; i < Math.min(points.size(), (page + 1) * perPage); i++) {
            Waypoints.Point p = points.get(i);
            int y = 64 + (i - page * perPage) * 30;
            g.text(font, font.plainSubstrByWidth(Text.title(p.name()), SIDE - 12), left + 6, y, 0xFF000000 | p.colour(), true);
            button(g, "Go", left + 6, y + 10, 30, false, () -> {
                ElderHelper.guide.goTo(p.name(), p.x(), p.y(), p.z());
                onClose();
            });
            button(g, "Show", left + 38, y + 10, 36, false, () -> {
                centreX = p.x();
                centreZ = p.z();
            });
            button(g, "Colour", left + 76, y + 10, 44, false, () -> Waypoints.nextColour(p));
            button(g, "X", left + 122, y + 10, 20, false, () -> Waypoints.remove(p));
        }
        if (pages > 1) {
            button(g, "Page " + (page + 1) + " Of " + pages, left + 6, height - 40, SIDE - 12, false, () -> page++);
        }
        g.text(font, Text.title("right-click map to add"), left + 6, height - 22, 0xFFA8ACB8, true);
        g.text(font, Text.title("terrain from minebounds.com"), left + 6, height - 11, 0xFFA8ACB8, true);

        // details of the pin under the mouse
        Pin over = pinAt(g.mouseX(), g.mouseY());
        if (over != null) {
            List<String> lines = new ArrayList<>();
            lines.add(over.name());
            lines.add(over.bx() + " " + over.by() + " " + over.bz());
            String line = "";
            for (String word : over.detail().split(" ")) {
                if (!line.isEmpty() && font.width(line + " " + word) > 160) {
                    lines.add(line);
                    line = word;
                } else line = line.isEmpty() ? word : line + " " + word;
            }
            lines.add(line);
            lines.add("Click to be guided");
            int w = 0;
            for (String l : lines) w = Math.max(w, font.width(Text.title(l)));
            int x = Math.max(0, Math.min(g.mouseX() + 10, mapWidth() - w - 10));
            int y = Math.max(0, Math.min(g.mouseY() + 10, height - lines.size() * 11 - 6));
            g.fill(x, y, x + w + 8, y + lines.size() * 11 + 5, 0xF00B0D12);
            g.outline(x, y, w + 8, lines.size() * 11 + 5, Theme.accent(s));
            for (int i = 0; i < lines.size(); i++) {
                g.text(font, Text.title(lines.get(i)), x + 4, y + 4 + i * 11, i == 0 ? Theme.accent(s) : 0xFFFFFFFF, true);
            }
        }
        super.extractRenderState(g);
    }

    private Pin pinAt(double x, double y) {
        Pin found = null;
        for (Pin p : pins) {
            if (Math.abs(p.x() - x) <= 4 && Math.abs(p.y() - y) <= 4) found = p;
        }
        return found;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        for (Hit h : List.copyOf(hits)) {
            if (event.x() >= h.x() && event.x() < h.x() + h.w() && event.y() >= h.y() && event.y() < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        if (event.x() >= mapWidth()) return super.mouseClicked(event, doubled);
        if (event.button() == 1) {
            var player = minecraft.player;
            if (player != null) {
                int x = (int) Math.floor(centreX + (event.x() - mapWidth() / 2.0) / zoom);
                int z = (int) Math.floor(centreZ + (event.y() - height / 2.0) / zoom);
                Waypoints.add(name.getValue(), x, player.getBlockY(), z);
                name.setValue("");
            }
            return true;
        }
        pressed = true;
        pressX = event.x();
        pressY = event.y();
        moved = 0;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!pressed) return super.mouseDragged(event, dragX, dragY);
        centreX -= (event.x() - pressX) / zoom;
        centreZ -= (event.y() - pressY) / zoom;
        moved += Math.abs(event.x() - pressX) + Math.abs(event.y() - pressY);
        pressX = event.x();
        pressY = event.y();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (pressed && moved < 4) {
            Pin p = pinAt(event.x(), event.y());
            if (p != null) {
                ElderHelper.guide.goTo(p.name(), p.bx(), p.by(), p.bz());
                onClose();
            }
        }
        pressed = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        if (mouseX >= mapWidth()) {
            page += scrollY < 0 ? 1 : -1;
            return true;
        }
        // keep the point under the mouse where it is
        double bx = centreX + (mouseX - mapWidth() / 2.0) / zoom, bz = centreZ + (mouseY - height / 2.0) / zoom;
        zoom = Math.max(0.25, Math.min(6, zoom * (scrollY > 0 ? 1.25 : 0.8)));
        centreX = bx - (mouseX - mapWidth() / 2.0) / zoom;
        centreZ = bz - (mouseY - height / 2.0) / zoom;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!(getFocused() instanceof EditBox) && ElderHelper.OPEN_MAP.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        ElderHelper.settings.save();
        ElderHelper.map.save();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
