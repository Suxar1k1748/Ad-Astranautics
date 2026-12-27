package com.ad_astranautics.core.sable.plot;

import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SpaceShipSavedData extends SavedData {

    private static final String DATA_NAME = "ad_astranautics_space_ships";

    public static class SpaceShipRecord {
        public final UUID uuid;
        public String name;
        public double posX, posY, posZ;
        public double rotX, rotY, rotZ, rotW;
        public double corX, corY, corZ;
        public double linVx, linVy, linVz;
        public double angVx, angVy, angVz;
        public int plotX, plotZ;
        public String orbitPlanet;
        public double orbitOffX, orbitOffY, orbitOffZ;
        public boolean orbitExplicit;

        public SpaceShipRecord(UUID uuid) {
            this.uuid = uuid;
            this.rotW = 1.0;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("uuid", this.uuid);
            if (this.name != null) tag.putString("name", this.name);
            tag.putDouble("posX", this.posX);
            tag.putDouble("posY", this.posY);
            tag.putDouble("posZ", this.posZ);
            tag.putDouble("rotX", this.rotX);
            tag.putDouble("rotY", this.rotY);
            tag.putDouble("rotZ", this.rotZ);
            tag.putDouble("rotW", this.rotW);
            tag.putDouble("corX", this.corX);
            tag.putDouble("corY", this.corY);
            tag.putDouble("corZ", this.corZ);
            tag.putDouble("linVx", this.linVx);
            tag.putDouble("linVy", this.linVy);
            tag.putDouble("linVz", this.linVz);
            tag.putDouble("angVx", this.angVx);
            tag.putDouble("angVy", this.angVy);
            tag.putDouble("angVz", this.angVz);
            tag.putInt("plotX", this.plotX);
            tag.putInt("plotZ", this.plotZ);
            if (this.orbitPlanet != null && !this.orbitPlanet.isEmpty()) {
                tag.putString("orbitPlanet", this.orbitPlanet);
                tag.putDouble("orbitOffX", this.orbitOffX);
                tag.putDouble("orbitOffY", this.orbitOffY);
                tag.putDouble("orbitOffZ", this.orbitOffZ);
                tag.putBoolean("orbitExplicit", this.orbitExplicit);
            }
            return tag;
        }

        public static SpaceShipRecord load(CompoundTag tag) {
            SpaceShipRecord rec = new SpaceShipRecord(tag.getUUID("uuid"));
            if (tag.contains("name")) rec.name = tag.getString("name");
            rec.posX = tag.getDouble("posX");
            rec.posY = tag.getDouble("posY");
            rec.posZ = tag.getDouble("posZ");
            rec.rotX = tag.getDouble("rotX");
            rec.rotY = tag.getDouble("rotY");
            rec.rotZ = tag.getDouble("rotZ");
            rec.rotW = tag.contains("rotW") ? tag.getDouble("rotW") : 1.0;
            rec.corX = tag.getDouble("corX");
            rec.corY = tag.getDouble("corY");
            rec.corZ = tag.getDouble("corZ");
            rec.linVx = tag.getDouble("linVx");
            rec.linVy = tag.getDouble("linVy");
            rec.linVz = tag.getDouble("linVz");
            rec.angVx = tag.getDouble("angVx");
            rec.angVy = tag.getDouble("angVy");
            rec.angVz = tag.getDouble("angVz");
            rec.plotX = tag.getInt("plotX");
            rec.plotZ = tag.getInt("plotZ");
            if (tag.contains("orbitPlanet")) {
                rec.orbitPlanet = tag.getString("orbitPlanet");
                rec.orbitOffX = tag.getDouble("orbitOffX");
                rec.orbitOffY = tag.getDouble("orbitOffY");
                rec.orbitOffZ = tag.getDouble("orbitOffZ");
                rec.orbitExplicit = tag.getBoolean("orbitExplicit");
            }
            return rec;
        }
    }

    private final Map<UUID, SpaceShipRecord> records = new ConcurrentHashMap<>();
    private final transient Set<UUID> persistentEnsured = ConcurrentHashMap.newKeySet();

    public SpaceShipSavedData() {}

    public static SpaceShipSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SpaceShipSavedData::new, SpaceShipSavedData::load, DataFixTypes.LEVEL),
                DATA_NAME
        );
    }

    public static SpaceShipSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        SpaceShipSavedData data = new SpaceShipSavedData();
        ListTag list = tag.getList("ships", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            SpaceShipRecord rec = SpaceShipRecord.load(list.getCompound(i));
            data.records.put(rec.uuid, rec);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (SpaceShipRecord rec : this.records.values()) {
            list.add(rec.save());
        }
        tag.put("ships", list);
        return tag;
    }

    public void syncFromSpaceLevel(ServerLevel spaceLevel) {
        if (spaceLevel == null || !SpaceUtil.isSpaceLevel(spaceLevel)) return;
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(spaceLevel);
        if (container == null) return;
        boolean changed = false;
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl != null && !ssl.isRemoved()) {
                // вешаем постоянный тикет на каждый плот в космосе, даже если его создал другой мод или команда
                if (this.persistentEnsured.add(ssl.getUniqueId())) {
                    SpaceSubLevelTickets.ensurePersistent(spaceLevel, ssl);
                }
                if (updateRecord(ssl)) {
                    changed = true;
                }
            }
        }
        if (changed) {
            this.setDirty();
        }
    }

    public boolean hasRecord(UUID shipId) {
        return shipId != null && this.records.containsKey(shipId);
    }

    @org.jetbrains.annotations.Nullable
    public SpaceShipRecord getRecord(@org.jetbrains.annotations.Nullable UUID shipId) {
        return shipId != null ? this.records.get(shipId) : null;
    }

    public int getRecordCount() {
        return this.records.size();
    }

    public void recordShip(ServerSubLevel ssl) {
        if (updateRecord(ssl)) {
            this.setDirty();
        }
    }

    private boolean updateRecord(ServerSubLevel ssl) {
        if (ssl == null || ssl.isRemoved()) return false;
        UUID id = ssl.getUniqueId();
        SpaceShipRecord rec = this.records.computeIfAbsent(id, SpaceShipRecord::new);

        rec.name = ssl.getName();
        Pose3dc pose = ssl.logicalPose();
        Vector3dc pos = pose.position();
        rec.posX = pos.x();
        rec.posY = pos.y();
        rec.posZ = pos.z();

        Quaterniondc rot = pose.orientation();
        rec.rotX = rot.x();
        rec.rotY = rot.y();
        rec.rotZ = rot.z();
        rec.rotW = rot.w();

        Vector3dc cor = pose.rotationPoint();
        rec.corX = cor.x();
        rec.corY = cor.y();
        rec.corZ = cor.z();

        ServerLevelPlot plot = ssl.getPlot();
        if (plot != null && plot.plotPos != null) {
            rec.plotX = plot.plotPos.x;
            rec.plotZ = plot.plotPos.z;
        }

        if (ssl.getLevel() != null && SpaceUtil.isSpaceLevel(ssl.getLevel())) {
            Vector3d linV = SpacePhysicsManager.getInstance().getLinearVelocity(ssl);
            Vector3d angV = SpacePhysicsManager.getInstance().getAngularVelocity(ssl);
            rec.linVx = linV.x;
            rec.linVy = linV.y;
            rec.linVz = linV.z;
            rec.angVx = angV.x;
            rec.angVy = angV.y;
            rec.angVz = angV.z;
        } else {
            RigidBodyHandle handle = RigidBodyHandle.of(ssl);
            if (handle != null) {
                Vector3d linV = handle.getLinearVelocity(new Vector3d());
                Vector3d angV = handle.getAngularVelocity(new Vector3d());
                rec.linVx = linV.x;
                rec.linVy = linV.y;
                rec.linVz = linV.z;
                rec.angVx = angV.x;
                rec.angVy = angV.y;
                rec.angVz = angV.z;
            }
        }
        OrbitalMechanics.OrbitLock lock = OrbitalMechanics.getLock(id);
        if (lock != null) {
            rec.orbitPlanet = lock.planetName();
            rec.orbitOffX = lock.offsetX();
            rec.orbitOffY = lock.offsetY();
            rec.orbitOffZ = lock.offsetZ();
            rec.orbitExplicit = lock.explicitStation();
        } else {
            rec.orbitPlanet = null;
        }
        return true;
    }

    public void removeShip(UUID uuid) {
        this.persistentEnsured.remove(uuid);
        if (this.records.remove(uuid) != null) {
            this.setDirty();
        }
    }

    public void restoreSpaceShips(MinecraftServer server, ServerLevel spaceLevel) {
        if (server == null || spaceLevel == null) return;
        ServerSubLevelContainer spaceContainer = ServerSubLevelContainer.getContainer(spaceLevel);
        if (spaceContainer == null) return;

        for (ServerSubLevel existing : spaceContainer.getAllSubLevels()) {
            if (existing == null || existing.isRemoved() || existing.getLevel() != spaceLevel) continue;
            SpaceSubLevelTickets.ensurePersistent(spaceLevel, existing);
            PlotLightingHelper.registerHoldersInChunkMap(spaceLevel, existing.getPlot());
            SpaceShipRecord rec = this.records.get(existing.getUniqueId());
            if (rec != null) {
                if (rec.orbitPlanet != null && !rec.orbitPlanet.isEmpty()) {
                    OrbitalMechanics.restoreLock(
                            existing.getUniqueId(),
                            rec.orbitPlanet,
                            rec.orbitOffX,
                            rec.orbitOffY,
                            rec.orbitOffZ,
                            rec.orbitExplicit
                    );
                }
                Vector3d curLin = SpacePhysicsManager.getInstance().getLinearVelocity(existing);
                Vector3d curAng = SpacePhysicsManager.getInstance().getAngularVelocity(existing);
                Vector3d savedLin = new Vector3d(rec.linVx, rec.linVy, rec.linVz);
                Vector3d savedAng = new Vector3d(rec.angVx, rec.angVy, rec.angVz);
                if (curLin.lengthSquared() <= 1.0e-6 && curAng.lengthSquared() <= 1.0e-6
                        && (savedLin.lengthSquared() > 1.0e-8 || savedAng.lengthSquared() > 1.0e-8)) {
                    SpacePhysicsManager.getInstance().registerShip(existing, savedLin, savedAng);
                }
            }
        }
    }
}
