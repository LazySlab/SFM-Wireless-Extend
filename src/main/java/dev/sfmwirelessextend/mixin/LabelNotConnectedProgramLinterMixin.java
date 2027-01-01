package dev.sfmwirelessextend.mixin;

import ca.teamdman.sfm.common.block_network.CableNetwork;
import ca.teamdman.sfm.common.block_network.CableNetworkManager;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.program.linting.LabelNotConnectedProgramLinter;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sfmwirelessextend.antenna.WirelessReach;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * "Fix warnings" deletes the labels of positions that are not connected or hold no inventory. A
 * position an antenna covers but may not use right now (chunk not loaded, or someone else's claim)
 * cannot be judged, so its label stays. Both {@code removeIf} calls of {@code fixWarnings} are
 * wrapped: the second one would load the chunk (verified against SFM 4.29.0 and 4.34.0).
 */
@Mixin(value = LabelNotConnectedProgramLinter.class, remap = false)
public abstract class LabelNotConnectedProgramLinterMixin {
    @ModifyArg(method = "fixWarnings", at = @At(value = "INVOKE",
            target = "Lca/teamdman/sfm/common/label/LabelPositionHolder;removeIf(Ljava/util/function/BiPredicate;)Lca/teamdman/sfm/common/label/LabelPositionHolder;"))
    private BiPredicate<String, BlockPos> sfmWirelessExtend$keepCovered(BiPredicate<String, BlockPos> remove,
                                                                        @Local(argsOnly = true) ManagerBlockEntity manager) {
        CableNetwork network = CableNetworkManager.getOrRegisterNetworkFromManagerPosition(manager).orElse(null);
        if (network == null) {
            return remove;
        }
        return (label, pos) -> !WirelessReach.coveredButUnavailable(network, pos) && remove.test(label, pos);
    }
}
