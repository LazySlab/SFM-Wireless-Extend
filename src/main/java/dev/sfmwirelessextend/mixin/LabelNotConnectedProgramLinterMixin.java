package dev.sfmwirelessextend.mixin;

import ca.teamdman.sfm.common.block_network.CableNetwork;
import ca.teamdman.sfm.common.block_network.CableNetworkManager;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.program.linting.LabelNotConnectedProgramLinter;
import ca.teamdman.sfml.ast.Program;
import dev.sfmwirelessextend.antenna.WirelessReach;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * "Fix warnings" deletes the labels of positions that are not connected or hold no inventory. A
 * position an antenna covers but may not use right now (chunk not loaded, or someone else's claim)
 * cannot be judged, so its label stays. Both {@code removeIf} calls of {@code fixWarnings} are
 * wrapped: the second one would load the chunk (verified against SFM 4.29.0 and 4.34.0).
 */
@Mixin(value = LabelNotConnectedProgramLinter.class, remap = false)
public abstract class LabelNotConnectedProgramLinterMixin {
    /** Plain Mixin (Forge 1.20.1 does not bundle MixinExtras): a redirect also gets the method's own arguments. */
    @Redirect(method = "fixWarnings", at = @At(value = "INVOKE",
            target = "Lca/teamdman/sfm/common/label/LabelPositionHolder;removeIf(Ljava/util/function/BiPredicate;)Lca/teamdman/sfm/common/label/LabelPositionHolder;"))
    private LabelPositionHolder sfmWirelessExtend$keepCovered(LabelPositionHolder holder, BiPredicate<String, BlockPos> remove,
                                                              Program program, LabelPositionHolder labels,
                                                              ManagerBlockEntity manager, Level level, ItemStack disk) {
        CableNetwork network = CableNetworkManager.getOrRegisterNetworkFromManagerPosition(manager).orElse(null);
        if (network == null) {
            return holder.removeIf(remove);
        }
        return holder.removeIf((String label, BlockPos pos) ->
                !WirelessReach.coveredButUnavailable(network, pos) && remove.test(label, pos));
    }
}
