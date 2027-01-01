package dev.sfmwirelessextend.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.sfmwirelessextend.SfmWirelessExtend;
import dev.sfmwirelessextend.antenna.AntennaTier;
import dev.sfmwirelessextend.antenna.RangeDisplay;
import dev.sfmwirelessextend.antenna.WirelessAntennaBlock;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Draws the reach of the antennas in {@link RangeDisplay}: faint walls with a grid and bright edges. */
@Mod.EventBusSubscriber(modid = SfmWirelessExtend.MOD_ID, value = Dist.CLIENT)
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
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Set<BlockPos> shown = RangeDisplay.shown(level,
                pos -> level.isLoaded(pos) && !(level.getBlockState(pos).getBlock() instanceof WirelessAntennaBlock));
        if (shown.isEmpty()) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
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
                int color = tier == AntennaTier.BASIC ? BASIC_COLOR : ADVANCED_COLOR;
                draw(pose.last(), buffers, box.move(-camera.x, -camera.y, -camera.z), color);
            }
        }
        buffers.endBatch(Walls.TYPE);
        buffers.endBatch(RenderType.lines());
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RangeDisplay.clear();
    }

    private static void draw(PoseStack.Pose pose, MultiBufferSource buffers, AABB box, int color) {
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
                VertexConsumer walls = buffers.getBuffer(Walls.TYPE);
                corner(walls, pose, axis, plane, min[u], min[v], color);
                corner(walls, pose, axis, plane, max[u], min[v], color);
                corner(walls, pose, axis, plane, max[u], max[v], color);
                corner(walls, pose, axis, plane, min[u], max[v], color);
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
                    VertexConsumer lines = buffers.getBuffer(RenderType.lines());
                    for (int k = 0; k < cells; k++) {
                        end(lines, pose, axis, min[axis] + size * k / cells, atU, atV, argb);
                        end(lines, pose, axis, min[axis] + size * (k + 1) / cells, atU, atV, argb);
                    }
                }
            }
        }
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, int axis, double a, double u, double v, int color) {
        out.vertex(pose.pose(), along(0, axis, a, u, v), along(1, axis, a, u, v), along(2, axis, a, u, v))
                .color(WALL_ALPHA << 24 | color)
                .endVertex();
    }

    private static void end(VertexConsumer out, PoseStack.Pose pose, int axis, double a, double u, double v, int argb) {
        out.vertex(pose.pose(), along(0, axis, a, u, v), along(1, axis, a, u, v), along(2, axis, a, u, v))
                .color(argb)
                .normal(pose.normal(), axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0)
                .endVertex();
    }

    /** The {@code component} (0 = x) of the point whose coordinates on axes axis, axis+1, axis+2 are a, u, v. */
    private static float along(int component, int axis, double a, double u, double v) {
        return (float) (component == axis ? a : component == (axis + 1) % 3 ? u : v);
    }

    /** Translucent, seen from both sides, and not written to depth, so walls never hide each other. */
    private static final class Walls extends RenderStateShard {
        static final RenderType TYPE = RenderType.create("sfm_wireless_extend_range", DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));

        private Walls() {
            super("", () -> { }, () -> { });
        }
    }
}
