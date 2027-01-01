package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Sparkles on Mutated Remnants that are already in plain sight, so they are easy to pick out.
 * Every find is checked with a line of sight from your eyes: nothing behind a wall is ever marked.
 */
final class Remnants {
    private static final int REACH = 14;
    private final List<BlockPos> seen = new ArrayList<>();
    private int ticks;

    static String target() {
        return ElderHelper.settings.get("remnant.block", "");
    }

    /** Remembers the block under the crosshair as the one to look for. */
    static void learn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            ElderHelper.settings.set("remnant.block", mc.level.getBlockState(hit.getBlockPos()).toString());
            ElderHelper.say("Saved. Remnants in sight will sparkle");
        } else {
            ElderHelper.say("Look at a Mutated Remnant first, then type !remnant");
        }
    }

    int count() {
        return seen.size();
    }

    String nearest() {
        var player = Minecraft.getInstance().player;
        if (player == null || seen.isEmpty()) return "";
        double best = Double.MAX_VALUE;
        for (BlockPos p : seen) best = Math.min(best, Math.sqrt(player.distanceToSqr(Vec3.atCenterOf(p))));
        return (int) best + " blocks";
    }

    void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || target().isEmpty() || !ElderHelper.settings.on("remnant.show")) {
            seen.clear();
            return;
        }
        ticks++;
        if (ticks % 10 == 0) scan(mc);
        if (ticks % 4 != 0) return;
        for (BlockPos p : seen) {
            for (int corner = 0; corner < 8; corner++) {
                mc.level.addParticle(new DustParticleOptions(Theme.rainbow(corner * 0.1), 0.8f),
                    p.getX() + (corner & 1) * 1.05 - 0.025, p.getY() + (corner >> 1 & 1) * 1.05 - 0.025,
                    p.getZ() + (corner >> 2 & 1) * 1.05 - 0.025, 0, 0, 0);
            }
        }
    }

    private void scan(Minecraft mc) {
        seen.clear();
        String wanted = target();
        Vec3 eye = mc.player.getEyePosition();
        BlockPos centre = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -REACH; x <= REACH && seen.size() < 12; x++) {
            for (int y = -REACH; y <= REACH; y++) {
                for (int z = -REACH; z <= REACH; z++) {
                    pos.setWithOffset(centre, x, y, z);
                    var state = mc.level.getBlockState(pos);
                    if (state.isAir() || !state.toString().equals(wanted)) continue;
                    if (inSight(mc, eye, pos)) seen.add(pos.immutable());
                }
            }
        }
    }

    /** True only if a straight line from your eyes reaches one of the block's faces first. */
    private static boolean inSight(Minecraft mc, Vec3 eye, BlockPos pos) {
        Vec3 middle = Vec3.atCenterOf(pos);
        for (int face = 0; face < 6; face++) {
            double d = face % 2 == 0 ? -0.49 : 0.49;
            Vec3 point = middle.add(face / 2 == 0 ? d : 0, face / 2 == 1 ? d : 0, face / 2 == 2 ? d : 0);
            BlockHitResult hit = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                mc.player));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return true;
        }
        return false;
    }
}
