package com.ad_astranautics.core.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import java.util.Set;

// пара с ServerPlayerTeleportShipFrameMixin, чтобы телепорт на корабль не ехал из-за рассинхрона поз
// клиент переводит координаты плота через свою позу и шлет подтверждение тоже в координатах плота
@Mixin(ClientPacketListener.class)
public abstract class ClientPlayerTeleportShipFrameMixin {

    @Shadow private ClientLevel level;

    @Unique private SubLevel ad_astranautics$teleportShip;

    @ModifyVariable(
            method = "handleMovePlayer",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
                    shift = At.Shift.AFTER),
            argsOnly = true
    )
    private ClientboundPlayerPositionPacket ad_astranautics$fromShipFrame(ClientboundPlayerPositionPacket packet) {
        this.ad_astranautics$teleportShip = null;
        Set<RelativeMovement> relative = packet.getRelativeArguments();
        if (this.level == null || relative.contains(RelativeMovement.X) || relative.contains(RelativeMovement.Y)
                || relative.contains(RelativeMovement.Z)) {
            return packet;
        }
        SubLevel ship = Sable.HELPER.getContaining(this.level, packet.getX(), packet.getZ());
        if (ship == null || ship.isRemoved()) return packet;

        Vec3 world = ship.logicalPose().transformPosition(new Vec3(packet.getX(), packet.getY(), packet.getZ()));
        this.ad_astranautics$teleportShip = ship;

        return new ClientboundPlayerPositionPacket(world.x, world.y, world.z, packet.getYRot(), packet.getXRot(),
                packet.getRelativeArguments(), packet.getId());
    }

    @WrapOperation(
            method = "handleMovePlayer",
            at = @At(value = "NEW", target = "(DDDFFZ)Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;")
    )
    private ServerboundMovePlayerPacket.PosRot ad_astranautics$confirmInShipFrame(double x, double y, double z, float yRot, float xRot,
                                                                                  boolean onGround,
                                                                                  Operation<ServerboundMovePlayerPacket.PosRot> original) {
        SubLevel ship = this.ad_astranautics$teleportShip;
        this.ad_astranautics$teleportShip = null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (ship == null || ship.isRemoved() || player == null) {
            return original.call(x, y, z, yRot, xRot, onGround);
        }
        ((EntityMovementExtension) player).sable$setTrackingSubLevel(ship);
        // если игрок уже сошел с корабля, подтверждаем в мировых координатах
        if (!ad_astranautics$isAboard(ship, player.getBoundingBox().getCenter())) {
            return original.call(x, y, z, yRot, xRot, onGround);
        }
        Vec3 local = ship.logicalPose().transformPositionInverse(new Vec3(x, y, z));
        return original.call(local.x, local.y, local.z, yRot, xRot, onGround);
    }

    @Unique
    private static boolean ad_astranautics$isAboard(SubLevel ship, Vec3 worldPoint) {
        LevelPlot plot = ship.getPlot();
        if (plot == null || plot.getBoundingBox() == null) return false;
        Vec3 local = ship.logicalPose().transformPositionInverse(worldPoint);
        return plot.getBoundingBox().toAABB().inflate(1.5).contains(local);
    }
}
