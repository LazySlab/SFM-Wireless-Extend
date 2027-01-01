package dev.sfmwirelessextend.gametest;

import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.item.DiskItem;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.program.linting.ProgramLinter;
import ca.teamdman.sfm.common.registry.registration.SFMBlocks;
import ca.teamdman.sfm.common.registry.registration.SFMItems;
import dev.sfmwirelessextend.ServerConfig;
import dev.sfmwirelessextend.antenna.AntennaTier;
import dev.sfmwirelessextend.antenna.WirelessAntennaBlock;
import dev.sfmwirelessextend.registry.ModBlocks;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * End-to-end checks with a real SFM manager, disk program and chests. No cable anywhere: the
 * antenna sits next to the manager and is the only link to the chests. Default config ranges
 * (basic 16, advanced 48). FTB Chunks is absent here, so every chunk counts as unclaimed.
 */
public final class WirelessAntennaGameTests {
    private static final String FIELD = "empty_field"; // 24 x 4 x 5, all air
    private static final String PROGRAM = """
            NAME "wireless test"
            EVERY 20 TICKS DO
                INPUT FROM a
                OUTPUT TO b
            END
            """;
    private static final BlockPos MANAGER = new BlockPos(1, 1, 2);
    private static final BlockPos ANTENNA = new BlockPos(2, 1, 2);
    private static final BlockPos NEAR_A = new BlockPos(8, 1, 2);   // 6 blocks from the antenna
    private static final BlockPos NEAR_B = new BlockPos(12, 1, 2);  // 10 blocks
    private static final BlockPos FAR = new BlockPos(20, 1, 2);     // 18 blocks: beyond basic, within advanced

    private WirelessAntennaGameTests() {
    }

    public static void basicAntennaMovesItemsWithoutCable(GameTestHelper helper) {
        setUp(helper, AntennaTier.BASIC, NEAR_A, NEAR_B);
        fill(helper, NEAR_A, 10);
        helper.succeedWhen(() -> {
            helper.assertTrue(count(helper, NEAR_B) == 10, "b should hold all 10 items");
            helper.assertTrue(count(helper, NEAR_A) == 0, "a should be empty");
        });
    }

    /** Facing is cosmetic: a wall-mounted antenna joins the network like an upright one. */
    public static void sidewaysAntennaStillJoinsTheNetwork(GameTestHelper helper) {
        setUp(helper, AntennaTier.BASIC, NEAR_A, NEAR_B);
        helper.setBlock(ANTENNA, helper.getBlockState(ANTENNA).setValue(WirelessAntennaBlock.FACING, Direction.NORTH));
        fill(helper, NEAR_A, 10);
        helper.succeedWhen(() -> helper.assertTrue(count(helper, NEAR_B) == 10, "b should hold all 10 items"));
    }

    public static void basicAntennaDoesNotReachBeyondItsRange(GameTestHelper helper) {
        setUp(helper, AntennaTier.BASIC, FAR, NEAR_B);
        fill(helper, FAR, 10);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(count(helper, FAR) == 10, "far chest must be untouched");
            helper.assertTrue(count(helper, NEAR_B) == 0, "nothing may arrive in b");
            helper.succeed();
        });
    }

    public static void advancedAntennaReachesFarther(GameTestHelper helper) {
        setUp(helper, AntennaTier.ADVANCED, FAR, NEAR_B);
        fill(helper, FAR, 10);
        helper.succeedWhen(() -> helper.assertTrue(count(helper, NEAR_B) == 10, "b should hold all 10 items"));
    }

    /** Removing the antenna splits the network; SFM drops the wireless cache entries with the old network. */
    public static void removingTheAntennaCutsCachedAccess(GameTestHelper helper) {
        setUp(helper, AntennaTier.BASIC, NEAR_A, NEAR_B);
        fill(helper, NEAR_A, 10);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(count(helper, NEAR_B) == 10, "first transfer"))
                .thenExecute(() -> {
                    helper.setBlock(ANTENNA, Blocks.AIR);
                    fill(helper, NEAR_A, 5);
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertTrue(count(helper, NEAR_A) == 5, "a must keep its items once the antenna is gone");
                    helper.assertTrue(count(helper, NEAR_B) == 10, "b must not receive more");
                })
                .thenSucceed();
    }

    /**
     * The antenna stays but stops covering the chest (same situation as a claim changing hands).
     * SFM serves cached capabilities before its connection test, so this only passes because the
     * mixin re-checks wireless positions ahead of the cache. Own batch: it changes a server config
     * value that the other tests read.
     */
    public static void shrinkingTheRangeCutsCachedAccess(GameTestHelper helper) {
        int original = ServerConfig.BASIC_RANGE.getAsInt();
        setUp(helper, AntennaTier.BASIC, NEAR_A, NEAR_B);
        fill(helper, NEAR_A, 10);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(count(helper, NEAR_B) == 10, "first transfer"))
                .thenExecute(() -> {
                    ServerConfig.BASIC_RANGE.set(5); // a is 6 blocks away, b 10
                    fill(helper, NEAR_A, 5);
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    ServerConfig.BASIC_RANGE.set(original);
                    helper.assertTrue(count(helper, NEAR_A) == 5, "a must keep its items once out of range");
                    helper.assertTrue(count(helper, NEAR_B) == 10, "b must not receive more");
                })
                .thenSucceed();
    }

    /** A labelled position in a sleeping chunk is skipped without waking the chunk; the rest keeps running. */
    public static void unloadedTargetsAreNeverLoaded(GameTestHelper helper) {
        setUp(helper, AntennaTier.DIMENSIONAL, NEAR_A, NEAR_B);
        BlockPos asleep = helper.absolutePos(NEAR_A).east(3200);
        ChunkPos chunk = ChunkPos.containing(asleep);
        AtomicInteger loads = new AtomicInteger();
        Consumer<ChunkEvent.Load> listener = event -> {
            if (event.getLevel() == helper.getLevel() && event.getChunk().getPos().equals(chunk)) {
                loads.incrementAndGet();
            }
        };
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, listener);
        editLabels(helper, labels -> labels.add("a", asleep));
        fill(helper, NEAR_A, 10);
        helper.runAfterDelay(120, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            helper.assertTrue(count(helper, NEAR_B) == 10, "loaded chests must keep working");
            helper.assertTrue(loads.get() == 0, "the sleeping chunk was loaded " + loads.get() + " times");
            helper.succeed();
        });
    }

    /** "Fix warnings" may not delete labels an antenna covers just because their chunk is asleep. */
    public static void fixWarningsKeepsCoveredLabelsInUnloadedChunks(GameTestHelper helper) {
        setUp(helper, AntennaTier.DIMENSIONAL, NEAR_A, NEAR_B);
        BlockPos asleep = helper.absolutePos(NEAR_A).east(4800);
        BlockPos emptySpot = helper.absolutePos(NEAR_A).above();
        editLabels(helper, labels -> labels.add("a", asleep).add("a", emptySpot));
        helper.runAfterDelay(5, () -> {
            fixWarnings(helper);
            helper.assertTrue(labelled(helper, "a", asleep), "covered but not loaded: the label must stay");
            helper.assertTrue(labelled(helper, "a", helper.absolutePos(NEAR_A)), "the reachable chest keeps its label");
            helper.assertFalse(labelled(helper, "a", emptySpot), "loaded and empty: SFM still cleans it up");
            helper.assertFalse(helper.getLevel().hasChunkAt(asleep), "fixing may not load the chunk");
            helper.succeed();
        });
    }

    public static void fixWarningsStillRemovesUncoveredLabels(GameTestHelper helper) {
        setUp(helper, AntennaTier.BASIC, NEAR_A, NEAR_B);
        BlockPos asleep = helper.absolutePos(NEAR_A).east(6400);
        editLabels(helper, labels -> labels.add("a", asleep).add("a", helper.absolutePos(FAR)));
        helper.setBlock(FAR, Blocks.CHEST);
        helper.runAfterDelay(5, () -> {
            fixWarnings(helper);
            helper.assertFalse(labelled(helper, "a", asleep), "no antenna covers it: removed as in plain SFM");
            helper.assertFalse(labelled(helper, "a", helper.absolutePos(FAR)), "out of the basic range: removed");
            helper.assertTrue(labelled(helper, "a", helper.absolutePos(NEAR_A)), "the reachable chest keeps its label");
            helper.succeed();
        });
    }

    private static ManagerBlockEntity manager(GameTestHelper helper) {
        return helper.getBlockEntity(MANAGER, ManagerBlockEntity.class);
    }

    private static void editLabels(GameTestHelper helper, Consumer<LabelPositionHolder> edit) {
        ItemStack disk = manager(helper).getItem(0).copy();
        LabelPositionHolder labels = LabelPositionHolder.from(disk).toOwned();
        edit.accept(labels);
        labels.save(disk);
        manager(helper).setItem(0, disk);
    }

    private static boolean labelled(GameTestHelper helper, String label, BlockPos pos) {
        return LabelPositionHolder.from(manager(helper).getItem(0)).contains(label, pos);
    }

    /** Same call as the manager screen's button. */
    private static void fixWarnings(GameTestHelper helper) {
        ManagerBlockEntity manager = manager(helper);
        ProgramLinter.fixWarnings(manager, manager.getDisk(), manager.getProgram());
    }

    static void register(ModGameTests.Registrar registrar) {
        registrar.add("basicAntennaMovesItemsWithoutCable", WirelessAntennaGameTests::basicAntennaMovesItemsWithoutCable, 200, ModGameTests.Env.DEFAULT);
        registrar.add("sidewaysAntennaStillJoinsTheNetwork", WirelessAntennaGameTests::sidewaysAntennaStillJoinsTheNetwork, 200, ModGameTests.Env.DEFAULT);
        registrar.add("basicAntennaDoesNotReachBeyondItsRange", WirelessAntennaGameTests::basicAntennaDoesNotReachBeyondItsRange, 200, ModGameTests.Env.DEFAULT);
        registrar.add("advancedAntennaReachesFarther", WirelessAntennaGameTests::advancedAntennaReachesFarther, 200, ModGameTests.Env.DEFAULT);
        registrar.add("removingTheAntennaCutsCachedAccess", WirelessAntennaGameTests::removingTheAntennaCutsCachedAccess, 300, ModGameTests.Env.DEFAULT);
        registrar.add("shrinkingTheRangeCutsCachedAccess", WirelessAntennaGameTests::shrinkingTheRangeCutsCachedAccess, 300, ModGameTests.Env.CONFIG_RANGE);
        registrar.add("unloadedTargetsAreNeverLoaded", WirelessAntennaGameTests::unloadedTargetsAreNeverLoaded, 300, ModGameTests.Env.DEFAULT);
        registrar.add("fixWarningsKeepsCoveredLabelsInUnloadedChunks", WirelessAntennaGameTests::fixWarningsKeepsCoveredLabelsInUnloadedChunks, 200, ModGameTests.Env.DEFAULT);
        registrar.add("fixWarningsStillRemovesUncoveredLabels", WirelessAntennaGameTests::fixWarningsStillRemovesUncoveredLabels, 200, ModGameTests.Env.DEFAULT);
    }

    private static void setUp(GameTestHelper helper, AntennaTier tier, BlockPos a, BlockPos b) {
        helper.setBlock(MANAGER, SFMBlocks.MANAGER.get());
        helper.setBlock(ANTENNA, ModBlocks.WIRELESS_ANTENNA.get().defaultBlockState()
                .setValue(WirelessAntennaBlock.TIER, tier));
        helper.setBlock(a, Blocks.CHEST);
        helper.setBlock(b, Blocks.CHEST);

        ItemStack disk = new ItemStack(SFMItems.DISK.get());
        DiskItem.setProgram(disk, PROGRAM);
        LabelPositionHolder.from(disk)
                .add("a", helper.absolutePos(a))
                .add("b", helper.absolutePos(b))
                .save(disk);
        ManagerBlockEntity manager = helper.getBlockEntity(MANAGER, ManagerBlockEntity.class);
        manager.setItem(0, disk);
    }

    private static void fill(GameTestHelper helper, BlockPos chest, int amount) {
        helper.getBlockEntity(chest, ChestBlockEntity.class).setItem(0, new ItemStack(Items.COBBLESTONE, amount));
    }

    private static int count(GameTestHelper helper, BlockPos chest) {
        ChestBlockEntity entity = helper.getBlockEntity(chest, ChestBlockEntity.class);
        int total = 0;
        for (int slot = 0; slot < entity.getContainerSize(); slot++) {
            total += entity.getItem(slot).getCount();
        }
        return total;
    }
}
