package dev.sfmwirelessextend.antenna;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class RangeDisplayTest {
    /** The drawn box and the reach test must agree on every block around the boundary. */
    @Test
    void boxContainsExactlyTheReachableBlocks() {
        BlockPos antenna = new BlockPos(-7, 64, 120);
        for (int range : new int[]{1, 16, 48}) {
            AABB box = RangeDisplay.box(antenna, range);
            for (int d = -range - 2; d <= range + 2; d++) {
                for (BlockPos pos : new BlockPos[]{antenna.offset(d, 0, 0), antenna.offset(0, d, 0), antenna.offset(range, -range, d)}) {
                    assertEquals(WirelessReach.withinCube(antenna, pos, range), box.contains(net.minecraft.world.phys.Vec3.atCenterOf(pos)),
                            pos + " at range " + range);
                }
            }
        }
    }
}
