package com.ad_astranautics.content.client.ponder;

import com.ad_astranautics.core.flag.FlagColorHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import earth.terrarium.adastra.common.blocks.properties.EightDirectionProperty;
import earth.terrarium.adastra.common.registry.ModBlocks;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.PonderOverlayElement;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.createmod.ponder.foundation.instruction.PonderInstruction;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class FlagPonderScenes {

    private static final String DEMO_WAYPOINT_NAME = "order 66";
    private static final int WHITE_FLAG_RGB = FlagColorHelper.resolveColorRgb("white_flag");
    private static final int GREEN_FLAG_RGB = FlagColorHelper.resolveColorRgb("green_flag");

    private FlagPonderScenes() {}

    public static void flagWaypoint(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("flag_waypoint", "Flag Waypoints");
        scene.configureBasePlate(0, 0, 3);
        scene.showBasePlate();

        BlockPos lowerPos = util.grid().at(1, 1, 1);
        BlockPos upperPos = util.grid().at(1, 2, 1);
        Vec3 centerOfMass = new Vec3(1.5, 1.85, 1.5);
        Vec3 waypointAnchor = new Vec3(1.5, 3.04, 1.5);

        FlagPhysicsState physicsState = new FlagPhysicsState();
        FlagWaypointOverlay overlay = new FlagWaypointOverlay(waypointAnchor, centerOfMass, physicsState);

        scene.idle(15);

        ElementLink<WorldSectionElement> flagSection = scene.world().showIndependentSection(
                util.select().fromTo(1, 1, 1, 1, 2, 1),
                Direction.DOWN
        );
        scene.world().configureCenterOfRotation(flagSection, centerOfMass);
        scene.addInstruction(s -> s.addElement(overlay));
        scene.idle(20);

        scene.overlay().showControls(util.vector().topOf(upperPos), Pointing.DOWN, 50)
                .rightClick();
        scene.overlay().showText(120)
                .text("Right-click a flag to open the waypoint settings, where you can set its name and distance.")
                .pointAt(util.vector().blockSurface(upperPos, Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(130);

        scene.addInstruction(s -> {
            overlay.active = true;
            overlay.colorRgb = WHITE_FLAG_RGB;
        });
        scene.overlay().showText(110)
                .text("The waypoint will appear above the flag, showing its name and distance to it.")
                .pointAt(new Vec3(1.5, 3.1, 1.5))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);

        scene.overlay().showText(120)
                .text("The waypoint color depends on the color of the flag.")
                .pointAt(util.vector().centerOf(upperPos))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(45);

        scene.world().destroyBlock(upperPos);
        scene.world().destroyBlock(lowerPos);
        BlockState greenBase = ModBlocks.GREEN_FLAG.get().defaultBlockState()
                .setValue(FlagBlock.FACING, EightDirectionProperty.Direction.SOUTH)
                .setValue(FlagBlock.WATERLOGGED, false);
        scene.world().setBlock(lowerPos, greenBase.setValue(FlagBlock.HALF, DoubleBlockHalf.LOWER), false);
        scene.world().setBlock(upperPos, greenBase.setValue(FlagBlock.HALF, DoubleBlockHalf.UPPER), false);
        scene.addInstruction(s -> overlay.colorRgb = GREEN_FLAG_RGB);
        scene.idle(85);

        scene.overlay().showText(125)
                .text("The waypoint will move even if the flag becomes physical.")
                .pointAt(util.vector().centerOf(upperPos))
                .placeNearTarget()
                .attachKeyFrame();
        scene.scaleSceneView(0.82f);
        scene.rotateCameraY(-25);
        scene.idle(55);

        scene.addInstruction(new SablePhysicsThrowInstruction(flagSection, centerOfMass, physicsState));
        scene.idle(80);
    }

    private static Vec3 rotateLocalPoint(Vec3 point, Vec3 pivot, double rx, double ry, double rz) {
        Vector3d local = new Vector3d(
                point.x - pivot.x,
                point.y - pivot.y,
                point.z - pivot.z
        );
        // повторяет порядок поворотов WorldSectionElementImpl.transformMS: X -> Y -> Z
        new Quaterniond()
                .rotateXYZ(Math.toRadians(rx), Math.toRadians(ry), Math.toRadians(rz))
                .transform(local);
        return new Vec3(
                pivot.x + local.x,
                pivot.y + local.y,
                pivot.z + local.z
        );
    }

    private static final class FlagPhysicsState {
        Vec3 prevOffset = Vec3.ZERO;
        Vec3 offset = Vec3.ZERO;
        Vec3 prevRot = Vec3.ZERO;
        Vec3 rot = Vec3.ZERO;

        void reset() {
            prevOffset = Vec3.ZERO;
            offset = Vec3.ZERO;
            prevRot = Vec3.ZERO;
            rot = Vec3.ZERO;
        }
    }

    private static final class SablePhysicsThrowInstruction extends PonderInstruction {

        private static final int TOTAL_TICKS = 68;
        private static final int SUBSTEPS = 4;
        private static final double DT = 1.0 / SUBSTEPS;

        private static final Vec3 INITIAL_VEL = new Vec3(0.115, 0.015, 0.022);
        private static final Vec3 INITIAL_ANG_VEL = new Vec3(0.9, 1.3, -3.6);
        private static final double GRAVITY = 0.026;
        private static final double TIP_TORQUE = 1.85;

        private static final double PLATFORM_Y = 1.0;
        private static final double PLATFORM_MIN = -0.02;
        private static final double PLATFORM_MAX = 3.02;

        private static final Vec3 BASE_LOCAL = new Vec3(1.5, 1.02, 1.5);
        private static final Vec3 TIP_LOCAL = new Vec3(1.5, 2.98, 1.5);

        private final ElementLink<WorldSectionElement> flagLink;
        private final Vec3 centerOfMass;
        private final FlagPhysicsState state;

        private int tick;
        private Vec3 vel = INITIAL_VEL;
        private Vec3 angVel = INITIAL_ANG_VEL;

        SablePhysicsThrowInstruction(
                ElementLink<WorldSectionElement> flagLink,
                Vec3 centerOfMass,
                FlagPhysicsState state
        ) {
            this.flagLink = flagLink;
            this.centerOfMass = centerOfMass;
            this.state = state;
        }

        @Override
        public boolean isComplete() {
            return tick >= TOTAL_TICKS;
        }

        @Override
        public void reset(PonderScene scene) {
            super.reset(scene);
            tick = 0;
            vel = INITIAL_VEL;
            angVel = INITIAL_ANG_VEL;
            state.reset();
            WorldSectionElement section = scene.resolve(flagLink);
            if (section != null) {
                section.setAnimatedOffset(Vec3.ZERO, true);
                section.setAnimatedRotation(Vec3.ZERO, true);
            }
        }

        @Override
        public void tick(PonderScene scene) {
            if (tick >= TOTAL_TICKS) {
                return;
            }
            tick++;

            state.prevOffset = state.offset;
            state.prevRot = state.rot;

            double airVelDecay = Math.pow(0.992, DT);
            double airAngDecay = Math.pow(0.994, DT);

            for (int step = 0; step < SUBSTEPS; step++) {
                vel = new Vec3(vel.x * airVelDecay, vel.y - GRAVITY * DT, vel.z * airVelDecay);
                state.offset = state.offset.add(vel.scale(DT));
                state.rot = state.rot.add(angVel.scale(DT));
                angVel = angVel.scale(airAngDecay);

                resolvePlatformContact(BASE_LOCAL);
                resolvePlatformContact(TIP_LOCAL);
            }

            WorldSectionElement section = scene.resolve(flagLink);
            if (section != null) {
                section.setAnimatedOffset(state.offset, false);
                section.setAnimatedRotation(state.rot, false);
            }
        }

        private void resolvePlatformContact(Vec3 localPoint) {
            Vec3 worldCom = centerOfMass.add(state.offset);
            Vec3 worldPoint = rotateLocalPoint(
                    localPoint,
                    centerOfMass,
                    state.rot.x,
                    state.rot.y,
                    state.rot.z
            ).add(state.offset);

            if (worldPoint.x < PLATFORM_MIN || worldPoint.x > PLATFORM_MAX
                    || worldPoint.z < PLATFORM_MIN || worldPoint.z > PLATFORM_MAX) {
                return;
            }
            if (worldPoint.y >= PLATFORM_Y) {
                return;
            }

            double penetration = PLATFORM_Y - worldPoint.y;
            if (penetration > 0.35) {
                // ниже кромки платформы — даём флагу падать мимо неё без отскока вверх
                return;
            }

            state.offset = state.offset.add(0, penetration, 0);
            if (vel.y < 0) {
                vel = new Vec3(vel.x * 0.96, 0, vel.z * 0.96);
            }

            // опрокидывающий момент вокруг края платформы
            Vec3 lever = worldCom.subtract(worldPoint);
            angVel = new Vec3(
                    angVel.x + lever.z * TIP_TORQUE * DT,
                    angVel.y,
                    angVel.z - lever.x * TIP_TORQUE * DT
            );
        }
    }

    private static final class FlagWaypointOverlay extends PonderElementBase implements PonderOverlayElement {

        private final Vec3 anchor;
        private final Vec3 centerOfRotation;
        private final FlagPhysicsState physicsState;

        boolean active = false;
        int colorRgb = WHITE_FLAG_RGB;

        FlagWaypointOverlay(Vec3 anchor, Vec3 centerOfRotation, FlagPhysicsState physicsState) {
            this.anchor = anchor;
            this.centerOfRotation = centerOfRotation;
            this.physicsState = physicsState;
            setVisible(true);
        }

        @Override
        public void reset(PonderScene scene) {
            super.reset(scene);
            active = false;
            colorRgb = WHITE_FLAG_RGB;
            physicsState.reset();
        }

        @Override
        public void render(PonderScene scene, PonderUI ui, GuiGraphics gg, float partialTicks) {
            if (!active) {
                return;
            }

            Vec3 offset = new Vec3(
                    Mth.lerp(partialTicks, physicsState.prevOffset.x, physicsState.offset.x),
                    Mth.lerp(partialTicks, physicsState.prevOffset.y, physicsState.offset.y),
                    Mth.lerp(partialTicks, physicsState.prevOffset.z, physicsState.offset.z)
            );
            double rx = Mth.lerp(partialTicks, physicsState.prevRot.x, physicsState.rot.x);
            double ry = Mth.lerp(partialTicks, physicsState.prevRot.y, physicsState.rot.y);
            double rz = Mth.lerp(partialTicks, physicsState.prevRot.z, physicsState.rot.z);

            Vec3 rotatedAnchor = rotateLocalPoint(anchor, centerOfRotation, rx, ry, rz);
            Vec3 worldPoint = rotatedAnchor.add(offset);

            Vec2 screen = scene.getTransform().sceneToScreen(worldPoint, partialTicks);
            if (!Float.isFinite(screen.x) || !Float.isFinite(screen.y)) {
                return;
            }

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            String title = DEMO_WAYPOINT_NAME;
            String distText = (12 + Math.round(offset.length() * 2.0)) + " m";

            int titleWidth = font.width(title);
            int distWidth = font.width(distText);
            int innerW = Math.max(titleWidth + 8, distWidth);
            int boxW = innerW + 8;
            int boxH = 20;

            int left = -boxW / 2;
            int top = -boxH - 4;
            int right = left + boxW;
            int bottom = top + boxH;

            int rgb = colorRgb & 0xFFFFFF;
            int bgColor = 0x9C101218;
            int borderColor = 0xCC000000 | rgb;
            int accentColor = 0xFF000000 | rgb;

            PoseStack pose = gg.pose();
            pose.pushPose();
            pose.translate(screen.x, screen.y, 400.0f);
            pose.scale(0.8f, 0.8f, 1.0f);

            gg.fill(left, top, right, bottom, bgColor);
            gg.fill(left, top, right, top + 1, borderColor);
            gg.fill(left, bottom - 1, right, bottom, borderColor);
            gg.fill(left, top + 1, left + 1, bottom - 1, borderColor);
            gg.fill(right - 1, top + 1, right, bottom - 1, borderColor);

            int titleRowWidth = 6 + titleWidth;
            int titleStartX = left + (boxW - titleRowWidth) / 2;
            gg.fill(titleStartX, top + 4, titleStartX + 4, top + 8, accentColor);
            gg.drawString(font, title, titleStartX + 6, top + 2, 0xFFF5F5F5, true);

            int distX = left + (boxW - distWidth) / 2;
            gg.drawString(font, distText, distX, top + 11, 0xFFB8C4D4, true);

            pose.popPose();
        }
    }
}
