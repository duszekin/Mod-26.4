package eldermod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Drag the boxes where you want them. Scroll over a box to resize it. */
final class HudEditor extends Screen {
    private final Map<Hud.Box, Hud.Area> areas = new EnumMap<>(Hud.Box.class);
    private Hud.Box dragging;
    private double grabX, grabY;

    HudEditor() {
        super(Component.literal("Move Screen Display"));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Settings s = ElderHelper.settings;
        areas.clear();
        for (Hud.Box box : Hud.Box.values()) {
            if (!box.on(s)) continue;
            List<String> lines = Hud.lines(box);
            if (lines.isEmpty()) lines = List.of(box.title);
            Hud.Area a = Hud.draw(g, box, lines);
            g.outline(a.x(), a.y(), a.w(), a.h(), Theme.accent(s));
            areas.put(box, a);
        }
        int middle = height / 2;
        g.centeredText(font, Text.title("drag a box to move it, scroll on it to resize"), width / 2, middle - 10, 0xFFFFFFFF);
        g.centeredText(font, Text.title("press Esc when you are done"), width / 2, middle + 4, 0xFFA8ACB8);
        if (areas.isEmpty()) {
            g.centeredText(font, Text.title("turn a box on in the Display tab first"), width / 2, middle + 18, 0xFFFFF07A);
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
        dragging = at(event.x(), event.y());
        if (dragging != null) {
            grabX = event.x() - areas.get(dragging).x();
            grabY = event.y() - areas.get(dragging).y();
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging == null) return super.mouseDragged(event, dragX, dragY);
        Hud.Area a = areas.get(dragging);
        if (a == null) return true;
        int freeX = Math.max(1, width - a.w()), freeY = Math.max(1, height - a.h());
        int x = (int) Math.round((event.x() - grabX) * 1000 / freeX);
        int y = (int) Math.round((event.y() - grabY) * 1000 / freeY);
        ElderHelper.settings.set("hud." + dragging.key + ".x", Math.max(0, Math.min(1000, x)));
        ElderHelper.settings.set("hud." + dragging.key + ".y", Math.max(0, Math.min(1000, y)));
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
        int next = box.scaleIndex(ElderHelper.settings) + (scrollY > 0 ? 1 : -1);
        ElderHelper.settings.set("hud." + box.key + ".scale", Math.max(0, Math.min(Hud.SCALES.length - 1, next)));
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
