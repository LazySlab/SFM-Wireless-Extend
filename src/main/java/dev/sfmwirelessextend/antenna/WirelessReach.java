package dev.sfmwirelessextend.antenna;

import ca.teamdman.sfm.common.block_network.CableNetwork;
import ca.teamdman.sfm.common.logging.TranslatableLogger;
import dev.sfmwirelessextend.territory.Territory;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Decides whether a cable network reaches a position wirelessly: some loaded antenna that belongs
 * to the network covers the position and the territory rule allows the antenna owner to touch it.
 */
public final class WirelessReach {
    public enum Verdict {
        REACHABLE,
        /** No antenna in the network covers the position (or the network has no antenna). */
        OUT_OF_RANGE,
        /** Covered, but the chunk is claimed by a team the antenna owner does not belong to. */
        TERRITORY_DENIED,
        /** The target chunk is not loaded; wireless access never loads chunks. */
        NOT_LOADED,
    }

    private WirelessReach() {
    }

    /** The verdict for {@code network}; ignores whether the position also touches a cable. */
    public static Verdict check(CableNetwork network, BlockPos target) {
        return check(network.getLevel(), network.getCablePositionsRaw()::contains, target);
    }

    /**
     * True when an antenna covers the position but it cannot be used right now: its chunk is not loaded
     * or lies in someone else's claim. False for positions the network touches by cable.
     */
    public static boolean coveredButUnavailable(CableNetwork network, BlockPos pos) {
        Verdict verdict = check(network, pos);
        return (verdict == Verdict.NOT_LOADED || verdict == Verdict.TERRITORY_DENIED) && !touchesByCable(network, pos);
    }

    /** Writes why a position was skipped to the manager's log; {@code REACHABLE} writes nothing. */
    public static void logRefusal(TranslatableLogger logger, Verdict verdict, BlockPos pos) {
        String key = switch (verdict) {
            case REACHABLE -> null;
            case TERRITORY_DENIED -> "log.sfm_wireless_extend.territory_denied";
            case NOT_LOADED -> "log.sfm_wireless_extend.not_loaded";
            case OUT_OF_RANGE -> "log.sfm_wireless_extend.out_of_range";
        };
        if (key != null) {
            logger.warn(new TranslatableContents(key, null, new Object[]{pos.toShortString()}));
        }
    }

    /**
     * @param inNetwork tests whether a packed antenna position belongs to the querying cable network
     */
    public static Verdict check(Level level, LongPredicate inNetwork, BlockPos target) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return Verdict.OUT_OF_RANGE;
        }
        boolean covered = false;
        BlockPos.MutableBlockPos antennaPos = new BlockPos.MutableBlockPos();
        for (LongIterator it = AntennaIndex.positions(level).iterator(); it.hasNext(); ) {
            long packed = it.nextLong();
            if (!inNetwork.test(packed)) {
                continue;
            }
            antennaPos.set(packed);
            if (!(level.getBlockEntity(antennaPos) instanceof WirelessAntennaBlockEntity antenna)) {
                continue;
            }
            AntennaTier tier = antenna.tier();
            if (!tier.coversDimension() && !withinCube(antennaPos, target, tier.range())) {
                continue;
            }
            if (!level.hasChunkAt(target)) {
                return Verdict.NOT_LOADED;
            }
            covered = true;
            if (Territory.allows(serverLevel, target, antenna.owner())) {
                return Verdict.REACHABLE;
            }
        }
        return covered ? Verdict.TERRITORY_DENIED : Verdict.OUT_OF_RANGE;
    }

    /**
     * SFM's native connection test without the wireless extension: the position is a member of the
     * network or touches one on any face.
     */
    public static boolean touchesByCable(CableNetwork network, BlockPos pos) {
        if (network.containsCablePosition(pos)) {
            return true;
        }
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            if (network.containsCablePosition(neighbour.setWithOffset(pos, direction))) {
                return true;
            }
        }
        return false;
    }

    /** True when every axis distance between the two positions is at most {@code range}. */
    public static boolean withinCube(BlockPos center, BlockPos target, int range) {
        return Math.abs((long) target.getX() - center.getX()) <= range
                && Math.abs((long) target.getY() - center.getY()) <= range
                && Math.abs((long) target.getZ() - center.getZ()) <= range;
    }
}
