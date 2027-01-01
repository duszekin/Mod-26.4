package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Treasure maps, followed by themselves. Maps with a long objective carry "done / needed" in their description.
 * The others only carry a percentage, so their total is measured while you mine.
 */
final class Treasure {
    /** Name and the range of blocks the wiki lists (before turbo upgrades). */
    static final String[][] KINDS = {
        {"Weathered", "750 to 1,750"},
        {"Standard", "1,750 to 4,250"},
        {"Luxury", "4,250 to 12,750"},
        {"Deadlands", "2,500 to 10,250"},
        {"Elder", "1,000 to 12,000"}
    };

    private final Settings settings;
    private BlockPos pos;
    private BlockState state;
    private int ticks;
    private long mined, joined;
    private final boolean[] holding = new boolean[5];
    private final long[] lastSeen = new long[5];
    private final TreasureMath.Estimate[] estimates = new TreasureMath.Estimate[5];
    /** Times of recently mined blocks, used to guess how long is left. */
    private final ArrayDeque<Long> recent = new ArrayDeque<>();

    Treasure(Settings settings) {
        this.settings = settings;
    }

    int selected() {
        return Math.floorMod(settings.number("treasure.selected", 0), KINDS.length);
    }

    private double decimal(String key, double fallback) {
        try {
            return Double.parseDouble(settings.get(key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    boolean holding(int kind) {
        return holding[kind];
    }

    /** Blocks the map asks for, or 0 while that is not known. */
    int need(int kind) {
        return settings.number("treasure." + kind + ".need", 0);
    }

    int done(int kind) {
        return settings.number("treasure." + kind + ".done", 0);
    }

    /** 0 to 1, as the server shows it. */
    double part(int kind) {
        return Math.max(0, Math.min(1, decimal("treasure." + kind + ".part", 0)));
    }

    int percent(int kind) {
        return (int) (part(kind) * 100 + 0.0001);
    }

    int left(int kind) {
        return Math.max(0, need(kind) - done(kind));
    }

    /** True if the block count comes straight from the server. */
    boolean exact(int kind) {
        return "true".equals(settings.get("treasure." + kind + ".exact", "false"));
    }

    boolean finished(int kind) {
        return part(kind) >= 0.999;
    }

    /** One line saying how far this map is. */
    String status(int kind) {
        if (!holding[kind]) return "No map of this kind on you";
        if (finished(kind)) return "Finished! Right-click it";
        if (need(kind) > 0) {
            return String.format(Locale.US, "%s%,d of %,d, %s%,d left", exact(kind) ? "" : "About ", done(kind), need(kind),
                exact(kind) ? "" : "about ", left(kind));
        }
        return "Measuring the total, keep mining";
    }

    private void forget(int kind) {
        for (String part : new String[] {"key", "need", "done", "part", "exact", "blocks", "progress"}) {
            settings.remove("treasure." + kind + "." + part);
        }
        estimates[kind] = null;
    }

    /** Remember the block being mined, before the game handles this tick's mining. */
    void beforeTick(Minecraft mc) {
        if (mc.level == null || !mc.options.keyAttack.isDown()) {
            pos = null;
            return;
        }
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState now = mc.level.getBlockState(hit.getBlockPos());
            if (!now.isAir()) {
                pos = hit.getBlockPos().immutable();
                state = now;
            }
        }
    }

    void afterTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            joined = 0;
            return;
        }
        if (joined == 0) joined = System.currentTimeMillis();
        if (pos != null && mc.level.getBlockState(pos).getBlock() != state.getBlock()) {
            pos = null;
            mined++;
            recent.add(System.currentTimeMillis());
            while (recent.size() > 200) recent.poll();
            ElderHelper.session.mined();
            ElderHelper.xp.mined();
        }
        if (++ticks % 10 == 0) scan(mc);
    }

    private static String plainName(ItemStack stack) {
        return ServerData.clean(stack.getHoverName().getString().replaceAll("[\\uE000-\\uF8FF]+", " "))
            .toLowerCase(Locale.ROOT);
    }

    private static CompoundTag data(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    private static int kindOf(ItemStack stack, CompoundTag data) {
        String id = data.getStringOr("treasure-id", "").toLowerCase(Locale.ROOT);
        String name = plainName(stack);
        if (id.isEmpty() && !name.contains("treasure map")) return -1;
        for (int kind = 0; kind < KINDS.length; kind++) {
            String wanted = KINDS[kind][0].toLowerCase(Locale.ROOT);
            if (id.contains(wanted) || name.contains(wanted)) return kind;
        }
        return -1;
    }

    /** How full the drawn bar is, which the server puts in its colour's red. */
    private static double bar(Component line) {
        FormattedText.StyledContentConsumer<Double> find = (Style style, String text) -> {
            if (style.getColor() == null || text.chars().noneMatch(c -> TreasureMath.BARS.indexOf(c) >= 0)) {
                return Optional.empty();
            }
            return Optional.of((style.getColor().getValue() >> 16 & 255) / 255.0);
        };
        return line.visit(find, -1.0, Style.EMPTY).orElse(-1.0);
    }

    private static TreasureMath.Reading read(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        List<String> lines = new ArrayList<>();
        double bar = -1;
        if (lore != null) {
            for (Component line : lore.lines()) {
                lines.add(line.getString());
                if (bar < 0) bar = bar(line);
            }
        }
        return TreasureMath.read(lines, bar, ServerData::clean);
    }

    /** Looks through the inventory for maps and takes what each one says. */
    private void scan(Minecraft mc) {
        var inventory = mc.player.getInventory();
        long now = System.currentTimeMillis();
        boolean[] seen = new boolean[KINDS.length];
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            CompoundTag data = data(stack);
            int kind = kindOf(stack, data);
            if (kind < 0 || seen[kind]) continue;
            seen[kind] = true;
            lastSeen[kind] = now;
            String key = data.getStringOr("treasure-uuid", "") + " " + data.getLongOr("treasure-started-at", 0);
            update(mc, kind, key, read(stack), !holding[kind]);
            holding[kind] = true;
        }
        for (int kind = 0; kind < KINDS.length; kind++) {
            // a map being dragged around is in no slot for a moment, and so is everything while changing server
            if (!seen[kind] && now - Math.max(lastSeen[kind], joined) > 15_000) {
                holding[kind] = false;
                if (settings.data.containsKey("treasure." + kind + ".key")) forget(kind);
            }
        }
    }

    private void update(Minecraft mc, int kind, String key, TreasureMath.Reading map, boolean appeared) {
        String at = "treasure." + kind + ".";
        boolean fresh = !key.equals(settings.get(at + "key", ""));
        if (fresh) {
            forget(kind);
            settings.set(at + "key", key);
        }
        if (fresh || appeared) {
            ElderHelper.say("Tracking your " + KINDS[kind][0] + " Treasure Map");
        }
        double before = part(kind);
        double part = map.part();
        // a finished map drops its numbers, and may drop the percentage with them
        if (map.need() == 0 && part < 0) {
            if (!exact(kind) || fresh) return;
            part = 1;
        }
        if (map.need() > 0) {
            settings.set(at + "exact", true);
            settings.set(at + "need", map.need());
            settings.set(at + "done", map.done());
        } else if (exact(kind) && part >= 0.995) {
            part = 1;
            settings.set(at + "done", need(kind));
        } else {
            settings.set(at + "exact", false);
            measure(kind, part);
        }
        if (part != before) settings.set(at + "part", part);
        if (part == before || fresh) return;

        settings.set("treasure.selected", kind);
        // only one map fills at a time, so the others must not be charged for these blocks
        for (int other = 0; other < KINDS.length; other++) {
            if (other != kind && estimates[other] != null) estimates[other].pause();
        }
        if (part >= 0.999 && before < 0.999) {
            ElderHelper.say(KINDS[kind][0] + " Treasure Map is finished. Right-click it");
            Sounds.ping(settings, "");
        } else if (settings.on("treasure.actionbar") && !ElderHelper.guide.active()) {
            mc.player.sendOverlayMessage(Component.literal(Text.title(KINDS[kind][0] + " map " + percent(kind) + "%"
                + (need(kind) > 0 ? ", " + (exact(kind) ? "" : "about ") + left(kind) + " blocks left" : ""))));
        }
    }

    /** For maps that only show a percentage. */
    private void measure(int kind, double part) {
        String at = "treasure." + kind + ".";
        TreasureMath.Estimate estimate = estimates[kind];
        if (estimate == null) {
            estimate = estimates[kind] = new TreasureMath.Estimate();
            estimate.blocks = decimal(at + "blocks", 0);
            estimate.progress = decimal(at + "progress", 0);
        }
        double had = estimate.progress;
        estimate.see(part, mined);
        if (estimate.progress != had) {
            settings.set(at + "blocks", estimate.blocks);
            settings.set(at + "progress", estimate.progress);
        }
        int total = estimate.total();
        if (total > 0) {
            settings.set(at + "need", total);
            settings.set(at + "done", (int) Math.round(part * total));
        }
    }

    private String timeLeft(int kind) {
        long now = System.currentTimeMillis();
        while (!recent.isEmpty() && now - recent.peek() > 60_000) recent.poll();
        // without a recent sample, assume the normal speed of one block every 0.6 seconds
        double perMinute = recent.size() >= 10
            ? recent.size() * 60_000.0 / Math.max(5_000, now - recent.peek()) : 100;
        int minutes = (int) Math.ceil(left(kind) / perMinute);
        return minutes >= 60 ? "about " + minutes / 60 + " h " + minutes % 60 + " min" : "about " + minutes + " min";
    }

    void toggleText() {
        settings.toggle("hud.treasure");
        if (settings.on("hud.treasure")) settings.set("hud.visible", true);
        ElderHelper.say("Treasure map text " + (settings.on("hud.treasure") ? "on" : "off"));
    }

    List<String> hudLines() {
        List<String> lines = new ArrayList<>();
        for (int kind = 0; kind < KINDS.length; kind++) {
            if (!holding[kind]) continue;
            String name = KINDS[kind][0] + " map: ";
            if (finished(kind)) lines.add(name + "finished! right-click it");
            else if (need(kind) == 0) lines.add(name + percent(kind) + "%, measuring");
            else lines.add(name + percent(kind) + "%, " + (exact(kind) ? "" : "~") + left(kind) + " left, " + timeLeft(kind));
        }
        return lines;
    }

    /** Saves the held item exactly as the server sends it, in case a map is not picked up. */
    void describeHeld(Minecraft mc) {
        if (mc.player == null) return;
        ItemStack stack = mc.player.getMainHandItem();
        StringBuilder out = new StringBuilder("Name: " + escape(stack.getHoverName().getString()) + "\n");
        out.append("Data: ").append(escape(data(stack).toString())).append('\n');
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) out.append(escape(line.getString())).append("  bar=").append(bar(line)).append('\n');
        }
        try {
            Files.writeString(Platform.configDir().resolve("minebounds-map-info.txt"), out);
            ElderHelper.say("Saved what this item says to config/minebounds-map-info.txt");
        } catch (IOException e) {
            ElderHelper.say("Could not save the file");
        }
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= 32 && c < 127) out.append(c);
            else out.append(String.format("\\u%04x", (int) c));
        }
        return out.toString();
    }
}
