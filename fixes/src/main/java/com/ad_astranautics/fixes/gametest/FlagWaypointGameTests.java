package com.ad_astranautics.fixes.gametest;

import com.ad_astranautics.core.flag.FlagWaypointEntry;
import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import com.ad_astranautics.core.flag.FlagWaypointSavedData;
import com.ad_astranautics.core.flag.FlagWaypointView;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.sable.shipyard.SpaceBlockSpawner;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.fixes.adastra.flag.AdAstraFlagSupport;
import com.ad_astranautics.fixes.adastra.flag.FlagColorHelper;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import earth.terrarium.adastra.common.blockentities.flag.FlagBlockEntity;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import earth.terrarium.adastra.common.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;
import com.ad_astranautics.core.notice.AlphaNoticeInfo;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import net.minecraft.CrashReport;
import net.minecraft.ReportType;

@GameTestHolder("ad_astranautics")
@PrefixGameTestTemplate(false)
public final class FlagWaypointGameTests {

    private FlagWaypointGameTests() {}

    @GameTest(template = "empty", batch = "flag_waypoints", timeoutTicks = 200)
    public static void testFlagWaypointOnMovingShipAndShare(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        MinecraftServer server = overworld.getServer();
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        ServerLevel targetLevel = space != null ? space : overworld;
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(server);
        ServerLevel blockLevel = shipyard != null ? shipyard : targetLevel;

        var containerRaw = SubLevelContainer.getContainer(targetLevel);
        if (!(containerRaw instanceof ServerSubLevelContainer targetContainer)) {
            helper.fail("Target container missing");
            return;
        }

        ServerSubLevel ship = null;
        BlockPos upperPos = null;
        try {
            if (shipyard != null) {
                ship = SpaceBlockSpawner.spawnPhysicsBlock(
                        targetLevel,
                        new Vec3(-50_000.0, 120.0, 40_000.0),
                        Blocks.IRON_BLOCK.defaultBlockState()
                );
            } else {
                BlockPos anchor = helper.absolutePos(new BlockPos(5, 80, 5));
                targetLevel.setBlock(anchor, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                ship = SubLevelAssemblyHelper.assembleBlocks(
                        targetLevel, anchor, List.of(anchor),
                        new BoundingBox3i(
                                anchor.getX(), anchor.getY(), anchor.getZ(),
                                anchor.getX(), anchor.getY(), anchor.getZ()));
            }
            helper.assertTrue(ship != null, "Expected ship to spawn");

            BlockPos basePos = ship.getPlot().getCenterBlock();
            BlockPos lowerPos = basePos.above();
            upperPos = lowerPos.above();

            BlockState flagBase = ModBlocks.RED_FLAG.get().defaultBlockState()
                    .setValue(FlagBlock.HALF, DoubleBlockHalf.LOWER);
            BlockState flagTop = ModBlocks.RED_FLAG.get().defaultBlockState()
                    .setValue(FlagBlock.HALF, DoubleBlockHalf.UPPER);
            blockLevel.setBlock(lowerPos, flagBase, 3);
            blockLevel.setBlock(upperPos, flagTop, 3);
            ship.getPlot().updateBoundingBox();
            ShipyardManager.registerShip(ship);

            FakePlayer owner = FakePlayerFactory.get(targetLevel, new GameProfile(UUID.randomUUID(), "FlagOwner"));
            FakePlayer friend = FakePlayerFactory.get(targetLevel, new GameProfile(UUID.randomUUID(), "FlagFriend"));

            if (blockLevel.getBlockEntity(upperPos) instanceof FlagBlockEntity flagBe) {
                flagBe.setOwner(owner.getGameProfile());
            }

            Vector3d initialExpected = new Vector3d(
                    upperPos.getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                    upperPos.getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                    upperPos.getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z
            );
            ship.logicalPose().transformPosition(initialExpected);
            owner.setPos(initialExpected.x, initialExpected.y - 2.0, initialExpected.z);

            FlagWaypointManager.FlagBlockInfo info = AdAstraFlagSupport.inspect(blockLevel, upperPos);
            helper.assertTrue(info.validFlag(), "Expected red flag to be recognized as valid FlagBlock");
            helper.assertTrue(
                    info.colorRgb() == FlagColorHelper.resolveColorRgb("ad_astra:red_flag"),
                    "Expected red flag RGB color"
            );

            boolean saved = FlagWaypointManager.saveFromClient(
                    owner,
                    blockLevel.dimension(),
                    upperPos,
                    info.blockId(),
                    info.colorRgb(),
                    "Alpha Base",
                    -1,
                    true
            );
            helper.assertTrue(saved, "Owner should be able to save and share flag waypoint");

            FlagWaypointEntry entry = FlagWaypointSavedData.get(server).getByPos(blockLevel.dimension(), upperPos);
            helper.assertTrue(entry != null, "Expected saved FlagWaypointEntry");
            helper.assertTrue(FlagWaypointPresets.isInfinite(entry.getMaxDistance()), "Expected infinite distance");
            helper.assertTrue(entry.isInviteOpen(), "Expected inviteOpen after sharing");

            helper.assertTrue(
                    FlagWaypointManager.getVisibleWaypoints(owner).size() == 1,
                    "Owner should see 1 waypoint"
            );
            helper.assertTrue(
                    FlagWaypointManager.getVisibleWaypoints(friend).isEmpty(),
                    "Friend should not see waypoint before accepting invite"
            );

            boolean accepted = FlagWaypointManager.acceptInvite(friend, entry.getId());
            helper.assertTrue(accepted, "Friend should be able to accept open invite");
            List<FlagWaypointView> friendViews = FlagWaypointManager.getVisibleWaypoints(friend);
            helper.assertTrue(friendViews.size() == 1, "Friend should see 1 waypoint after accepting");
            helper.assertTrue(
                    friendViews.get(0).dim().equals(targetLevel.dimension()),
                    "Waypoint dimension should match ship gameplay dimension"
            );

            ship.logicalPose().position().add(120_000.0, 500.0, -90_000.0);
            ship.logicalPose().orientation().rotateY(Math.PI / 2.0);
            for (int i = 0; i < 10; i++) {
                FlagWaypointManager.tick(server);
            }

            Vector3d movedExpected = new Vector3d(
                    upperPos.getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                    upperPos.getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                    upperPos.getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z
            );
            ship.logicalPose().transformPosition(movedExpected);

            double err = Math.hypot(
                    entry.getWorldX() - movedExpected.x,
                    Math.hypot(entry.getWorldY() - movedExpected.y, entry.getWorldZ() - movedExpected.z)
            );
            helper.assertTrue(
                    err < 1e-3,
                    "Moved/rotated ship waypoint position did not match pose transform, err=" + err
            );

            blockLevel.removeBlock(upperPos, false);
            blockLevel.removeBlock(lowerPos, false);
            helper.assertTrue(
                    FlagWaypointSavedData.get(server).getByPos(blockLevel.dimension(), upperPos) == null,
                    "Breaking flag must remove FlagWaypointEntry"
            );
            helper.assertTrue(
                    FlagWaypointManager.getVisibleWaypoints(friend).isEmpty(),
                    "Friend must no longer see removed waypoint"
            );

            helper.succeed();
        } finally {
            if (upperPos != null) {
                FlagWaypointSavedData.get(server).removeByPos(blockLevel.dimension(), upperPos);
            }
            if (ship != null && !ship.isRemoved() && ship.getPlot() != null && ship.getPlot().plotPos != null) {
                var origin = targetContainer.getOrigin();
                targetContainer.removeSubLevel(
                        ship.getPlot().plotPos.x - origin.x,
                        ship.getPlot().plotPos.z - origin.y,
                        SubLevelRemovalReason.REMOVED
                );
            }
            targetContainer.processSubLevelRemovals();
        }
    }

    @GameTest(template = "empty", batch = "flag_waypoints", timeoutTicks = 40)
    public static void testCrashReportPrependAlphaWarning(GameTestHelper helper) {
        CrashReport realCrash = new CrashReport("Simulated Alpha Crash", new RuntimeException("boom"));
        String friendly = realCrash.getFriendlyReport(ReportType.CRASH);
        helper.assertTrue(
                friendly.startsWith("################################################################################")
                        && friendly.contains("AD ASTRANAUTICS - EARLY ALPHA CRASH NOTICE")
                        && friendly.contains(AlphaNoticeInfo.DISCORD_URL),
                "CrashReport must start with Ad Astranautics alpha notice banner"
        );

        CrashReport preloadCrash = new CrashReport("Don't panic!", new Throwable());
        String preloadFriendly = preloadCrash.getFriendlyReport(ReportType.CRASH);
        helper.assertTrue(
                !preloadFriendly.contains("AD ASTRANAUTICS - EARLY ALPHA CRASH NOTICE"),
                "Preload Don't panic crash must not trigger alpha notice banner"
        );
        helper.succeed();
    }
}
