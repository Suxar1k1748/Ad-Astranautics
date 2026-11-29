package com.ad_astranautics.core.physics;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;

public final class SpacePhysicsManager {

    private static final SpacePhysicsManager INSTANCE = new SpacePhysicsManager();

    private SpacePhysicsManager() {}

    public static SpacePhysicsManager getInstance() {
        return INSTANCE;
    }

    @Nullable
    private static PhysicsPipeline pipeline(@Nullable ServerSubLevel ssl) {
        if (ssl == null || ssl.isRemoved() || !(ssl.getLevel() instanceof ServerLevel level)) return null;
        ServerSubLevelContainer c = ServerSubLevelContainer.getContainer(level);
        return c != null ? c.physicsSystem().getPipeline() : null;
    }

    public void registerShip(ServerSubLevel ssl, @Nullable Vector3dc initialLinVel, @Nullable Vector3dc initialAngVel) {
        boolean lin = initialLinVel != null && initialLinVel.lengthSquared() > 0;
        boolean ang = initialAngVel != null && initialAngVel.lengthSquared() > 0;
        if (lin || ang) setVelocities(ssl, initialLinVel, initialAngVel);
    }

    // Sable умеет только прибавлять дельту скорости, поэтому задаем абсолютную через разницу с текущей
    public void setVelocities(ServerSubLevel ssl, @Nullable Vector3dc lin, @Nullable Vector3dc ang) {
        PhysicsPipeline p = pipeline(ssl);
        if (p == null) return;
        Vector3d dl = lin != null ? new Vector3d(lin).sub(p.getLinearVelocity(ssl, new Vector3d())) : new Vector3d();
        Vector3d da = ang != null ? new Vector3d(ang).sub(p.getAngularVelocity(ssl, new Vector3d())) : new Vector3d();
        p.addLinearAndAngularVelocity(ssl, dl, da);
        p.wakeUp(ssl);
        if (lin != null) ssl.latestLinearVelocity.set(lin);
        if (ang != null) ssl.latestAngularVelocity.set(ang);
        if (SpaceDiagnostics.ENABLED) {
            SpaceDiagnostics.recordMotionIntent(
                    ssl.getUniqueId(), "SpacePhysicsManager.java",
                    lin != null ? lin.length() : 0.0,
                    ang != null ? ang.length() : 0.0);
        }
    }

    public void teleportShip(ServerSubLevel ssl, @Nullable Vector3dc pos, @Nullable Quaterniondc rot) {
        PhysicsPipeline p = pipeline(ssl);
        if (p != null && pos != null && rot != null) p.teleport(ssl, pos, rot);
    }

    public void setTransform(ServerSubLevel ssl, @Nullable Vector3dc pos, @Nullable Quaterniondc rot) {
        teleportShip(ssl, pos, rot);
    }

    public void wakeUp(ServerSubLevel ssl) {
        PhysicsPipeline p = pipeline(ssl);
        if (p != null) p.wakeUp(ssl);
    }

    public Vector3d getLinearVelocity(ServerSubLevel ssl) {
        return getLinearVelocity(ssl, new Vector3d());
    }

    public Vector3d getAngularVelocity(ServerSubLevel ssl) {
        return getAngularVelocity(ssl, new Vector3d());
    }

    public Vector3d getLinearVelocity(ServerSubLevel ssl, Vector3d dest) {
        PhysicsPipeline p = pipeline(ssl);
        return p != null ? p.getLinearVelocity(ssl, dest) : dest.zero();
    }

    public Vector3d getAngularVelocity(ServerSubLevel ssl, Vector3d dest) {
        PhysicsPipeline p = pipeline(ssl);
        return p != null ? p.getAngularVelocity(ssl, dest) : dest.zero();
    }
}
