package dev.sfmwirelessextend.mixin;

import ca.teamdman.sfm.common.block_network.CableNetwork;
import ca.teamdman.sfm.common.program.ProgramContext;
import ca.teamdman.sfm.common.resourcetype.ResourceType;
import ca.teamdman.sfml.ast.SideQualifier;
import dev.sfmwirelessextend.antenna.WirelessReach;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SFM reads the block state of every labelled position before its connection test, which loads the
 * chunk on the server thread. Positions that no cable touches are skipped here while their chunk is
 * not loaded, so wireless access never loads chunks (verified against SFM 4.29.0 and 4.34.0).
 */
@Mixin(value = ResourceType.class, remap = false)
public abstract class ResourceTypeMixin<STACK, ITEM, CAP> {
    @Inject(method = "forEachDirectionalCapability", at = @At("HEAD"), cancellable = true)
    private void sfmWirelessExtend$skipUnloaded(ProgramContext context, SideQualifier sides, BlockPos pos,
                                                BiConsumer<Direction, CAP> consumer, CallbackInfo ci) {
        if (context.getLevel().hasChunkAt(pos)) {
            return;
        }
        CableNetwork network = context.getNetwork();
        if (WirelessReach.touchesByCable(network, pos)) {
            return;
        }
        WirelessReach.logRefusal(context.getLogger(), WirelessReach.check(network, pos), pos);
        ci.cancel();
    }
}
