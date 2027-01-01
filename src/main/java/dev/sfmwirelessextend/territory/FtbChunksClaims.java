package dev.sfmwirelessextend.territory;

import dev.ftb.mods.ftbchunks.data.ClaimedChunk;
import dev.ftb.mods.ftbchunks.data.FTBChunksAPI;
import dev.ftb.mods.ftblibrary.math.ChunkDimPos;
import dev.ftb.mods.ftbteams.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.Team;
import dev.ftb.mods.ftbteams.data.TeamRank;
import dev.sfmwirelessextend.ServerConfig;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * FTB Chunks / FTB Teams adapter. Only loaded when FTB Chunks is installed (see {@link Territory}).
 * Server thread only: FTB's managers are plain hash maps.
 */
final class FtbChunksClaims implements Territory.ClaimLookup {
    private FtbChunksClaims() {
    }

    static Territory.ClaimLookup create() {
        return new FtbChunksClaims();
    }

    @Override
    public boolean allows(ServerLevel level, BlockPos target, @Nullable UUID owner) {
        // Managers exist only between server start and stop; deny claimed-chunk access until they do.
        if (!FTBChunksAPI.isManagerLoaded() || !FTBTeamsAPI.isManagerLoaded()) {
            return false;
        }
        ClaimedChunk chunk = FTBChunksAPI.getManager().getChunk(new ChunkDimPos(level, target));
        if (chunk == null) {
            return TerritoryDecision.allows(null, null, false, false);
        }
        Team claimTeam = chunk.getTeamData().getTeam();
        Team ownerTeam = owner == null ? null : FTBTeamsAPI.getPlayerTeam(owner);
        boolean ownerIsAlly = owner != null && claimTeam.getHighestRank(owner) == TeamRank.ALLY;
        return TerritoryDecision.allows(claimTeam.getId(), ownerTeam == null ? null : ownerTeam.getId(),
                ownerIsAlly, ServerConfig.ALLOW_ALLY_CLAIMS.get());
    }
}
