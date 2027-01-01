package eldermod.mixin;

import eldermod.ElderHelper;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

/** Reads the boss bar titles after the server changes them. The pickaxe rank can be shown there. */
@Mixin(BossHealthOverlay.class)
public abstract class BossBarMixin {
    @Shadow @Final private Map<UUID, LerpingBossEvent> events;

    @Inject(method = "update", at = @At("TAIL"))
    private void elderhelper$read(ClientboundBossEventPacket packet, CallbackInfo info) {
        events.forEach((id, event) -> ElderHelper.bossBar(id.toString(), event.getName().getString()));
    }
}
