package com.ad_astranautics.content.client.ponder;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import earth.terrarium.adastra.common.registry.ModFluids;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

public final class SteelEnginePonderScenes {

    private SteelEnginePonderScenes() {}

    public static void steelEngine(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("steel_engine", "Using the Steel Engine");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();

        BlockPos enginePos = util.grid().at(2, 1, 1);
        BlockPos pumpPos = util.grid().at(2, 1, 2);
        BlockPos tankPos = util.grid().at(2, 1, 3);
        BlockPos receiverPos = util.grid().at(2, 2, 1);
        BlockPos cogPos = util.grid().at(2, 2, 2);
        BlockPos motorPos = util.grid().at(2, 2, 3);
        BlockPos transmitterPos = util.grid().at(0, 1, 3);
        BlockPos leverPos = util.grid().at(0, 1, 4);

        scene.idle(10);

        ElementLink<WorldSectionElement> engineAssembly =
                scene.world().showIndependentSection(util.select().position(enginePos), Direction.DOWN);
        scene.idle(10);
        scene.world().showSectionAndMerge(util.select().position(pumpPos), Direction.DOWN, engineAssembly);
        scene.world().setKineticSpeed(util.select().position(pumpPos), 0);
        scene.idle(10);
        scene.world().showSectionAndMerge(util.select().position(tankPos), Direction.DOWN, engineAssembly);
        scene.idle(10);

        scene.overlay().showText(65)
                .text("To operate, the Steel Engine must be supplied with Fuel or Cryo Fuel.")
                .pointAt(util.vector().blockSurface(tankPos, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(60);

        scene.world().showSectionAndMerge(util.select().position(cogPos), Direction.DOWN, engineAssembly);
        scene.idle(6);
        scene.world().showSectionAndMerge(util.select().position(motorPos), Direction.DOWN, engineAssembly);
        scene.idle(8);

        scene.world().setKineticSpeed(util.select().position(motorPos), 32);
        scene.world().setKineticSpeed(util.select().position(cogPos), 32);
        scene.world().setKineticSpeed(util.select().position(pumpPos), -32);

        scene.world().modifyBlockEntity(tankPos, FluidTankBlockEntity.class, tank ->
                tank.getTankInventory().fill(new FluidStack(ModFluids.CRYO_FUEL.get(), 8000), IFluidHandler.FluidAction.EXECUTE)
        );
        scene.world().modifyBlockEntity(enginePos, SteelEngineBlockEntity.class, engine ->
                engine.getTank().fill(new FluidStack(ModFluids.CRYO_FUEL.get(), SteelEngineBlockEntity.TANK_CAPACITY), IFluidHandler.FluidAction.EXECUTE)
        );

        scene.idle(60);

        scene.overlay().showText(75)
                .text("Apply any redstone signal to activate the engine. Thrust depends on signal strength.")
                .pointAt(util.vector().topOf(enginePos))
                .placeNearTarget()
                .attachKeyFrame();

        scene.world().showSectionAndMerge(util.select().position(receiverPos), Direction.DOWN, engineAssembly);
        scene.idle(5);
        scene.world().showSection(util.select().position(transmitterPos), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(leverPos), Direction.DOWN);
        scene.idle(45);

        scene.overlay().showControls(util.vector().topOf(leverPos), Pointing.DOWN, 25)
                .rightClick();
        scene.idle(8);

        scene.rotateCameraY(-65);
        scene.scaleSceneView(0.85f);
        setEnginePower(scene, enginePos, leverPos, transmitterPos, receiverPos, 5);
        scene.idle(35);

        setEnginePower(scene, enginePos, leverPos, transmitterPos, receiverPos, 15);
        scene.effects().indicateRedstone(enginePos);
        scene.overlay().showText(80)
                .text("Flame length and thrust scale with redstone strength and the speed limit on the front face.")
                .pointAt(util.vector().blockSurface(enginePos, Direction.SOUTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(30);

        scene.overlay().showControls(util.vector().blockSurface(enginePos, Direction.SOUTH), Pointing.RIGHT, 30)
                .scroll();
        scene.world().modifyBlockEntity(enginePos, SteelEngineBlockEntity.class, engine ->
                engine.setSpeedLimitBps(100)
        );
        scene.idle(28);
        scene.world().modifyBlockEntity(enginePos, SteelEngineBlockEntity.class, engine ->
                engine.setSpeedLimitBps(SteelEngineBlockEntity.UNLIMITED_SPEED_BPS)
        );
        scene.idle(25);

        scene.world().moveSection(engineAssembly, new Vec3(0, 0, 38), 22);
        scene.idle(25);
    }

    private static void setEnginePower(
            CreateSceneBuilder scene,
            BlockPos enginePos,
            BlockPos leverPos,
            BlockPos transmitterPos,
            BlockPos receiverPos,
            int power
    ) {
        scene.world().modifyBlockEntity(leverPos, ThrottleLeverBlockEntity.class, lever -> lever.setSignal(power));
        boolean powered = power > 0;
        scene.world().modifyBlock(transmitterPos, state ->
                state.hasProperty(RedstoneLinkBlock.POWERED) ? state.setValue(RedstoneLinkBlock.POWERED, powered) : state, false);
        scene.world().modifyBlock(receiverPos, state ->
                state.hasProperty(RedstoneLinkBlock.POWERED) ? state.setValue(RedstoneLinkBlock.POWERED, powered) : state, false);
        scene.world().modifyBlock(enginePos, state ->
                state.setValue(SteelEngineBlock.POWER, power).setValue(SteelEngineBlock.LIT, powered), false);
        scene.world().modifyBlockEntity(enginePos, SteelEngineBlockEntity.class, engine ->
                engine.setRunningState(powered));
    }
}
