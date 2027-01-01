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
        if (++ticks % 20 == 0) readMaps(mc);
        if (pos == null || mc.level.getBlockState(pos).getBlock() == state.getBlock()) return;
        pos = null;
        int kind = selected();
        if (!settings.on("treasure.count") || need(kind) == 0 || left(kind) == 0) return;
        // an Elder map only counts its own block
        String only = settings.get("treasure.block", "");
        if (kind == 4 && !only.isEmpty() && !only.equals(state.getBlock().getName().getString())) return;
        set(kind, need(kind), done(kind) + 1);
        if (left(kind) == 0) ElderHelper.say(KINDS[kind][0] + " map should be full. Right-click it.");
        if (settings.on("treasure.actionbar") && !ElderHelper.guide.active()) {
            mc.player.sendOverlayMessage(Component.literal(
                KINDS[kind][0] + " map " + percent(kind) + "%, " + left(kind) + " blocks left"));
        }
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
