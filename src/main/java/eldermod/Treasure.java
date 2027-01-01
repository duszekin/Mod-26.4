package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Progress of each treasure map: percentage done and blocks left. */
final class Treasure {
    /** Name and the range of blocks the wiki lists (before turbo upgrades). */
    static final String[][] KINDS = {
        {"Weathered", "750 to 1,750"},
        {"Standard", "1,750 to 4,250"},
        {"Luxury", "4,250 to 12,750"},
        {"Deadlands", "2,500 to 10,250"},
        {"Elder", "1,000 to 12,000"}
    };
    private static final Pattern PROGRESS = Pattern.compile("([0-9][0-9,]*)\\s*/\\s*([0-9][0-9,]*)");

    private final Settings settings;
    private BlockPos pos;
    private BlockState state;
    private int ticks;
    private final boolean[] holding = new boolean[5];
    private final long[] lastSeen = new long[5];
    /** Times of recently counted blocks, used to guess how long is left. */
    private final ArrayDeque<Long> recent = new ArrayDeque<>();

    Treasure(Settings settings) {
        this.settings = settings;
    }

    int selected() {
        return Math.floorMod(settings.number("treasure.selected", 0), KINDS.length);
    }

    int need(int kind) {
        return settings.number("treasure." + kind + ".need", 0);
    }

    int done(int kind) {
        return settings.number("treasure." + kind + ".done", 0);
    }

    void set(int kind, int need, int done) {
        settings.set("treasure." + kind + ".need", Math.max(0, need));
        settings.set("treasure." + kind + ".done", Math.max(0, done));
    }

    int percent(int kind) {
        int need = need(kind);
        return need == 0 ? 0 : (int) Math.min(100, done(kind) * 100L / need);
    }

    int left(int kind) {
        return Math.max(0, need(kind) - done(kind));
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
        if (mc.player == null || mc.level == null) return;
        if (++ticks % 20 == 0) {
            findMaps(mc);
            readMaps(mc);
        }
        if (pos == null || mc.level.getBlockState(pos).getBlock() == state.getBlock()) return;
        pos = null;
        ElderHelper.session.mined();
        ElderHelper.xp.mined();
        if (!settings.on("treasure.count")) return;
        String block = state.getBlock().getName().getString();
        int kind = counting(mc, block);
        if (kind < 0 || need(kind) == 0 || left(kind) == 0) return;
        set(kind, need(kind), done(kind) + 1);
        recent.add(System.currentTimeMillis());
        if (left(kind) == 0) ElderHelper.say(KINDS[kind][0] + " Treasure Map is finished. Right-click it.");
        if (settings.on("treasure.actionbar") && !ElderHelper.guide.active()) {
            mc.player.sendOverlayMessage(Component.literal(Text.title(
                KINDS[kind][0] + " map " + percent(kind) + "%, " + left(kind) + " blocks left")));
        }
    }

    private static int kindOf(ItemStack stack) {
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (!name.contains("treasure map")) return -1;
        for (int kind = 0; kind < KINDS.length; kind++) {
            if (name.contains(KINDS[kind][0].toLowerCase(Locale.ROOT))) return kind;
        }
        return -1;
    }

    private boolean fits(int kind, String block) {
        if (need(kind) == 0 || left(kind) == 0) return false;
        String only = settings.get("treasure.block", "");
        return kind != 4 || only.isEmpty() || only.equals(block);
    }

    /** The server fills the first unfinished map, hotbar first, then from the top left. */
    private int counting(Minecraft mc, String block) {
        var inventory = mc.player.getInventory();
        boolean any = false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            int kind = kindOf(inventory.getItem(i));
            if (kind < 0) continue;
            any = true;
            // a Deadlands map only counts there, so it has to be selected by hand
            if (kind == 3 && selected() != 3) continue;
            if (fits(kind, block)) return kind;
        }
        int kind = selected();
        return !any && fits(kind, block) ? kind : -1;
    }

    private void findMaps(Minecraft mc) {
        var inventory = mc.player.getInventory();
        boolean[] now = new boolean[KINDS.length];
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            int kind = kindOf(inventory.getItem(i));
            if (kind >= 0) now[kind] = true;
        }
        long time = System.currentTimeMillis();
        for (int kind = 0; kind < KINDS.length; kind++) {
            if (now[kind]) {
                if (!holding[kind]) ElderHelper.say("You have a " + KINDS[kind][0] + " Treasure Map. Press B, Treasure to set its blocks.");
                lastSeen[kind] = time;
                holding[kind] = true;
            } else if (holding[kind] && time - lastSeen[kind] > 30_000) {
                holding[kind] = false;
                // an opened map: forget its numbers so the next one starts fresh
                if (need(kind) > 0 && left(kind) == 0) set(kind, 0, 0);
            }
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
        if (settings.on("hud.treasure") && hudLines().isEmpty()) {
            ElderHelper.say("No map found. Type !map and your block number, for example !map 3500");
        }
    }

    /** !map shows or hides the text; !map <needed> [mined] sets the numbers without the menu. */
    void command(Minecraft mc, String arg) {
        if (arg.isEmpty()) {
            toggleText();
            return;
        }
        String[] p = arg.replace(",", "").split("\\s+");
        try {
            int need = Integer.parseInt(p[0]);
            int kind = mc.player == null ? -1 : kindOf(mc.player.getMainHandItem());
            for (int k = 0; kind < 0 && k < KINDS.length; k++) if (holding[k]) kind = k;
            if (kind < 0) kind = selected();
            set(kind, need, p.length > 1 ? Integer.parseInt(p[1]) : done(kind));
            settings.set("treasure.selected", kind);
            settings.set("hud.treasure", true);
            ElderHelper.say(KINDS[kind][0] + " map: " + percent(kind) + "%, " + left(kind) + " blocks left");
        } catch (NumberFormatException e) {
            ElderHelper.say("Use: !map 3500 or !map 3500 1200");
        }
    }

    List<String> hudLines() {
        List<String> lines = new ArrayList<>();
        for (int kind = 0; kind < KINDS.length; kind++) {
            if (!holding[kind] && !(need(kind) > 0 && left(kind) > 0)) continue;
            String name = KINDS[kind][0] + " map: ";
            if (need(kind) == 0) lines.add(name + "set blocks in menu (B)");
            else if (left(kind) == 0) lines.add(name + "finished! right-click it");
            else lines.add(name + percent(kind) + "%, " + left(kind) + " left, " + timeLeft(kind));
        }
        return lines;
    }

    /** Prints the held item's name and description, to check what the server puts on a map. */
    void describeHeld(Minecraft mc) {
        if (mc.player == null) return;
        ItemStack stack = mc.player.getMainHandItem();
        ElderHelper.say("Item: " + stack.getHoverName().getString());
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) ElderHelper.say("It has no description");
        else for (Component line : lore.lines()) ElderHelper.say(line.getString());
    }

    /** If a map's description contains "done / needed", trust that over our own count. */
    boolean readMaps(Minecraft mc) {
        if (mc.player == null) return false;
        boolean found = false;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (!name.contains("treasure map")) continue;
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            for (int kind = 0; kind < KINDS.length; kind++) {
                if (!name.contains(KINDS[kind][0].toLowerCase(Locale.ROOT))) continue;
                for (Component line : lore.lines()) {
                    Matcher m = PROGRESS.matcher(line.getString());
                    if (!m.find()) continue;
                    try {
                        int done = Integer.parseInt(m.group(1).replace(",", ""));
                        int need = Integer.parseInt(m.group(2).replace(",", ""));
                        if (need >= 100 && done <= need) {
                            set(kind, need, done);
                            found = true;
                        }
                    } catch (NumberFormatException e) {
                        // not a block count
                    }
                }
            }
        }
        return found;
    }
}
