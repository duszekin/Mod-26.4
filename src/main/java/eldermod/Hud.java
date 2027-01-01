package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** The small text on the game screen: treasure maps and the next step. */
final class Hud {
    static final String[] CORNERS = {"Top Right", "Top Left", "Bottom Right", "Bottom Left", "Top Middle"};
    private static final float[] SCALES = {0.75f, 1f, 1.25f};

    static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Settings s = ElderHelper.settings;
        if (mc.player == null) return;
        List<String> lines = new ArrayList<>();
        if (s.on("hud.treasure")) lines.addAll(ElderHelper.treasure.hudLines());
        if ("true".equals(s.get("hud.xp", "false"))) lines.addAll(ElderHelper.xp.lines());
        if ("true".equals(s.get("hud.music", "false"))) {
            String song = s.on("music.spotify") && ElderHelper.spotify.connected()
                ? ElderHelper.spotify.nowPlaying() : ElderHelper.music.nowPlaying();
            if (!song.isEmpty()) lines.add("Playing: " + song);
        }
        // the next step is off until the player switches it on
        if ("true".equals(s.get("hud.steps", "false"))) {
            var open = ElderHelper.steps.open();
            if (!open.isEmpty()) lines.add("Next: " + open.get(0).text());
        }
        if (lines.isEmpty()) return;

        Font font = mc.font;
        float scale = SCALES[Theme.pick(s, "hud.size", 0, SCALES.length)];
        int width = 0;
        List<String> shown = lines.stream().map(Text::title).toList();
        for (String line : shown) width = Math.max(width, font.width(line));
        int w = width + 8, h = shown.size() * 11 + 5;
        int corner = Theme.pick(s, "hud.corner", 0, CORNERS.length);
        int sw = (int) (g.guiWidth() / scale), sh = (int) (g.guiHeight() / scale);
        int x = corner == 0 || corner == 2 ? sw - w - 4 : corner == 4 ? (sw - w) / 2 : 4;
        int y = corner == 2 || corner == 3 ? sh - h - (int) (52 / scale) : 4;

        g.pose().pushMatrix();
        g.pose().scale(scale, scale);
        g.fill(x, y, x + w, y + h, Theme.background(s));
        g.fill(x, y, x + 2, y + h, Theme.accent(s));
        for (int i = 0; i < shown.size(); i++) g.text(font, shown.get(i), x + 5, y + 4 + i * 11, Theme.text(s), true);
        g.pose().popMatrix();
    }
}
