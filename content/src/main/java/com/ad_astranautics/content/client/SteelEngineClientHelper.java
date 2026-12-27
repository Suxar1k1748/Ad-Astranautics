package com.ad_astranautics.content.client;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.ad_astranautics.content.client.sound.SteelEngineClientSoundHelper;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.joml.Vector3d;

public class SteelEngineClientHelper {

    public static Vec3 getRenderWorldPosition(SteelEngineBlockEntity engine) {
        BlockPos worldPosition = engine.getBlockPos();
        if (worldPosition == null) return Vec3.ZERO;
        Vec3 localPos = worldPosition.getCenter();
        ClientSubLevel csl = Sable.HELPER.getContainingClient(worldPosition);
        if (csl != null) {
            Vector3d world = csl.renderPose().transformPosition(new Vector3d(localPos.x, localPos.y, localPos.z));
            return new Vec3(world.x, world.y, world.z);
        }
        return resolveFallbackWorldPos(engine, worldPosition, localPos);
    }

    public static Vec3 getRenderWorldPosition(SteelEngineBlockEntity engine, float partialTick) {
        BlockPos worldPosition = engine.getBlockPos();
        if (worldPosition == null) return Vec3.ZERO;
        Vec3 localPos = worldPosition.getCenter();
        ClientSubLevel csl = Sable.HELPER.getContainingClient(worldPosition);
        if (csl != null) {
            var pose = csl.renderPose(partialTick);
            if (pose != null) {
                Vector3d world = pose.transformPosition(new Vector3d(localPos.x, localPos.y, localPos.z));
                return new Vec3(world.x, world.y, world.z);
            }
        }
        return resolveFallbackWorldPos(engine, worldPosition, localPos);
    }

    private static Vec3 resolveFallbackWorldPos(SteelEngineBlockEntity engine, BlockPos worldPosition, Vec3 localPos) {
        Level level = engine.getLevel();
        var containing = Sable.HELPER.getContaining(engine);
        if (containing == null && level != null) {
            containing = Sable.HELPER.getContaining(level, worldPosition);
        }
        if (containing instanceof SubLevel sl) {
            Vector3d world = sl.logicalPose().transformPosition(new Vector3d(localPos.x, localPos.y, localPos.z));
            return new Vec3(world.x, world.y, world.z);
        }
        return localPos;
    }

    public static void onRemoved(SteelEngineBlockEntity engine) {
        SteelEngineClientSoundHelper.stopSound(engine);
        ClientEvents.CLIENT_ACTIVE_ENGINES.remove(engine);
    }

    private static void spawnClientParticle(Level particleLevel, ClientSubLevel csl, ParticleOptions type, double px, double py, double pz, double vx, double vy, double vz) {
        if (particleLevel == null) return;
        if (csl != null) {

            if (Sable.HELPER.getContainingClient(new Vec3(px, py, pz)) == csl) {
                particleLevel.addParticle(type, px, py, pz, vx, vy, vz);
                return;
            }

            Vector3d localPos = new Vector3d(px, py, pz);
            Vector3d curWorld = csl.logicalPose().transformPosition(localPos, new Vector3d());
            Vector3d prevWorld = csl.lastPose() != null
                    ? csl.lastPose().transformPosition(localPos, new Vector3d())
                    : curWorld;
            Vector3d wVel = csl.logicalPose().orientation().transform(new Vector3d(vx, vy, vz));
            wVel.add(curWorld.x - prevWorld.x, curWorld.y - prevWorld.y, curWorld.z - prevWorld.z);
            particleLevel.addParticle(type, curWorld.x, curWorld.y, curWorld.z, wVel.x, wVel.y, wVel.z);
        } else {
            particleLevel.addParticle(type, px, py, pz, vx, vy, vz);
        }
    }

    public static void clientTick(SteelEngineBlockEntity engine, int power, boolean hasFuel, boolean active) {
        Level level = engine.getLevel();
        if (level != null) {
            long gt = level.getGameTime();
            if (engine.lastClientTickGameTime == gt && engine.lastClientTickGameTime != -1) {
                return;
            }
            engine.lastClientTickGameTime = gt;
        }

        Direction facing = engine.getBlockState().getValue(SteelEngineBlock.FACING);
        Direction exhaustDir = facing.getOpposite();

        engine.prevFlameLength = engine.activeFlameLength;
        if (active) {
            engine.updateRaycast(power, exhaustDir);
            float targetLength = engine.clippedFlameLength;
            if (engine.activeFlameLength <= 0.05f) {
                engine.activeFlameLength = targetLength;
            } else {
                engine.activeFlameLength += (targetLength - engine.activeFlameLength) * 0.12f;
            }
        } else {
            engine.activeFlameLength += (0.0f - engine.activeFlameLength) * 0.20f;
            if (engine.activeFlameLength < 0.05f) {
                engine.activeFlameLength = 0.0f;
            }
            engine.hasImpact = false;
            engine.deflectedLength = 0.0f;
        }
        engine.setRunningState(active);
        engine.clientPower += (power - engine.clientPower) * 0.25f;

        if (active) {
            ClientEvents.CLIENT_ACTIVE_ENGINES.add(engine);
        } else {
            ClientEvents.CLIENT_ACTIVE_ENGINES.remove(engine);
        }
        SteelEngineClientSoundHelper.updateSound(engine, active);

        if (level == null) return;

        BlockPos worldPosition = engine.getBlockPos();
        Level particleLevel = level;
        ClientSubLevel csl = Sable.HELPER.getContainingClient(worldPosition);
        if (csl != null) {
            particleLevel = Minecraft.getInstance().level;
            if (particleLevel == null) return;
        }

        boolean isSpace = SpaceUtil.isSpaceLevel(particleLevel)
                || SpaceUtil.isSpaceLevel(level);
        boolean cryo = engine.isRunningCryoFuel();

        if (!isSpace && level.random.nextFloat() < (cryo ? 0.02f : 0.09f)) {
            double bx = worldPosition.getX() + 0.25 + level.random.nextDouble() * 0.5;
            double by = worldPosition.getY() + 0.25 + level.random.nextDouble() * 0.5;
            double bz = worldPosition.getZ() + 0.25 + level.random.nextDouble() * 0.5;
            spawnClientParticle(
                particleLevel, csl,
                ParticleTypes.SMOKE,
                bx, by, bz,
                (level.random.nextDouble() - 0.5) * 0.01,
                0.015 + level.random.nextDouble() * 0.01,
                (level.random.nextDouble() - 0.5) * 0.01
            );
        }

        double nx = worldPosition.getX() + 0.5 + exhaustDir.getStepX() * 0.52;
        double ny = worldPosition.getY() + 0.484 + exhaustDir.getStepY() * 0.52;
        double nz = worldPosition.getZ() + 0.5 + exhaustDir.getStepZ() * 0.52;

        if (!active) {

            if (!isSpace && level.random.nextFloat() < (cryo ? 0.01f : 0.04f)) {
                spawnClientParticle(
                    particleLevel, csl,
                    ParticleTypes.SMOKE,
                    nx, ny, nz,
                    exhaustDir.getStepX() * 0.02,
                    0.02,
                    exhaustDir.getStepZ() * 0.02
                );
            }
        } else {

            double dialScale = 0.30 + 0.70 * SteelEngineBlockEntity.getDialFraction(engine.getSpeedDialNotch());
            double speed = ((SteelEngineBlockEntity.SPEED_TABLE[power] / 200.0) * 0.6 + 0.1) * dialScale;

            int particleCount = cryo ? 1 : (1 + power / 6);
            float flameChance = cryo ? 0.10f : 0.42f;
            for (int i = 0; i < particleCount; i++) {
                if (level.random.nextFloat() < flameChance) {
                    double t = level.random.nextDouble() * 0.42;
                    double dist = t * engine.activeFlameLength;

                    double spread = 0.08 + t * 0.10;
                    double px = nx + exhaustDir.getStepX() * dist + (level.random.nextDouble() - 0.5) * spread;
                    double py = ny + exhaustDir.getStepY() * dist + (level.random.nextDouble() - 0.5) * spread;
                    double pz = nz + exhaustDir.getStepZ() * dist + (level.random.nextDouble() - 0.5) * spread;

                    double vel = speed * (1.6 + level.random.nextDouble() * 0.4);
                    double vx = exhaustDir.getStepX() * vel + (level.random.nextDouble() - 0.5) * 0.04;
                    double vy = exhaustDir.getStepY() * vel + (level.random.nextDouble() - 0.5) * 0.04;
                    double vz = exhaustDir.getStepZ() * vel + (level.random.nextDouble() - 0.5) * 0.04;

                    var flameParticle = cryo
                            ? ParticleTypes.SOUL_FIRE_FLAME
                            : (level.random.nextFloat() < 0.65f ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME);
                    spawnClientParticle(
                        particleLevel, csl,
                        flameParticle,
                        px, py, pz, vx, vy, vz
                    );
                }
            }

            if (!cryo && level.random.nextFloat() < 0.05f) {
                double dist = level.random.nextDouble() * 0.25 * engine.activeFlameLength;
                double px = nx + exhaustDir.getStepX() * dist + (level.random.nextDouble() - 0.5) * 0.12;
                double py = ny + exhaustDir.getStepY() * dist + (level.random.nextDouble() - 0.5) * 0.12;
                double pz = nz + exhaustDir.getStepZ() * dist + (level.random.nextDouble() - 0.5) * 0.12;
                double vel = speed * 1.6;
                spawnClientParticle(
                    particleLevel, csl,
                    ParticleTypes.LAVA, px, py, pz,
                    exhaustDir.getStepX() * vel,
                    exhaustDir.getStepY() * vel + 0.02,
                    exhaustDir.getStepZ() * vel
                );
            }

            if (!isSpace) {
                if (level.random.nextFloat() < (cryo ? 0.10f : 0.50f)) {
                    double angle = level.random.nextDouble() * Math.PI * 2.0;
                    double radius = 0.22 + level.random.nextDouble() * 0.13;

                    double ox = 0, oy = 0, oz = 0;
                    if (exhaustDir.getAxis() == Direction.Axis.Y) {
                        ox = Math.cos(angle) * radius; oz = Math.sin(angle) * radius;
                    } else if (exhaustDir.getAxis() == Direction.Axis.X) {
                        oy = Math.cos(angle) * radius; oz = Math.sin(angle) * radius;
                    } else {
                        ox = Math.cos(angle) * radius; oy = Math.sin(angle) * radius;
                    }

                    double dist = 0.02 + level.random.nextDouble() * 0.20;
                    double px = nx + exhaustDir.getStepX() * dist + ox;
                    double py = ny + exhaustDir.getStepY() * dist + oy;
                    double pz = nz + exhaustDir.getStepZ() * dist + oz;

                    double vel = speed * (1.2 + level.random.nextDouble() * 0.4);
                    double vx = exhaustDir.getStepX() * vel + ox * 0.03;
                    double vy = exhaustDir.getStepY() * vel + oy * 0.03;
                    double vz = exhaustDir.getStepZ() * vel + oz * 0.03;

                    var smokeType = (!cryo && level.random.nextFloat() < 0.45f) ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE;
                    spawnClientParticle(particleLevel, csl, smokeType, px, py, pz, vx, vy, vz);
                }

                if (engine.activeFlameLength > 1.0f && level.random.nextFloat() < (cryo ? 0.05f : 0.25f)) {
                    double maxT = engine.hasImpact ? 0.60 : 0.80;
                    double t = 0.20 + level.random.nextDouble() * (maxT - 0.20);
                    double dist = t * engine.activeFlameLength;
                    double angle = level.random.nextDouble() * Math.PI * 2.0;
                    double radius = 0.22 + level.random.nextDouble() * 0.14;

                    double ox = 0, oy = 0, oz = 0;
                    if (exhaustDir.getAxis() == Direction.Axis.Y) {
                        ox = Math.cos(angle) * radius; oz = Math.sin(angle) * radius;
                    } else if (exhaustDir.getAxis() == Direction.Axis.X) {
                        oy = Math.cos(angle) * radius; oz = Math.sin(angle) * radius;
                    } else {
                        ox = Math.cos(angle) * radius; oy = Math.sin(angle) * radius;
                    }

                    double px = nx + exhaustDir.getStepX() * dist + ox;
                    double py = ny + exhaustDir.getStepY() * dist + oy;
                    double pz = nz + exhaustDir.getStepZ() * dist + oz;

                    double vel = speed * (engine.hasImpact ? 0.45 : 0.80) + level.random.nextDouble() * 0.2;
                    double vx = exhaustDir.getStepX() * vel + ox * 0.02;
                    double vy = exhaustDir.getStepY() * vel + oy * 0.02;
                    double vz = exhaustDir.getStepZ() * vel + oz * 0.02;

                    var smokeType = (!cryo && level.random.nextFloat() < 0.40f) ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE;
                    spawnClientParticle(particleLevel, csl, smokeType, px, py, pz, vx, vy, vz);
                }

                if (!engine.hasImpact && engine.activeFlameLength > 0.8f && level.random.nextFloat() < (cryo ? 0.08f : 0.45f)) {
                    double endDist = engine.activeFlameLength * (0.86 + level.random.nextDouble() * 0.14);
                    double spread = 0.12 + level.random.nextDouble() * 0.16;
                    double px = nx + exhaustDir.getStepX() * endDist + (level.random.nextDouble() - 0.5) * spread;
                    double py = ny + exhaustDir.getStepY() * endDist + (level.random.nextDouble() - 0.5) * spread;
                    double pz = nz + exhaustDir.getStepZ() * endDist + (level.random.nextDouble() - 0.5) * spread;

                    double svx = exhaustDir.getStepX() * speed * 0.30 + (level.random.nextDouble() - 0.5) * 0.04;
                    double svy = exhaustDir.getStepY() * speed * 0.30 + (level.random.nextDouble() - 0.5) * 0.04;
                    double svz = exhaustDir.getStepZ() * speed * 0.30 + (level.random.nextDouble() - 0.5) * 0.04;

                    var smokeType = (!cryo && level.random.nextFloat() < 0.65f) ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE;
                    spawnClientParticle(particleLevel, csl, smokeType, px, py, pz, svx, svy, svz);
                } else if (!engine.hasImpact && level.random.nextFloat() < (cryo ? 0.03f : 0.15f)) {
                    double px = nx + exhaustDir.getStepX() * engine.activeFlameLength;
                    double py = ny + exhaustDir.getStepY() * engine.activeFlameLength;
                    double pz = nz + exhaustDir.getStepZ() * engine.activeFlameLength;
                    spawnClientParticle(
                        particleLevel, csl,
                        ParticleTypes.SMOKE, px, py, pz,
                        exhaustDir.getStepX() * 0.05,
                        exhaustDir.getStepY() * 0.05 + 0.02,
                        exhaustDir.getStepZ() * 0.05
                    );
                }
            }

            if (engine.hasImpact && engine.impactPoint != null && engine.impactNormal != null) {
                ClientSubLevel impactSubLevel = engine.hitInShipLocalSpace ? csl : null;
                double ox = engine.impactNormal.getStepX() * 0.10;
                double oy = engine.impactNormal.getStepY() * 0.10;
                double oz = engine.impactNormal.getStepZ() * 0.10;
                double px = engine.impactPoint.x + ox;
                double py = engine.impactPoint.y + oy;
                double pz = engine.impactPoint.z + oz;

                Vec3 exhaustVec = new Vec3(exhaustDir.getStepX(), exhaustDir.getStepY(), exhaustDir.getStepZ());
                if (csl != null && impactSubLevel == null) {
                    Vector3d worldEx = csl.logicalPose().orientation().transform(new Vector3d(exhaustVec.x, exhaustVec.y, exhaustVec.z));
                    exhaustVec = new Vec3(worldEx.x, worldEx.y, worldEx.z);
                }
                Vec3 norm = new Vec3(engine.impactNormal.getStepX(), engine.impactNormal.getStepY(), engine.impactNormal.getStepZ());

                Vec3 ricochet = exhaustVec.subtract(norm.scale(exhaustVec.dot(norm)));
                boolean hasRicochetDir = ricochet.lengthSqr() > 1e-4;
                Vec3 mainRicochetDir = hasRicochetDir ? ricochet.normalize() : null;

                int sparkCount = cryo
                        ? (level.random.nextFloat() < 0.14f ? 1 : 0)
                        : (level.random.nextFloat() < 0.55f ? (1 + power / 8) : 0);
                for (int k = 0; k < sparkCount; k++) {
                    Vec3 sparkDir;
                    if (mainRicochetDir != null && level.random.nextFloat() < 0.65f) {
                        sparkDir = mainRicochetDir.add(
                            (level.random.nextDouble() - 0.5) * 0.4,
                            (level.random.nextDouble() - 0.5) * 0.4,
                            (level.random.nextDouble() - 0.5) * 0.4
                        ).normalize();
                    } else {
                        double rx = (level.random.nextDouble() - 0.5);
                        double ry = (level.random.nextDouble() - 0.5);
                        double rz = (level.random.nextDouble() - 0.5);
                        Vec3 v = new Vec3(rx, ry, rz);
                        sparkDir = v.subtract(norm.scale(v.dot(norm)));
                        if (sparkDir.lengthSqr() > 1e-5) sparkDir = sparkDir.normalize();
                    }

                    double sparkSpeed = 0.15 + (power / 15.0) * 0.35;
                    var sparkParticle = cryo
                            ? ParticleTypes.SOUL_FIRE_FLAME
                            : (level.random.nextFloat() < 0.65f ? ParticleTypes.FLAME : ParticleTypes.LAVA);
                    spawnClientParticle(
                        particleLevel, impactSubLevel,
                        sparkParticle,
                        px, py, pz,
                        sparkDir.x * sparkSpeed + norm.x * 0.05,
                        sparkDir.y * sparkSpeed + norm.y * 0.05,
                        sparkDir.z * sparkSpeed + norm.z * 0.05
                    );
                }

                if (!isSpace) {
                    int splashSmokeCount = cryo
                            ? (level.random.nextFloat() < 0.12f ? 1 : 0)
                            : (level.random.nextFloat() < 0.60f ? (1 + power / 5) : 0);
                    for (int s = 0; s < splashSmokeCount; s++) {
                        Vec3 smokeDir;
                        if (mainRicochetDir != null && level.random.nextFloat() < 0.60f) {
                            smokeDir = mainRicochetDir.add(
                                (level.random.nextDouble() - 0.5) * 0.6,
                                (level.random.nextDouble() - 0.5) * 0.6,
                                (level.random.nextDouble() - 0.5) * 0.6
                            );
                            smokeDir = smokeDir.subtract(norm.scale(smokeDir.dot(norm)));
                            if (smokeDir.lengthSqr() > 1e-5) smokeDir = smokeDir.normalize();
                        } else {
                            double rx = (level.random.nextDouble() - 0.5);
                            double ry = (level.random.nextDouble() - 0.5);
                            double rz = (level.random.nextDouble() - 0.5);
                            Vec3 v = new Vec3(rx, ry, rz);
                            smokeDir = v.subtract(norm.scale(v.dot(norm)));
                            if (smokeDir.lengthSqr() > 1e-5) smokeDir = smokeDir.normalize();
                        }

                        double spreadSpeed = 0.12 + level.random.nextDouble() * 0.22;
                        double spawnOffset = 0.08 + level.random.nextDouble() * 0.18;
                        double spx = px + smokeDir.x * spawnOffset;
                        double spy = py + smokeDir.y * spawnOffset;
                        double spz = pz + smokeDir.z * spawnOffset;

                        double smVx = smokeDir.x * spreadSpeed + norm.x * 0.04;
                        double smVy = smokeDir.y * spreadSpeed + norm.y * 0.04 + (norm.y == 0 ? 0.02 : 0.0);
                        double smVz = smokeDir.z * spreadSpeed + norm.z * 0.04;

                        var smokeType = (!cryo && level.random.nextFloat() < 0.70f) ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE;
                        spawnClientParticle(particleLevel, impactSubLevel, smokeType, spx, spy, spz, smVx, smVy, smVz);
                    }
                }
            }
        }
    }
}
