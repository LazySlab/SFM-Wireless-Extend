package dev.sfmwirelessextend.client;

import dev.sfmwirelessextend.SfmWirelessExtend;
import dev.sfmwirelessextend.antenna.AntennaTier;
import dev.sfmwirelessextend.antenna.RangeDisplay;
import dev.sfmwirelessextend.antenna.WirelessAntennaBlock;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;

/** Draws the reach of the antennas in {@link RangeDisplay}: faint walls with a grid and bright edges. */
@EventBusSubscriber(modid = SfmWirelessExtend.MOD_ID, value = Dist.CLIENT)
public final class RangeDisplayRenderer {
    /** The antenna lamp colours; the advanced one is brighter than the lamp to stand out against sky and grass. */
    private static final int BASIC_COLOR = 0xFF4A4A;
    private static final int ADVANCED_COLOR = 0x40FFDC;
    private static final int WALL_ALPHA = 0x24;
    private static final int GRID_ALPHA = 0xA0;
    private static final int EDGE_ALPHA = 0xFF;
    /** Keeps the walls off the block faces they coincide with. */
    private static final double GAP = 0.02;

    private RangeDisplayRenderer() {
    }

    @SubscribeEvent
    static void onExtractLevel(ExtractLevelRenderStateEvent event) {
        ClientLevel level = event.getLevel();
        Set<BlockPos> shown = RangeDisplay.shown(level,
                pos -> level.isLoaded(pos) && !(level.getBlockState(pos).getBlock() instanceof WirelessAntennaBlock));
        for (BlockPos pos : shown) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof WirelessAntennaBlock)) {
                continue;
            }
            AntennaTier tier = state.getValue(WirelessAntennaBlock.TIER);
            if (tier.coversDimension()) {
                continue;
            }
            AABB box = RangeDisplay.box(pos, tier.range()).inflate(GAP);
            if (event.getFrustum().isVisible(box)) {
                draw(box, tier == AntennaTier.BASIC ? BASIC_COLOR : ADVANCED_COLOR);
            }
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RangeDisplay.clear();
    }

    private static void draw(AABB box, int color) {
        double[] min = {box.minX, box.minY, box.minZ};
        double[] max = {box.maxX, box.maxY, box.maxZ};
        // Every wall is split into the same number of cells, about 8 blocks each and at most 12 per side:
        // short segments also survive having one end behind the camera, which a single long line does not.
        double size = max[0] - min[0];
        int cells = (int) Math.min(12, Math.max(4, Math.round(size / 8)));
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;
            for (double plane : new double[]{min[axis], max[axis]}) {
                Gizmos.rect(at(axis, plane, min[u], min[v]), at(axis, plane, max[u], min[v]),
                        at(axis, plane, max[u], max[v]), at(axis, plane, min[u], max[v]),
                        GizmoStyle.fill(WALL_ALPHA << 24 | color));
            }
            // Lines running along this axis: the four edges and the grid of the walls around it.
            for (int i = 0; i <= cells; i++) {
                for (int j = 0; j <= cells; j++) {
                    boolean uEnd = i == 0 || i == cells;
                    boolean vEnd = j == 0 || j == cells;
                    if (!uEnd && !vEnd) {
                        continue;
                    }
                    double atU = min[u] + size * i / cells;
                    double atV = min[v] + size * j / cells;
                    int argb = (uEnd && vEnd ? EDGE_ALPHA : GRID_ALPHA) << 24 | color;
                    for (int k = 0; k < cells; k++) {
                        Gizmos.line(at(axis, min[axis] + size * k / cells, atU, atV),
                                at(axis, min[axis] + size * (k + 1) / cells, atU, atV), argb);
                    }
                }
            }
        }
    }

    /** The point whose coordinates on axes axis, axis+1, axis+2 are a, u, v. */
    private static Vec3 at(int axis, double a, double u, double v) {
        return switch (axis) {
            case 0 -> new Vec3(a, u, v);
            case 1 -> new Vec3(v, a, u);
            default -> new Vec3(u, v, a);
        };
    }
}
