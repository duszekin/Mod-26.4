package eldermod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** The shapes the menu is built from: rounded cards, switches, bars and item icons. */
final class Ui {
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int colour) {
        if (w < 6 || h < 6) {
            g.fill(x, y, x + w, y + h, colour);
            return;
        }
        g.fill(x + 3, y, x + w - 3, y + 1, colour);
        g.fill(x + 1, y + 1, x + w - 1, y + 3, colour);
        g.fill(x, y + 3, x + w, y + h - 3, colour);
        g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, colour);
        g.fill(x + 3, y + h - 1, x + w - 3, y + h, colour);
    }

    static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double part, int colour) {
        round(g, x, y, w, h, 0x30FFFFFF);
        int full = (int) Math.round(w * Math.max(0, Math.min(1, part)));
        if (full > 0) round(g, x, y, Math.max(2, full), h, colour);
    }

    /** An on and off switch, 18 by 10. */
    static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, int accent) {
        round(g, x, y, 18, 10, on ? accent : 0xFF3A3D48);
        round(g, x + (on ? 9 : 1), y + 1, 8, 8, 0xFFFFFFFF);
    }

    /** The icon of a vanilla item, looked up by its id. */
    static ItemStack icon(String id) {
        return ICONS.computeIfAbsent(id, key -> new ItemStack(
            BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", key))));
    }

    /** The closest vanilla icon for a block named on the wiki. */
    static ItemStack block(String name) {
        return icon(switch (name) {
            case "Echo Sculk" -> "sculk";
            case "Blue Shimmer Crystal" -> "blue_stained_glass";
            case "Red Shimmer Crystal" -> "red_stained_glass";
            case "Yellow Shimmer Crystal" -> "yellow_stained_glass";
            case "Mutated Remnants" -> "crying_obsidian";
            case "Lapis Ore" -> "lapis_ore";
            default -> name.toLowerCase(Locale.ROOT).replace(' ', '_');
        });
    }

    static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        if (!stack.isEmpty()) g.item(stack, x, y);
    }
}
