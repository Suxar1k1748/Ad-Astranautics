pub mod algo;
mod boxes;
mod buoyancy;
mod collider;
mod config;
mod contraptions;
mod dispatcher;
mod event_handler;
mod groups;
mod hooks;
mod joints;
mod rope;
pub mod scene;
mod voxel_collider;

use jni::objects::{JClass, JDoubleArray, JIntArray};
use jni::sys::{jboolean, jdouble, jint, jlong};
use jni::{JNIEnv, JavaVM};
use rapier3d::glamx::DVec3;
use rapier3d::math::Rot3 as Quat;
use std::collections::HashMap;
use std::io::ErrorKind::BrokenPipe;
use std::io::{self, Write};
use std::sync::{Arc, OnceLock, RwLock};

use fern::colors::{Color, ColoredLevelConfig};
use log::{info, warn};

use crate::buoyancy::compute_buoyancy;
use crate::collider::{LevelCollider, update_collider_aabb};
use crate::dispatcher::SableDispatcher;
use crate::event_handler::SableEventHandler;
use crate::glamx::IVec3;
use crate::groups::LEVEL_GROUP;
use crate::joints::SableJointSet;
use crate::rope::RopeMap;
use crate::scene::{
    ChunkAccess, ChunkMap, SableManifoldInfoMap, SableSceneData, SimulationSceneData,
    pack_section_pos,
};
use crate::voxel_collider::VoxelColliderMap;
use hooks::SablePhysicsHooks;
use marten::Real;
use marten::level::VoxelPhysicsState::Interior;
use marten::level::{
    ALL_VOXEL_PHYSICS_STATES, BlockState, CHUNK_SHIFT, ChunkSection, OCTREE_CHUNK_SHIFT,
    OCTREE_CHUNK_SIZE, OctreeChunkSection, VoxelPhysicsState,
};
use marten::octree::SubLevelOctree;
use rapier3d::parry::query::{DefaultQueryDispatcher, QueryDispatcher};
use rapier3d::prelude::*;
use scene::{LevelColliderID, PhysicsScene, ReportedCollisionBuffer};

#[derive(Debug)]
pub struct ActiveLevelColliderInfo {
    pub collider: ColliderHandle,
    pub static_mount: Option<RigidBodyHandle>,
    pub fake_velocities: Option<RigidBodyVelocity<Real>>,
    pub local_bounds_min: Option<IVec3>,
    pub local_bounds_max: Option<IVec3>,
    pub center_of_mass: Option<DVec3>,
    pub octree: Option<SubLevelOctree>,
    pub chunk_map: Option<ChunkMap>,
}

impl ChunkAccess for ActiveLevelColliderInfo {
    fn get_chunk_mut(&mut self, x: i32, y: i32, z: i32) -> Option<&mut ChunkSection> {
        self.chunk_map
            .as_mut()
            .unwrap()
            .get_mut(&pack_section_pos(x, y, z))
    }

    fn get_chunk(&self, x: i32, y: i32, z: i32) -> Option<&ChunkSection> {
        self.chunk_map
            .as_ref()
            .unwrap()
            .get(&pack_section_pos(x, y, z))
    }
}

impl ActiveLevelColliderInfo {

    #[must_use]
    pub fn new(collider: ColliderHandle) -> Self {
        Self {
            collider,
            static_mount: None,
            fake_velocities: None,
            chunk_map: None,
            local_bounds_min: None,
            local_bounds_max: None,
            center_of_mass: None,
            octree: None,
        }
    }

    pub fn has_own_chunks(&self) -> bool {
        self.chunk_map.is_some()
    }

    pub fn set_local_bounds(
        &mut self,
        min: IVec3,
        max: IVec3,
        level_chunks: &ChunkMap,
        collider_map: &VoxelColliderMap,
    ) {
        if min.x > max.x || min.y > max.y || min.z > max.z {
            self.local_bounds_min = None;
            self.local_bounds_max = None;
            self.octree = None;
            return;
        }
        if Some(min) != self.local_bounds_min || Some(max) != self.local_bounds_max {
            self.local_bounds_min = Some(min);
            self.local_bounds_max = Some(max);

            let max_axis = (max - min).max_element().max(0) as u32 + 1;
            let smallest_pow_2_above = max_axis.next_power_of_two();

            let chunk_min = min >> CHUNK_SHIFT;
            let chunk_max = max >> CHUNK_SHIFT;

            self.octree = Some(SubLevelOctree::new(
                smallest_pow_2_above.trailing_zeros() as i32
            ));

            let has_own_chunks = self.has_own_chunks();

            for cx in chunk_min.x..=chunk_max.x {
                for cy in chunk_min.y..=chunk_max.y {
                    for cz in chunk_min.z..=chunk_max.z {
                        let chunk = if has_own_chunks {
                            self.chunk_map
                                .as_ref()
                                .unwrap()
                                .get(&pack_section_pos(cx, cy, cz))
                        } else {
                            level_chunks.get(&pack_section_pos(cx, cy, cz))
                        };

                        if let Some(chunk_section) = chunk {
                            for x in 0..16 {
                                let bx = x + (cx << CHUNK_SHIFT);
                                if bx < min.x || bx > max.x {
                                    continue;
                                }
                                for y in 0..16 {
                                    let by = y + (cy << CHUNK_SHIFT);
                                    if by < min.y || by > max.y {
                                        continue;
                                    }
                                    for z in 0..16 {
                                        let bz = z + (cz << CHUNK_SHIFT);
                                        if bz < min.z || bz > max.z {
                                            continue;
                                        }
                                        let block_owned = chunk_section.get_block(x, y, z);
                                        if block_owned.1 == VoxelPhysicsState::Empty {
                                            continue;
                                        }

                                        insert_block_octree(
                                            collider_map,
                                            self.octree.as_mut().unwrap(),
                                            &block_owned,
                                            false,
                                            bx - min.x,
                                            by - min.y,
                                            bz - min.z,
                                        );
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        self.local_bounds_min = Some(min);
        self.local_bounds_max = Some(max);
    }

    fn insert_chunk(
        &mut self,
        chunk_section: &ChunkSection,
        cx: i32,
        cy: i32,
        cz: i32,
        collider_map: &VoxelColliderMap,
    ) {
        for x in 0..16 {
            for y in 0..16 {
                for z in 0..16 {
                    self.insert_block(
                        x + (cx << CHUNK_SHIFT),
                        y + (cy << CHUNK_SHIFT),
                        z + (cz << CHUNK_SHIFT),
                        &chunk_section.get_block(x, y, z),
                        true,
                        collider_map,
                    );
                }
            }
        }
    }

    fn insert_block(
        &mut self,
        x: i32,
        y: i32,
        z: i32,
        state: &BlockState,
        remove: bool,
        collider_map: &VoxelColliderMap,
    ) {

        if !self.contains(x, y, z) {
            return;
        }
        let (Some(local_min), Some(octree)) = (self.local_bounds_min, self.octree.as_mut()) else {
            return;
        };
        let x = x - local_min.x;
        let y = y - local_min.y;
        let z = z - local_min.z;

        insert_block_octree(collider_map, octree, state, remove, x, y, z);
    }

    fn contains(&self, x: i32, y: i32, z: i32) -> bool {
        if self.local_bounds_min.is_none() || self.local_bounds_max.is_none() {
            return false;
        }

        let local_min = self.local_bounds_min.unwrap();
        let local_max = self.local_bounds_max.unwrap();

        x >= local_min.x
            && x <= local_max.x
            && y >= local_min.y
            && y <= local_max.y
            && z >= local_min.z
            && z <= local_max.z
    }
}

pub struct PhysicsState {

    integration_parameters: IntegrationParameters,

    voxel_collider_map: VoxelColliderMap,
}

#[derive(Debug, Clone)]
pub struct ReportedCollision {
    body_a: Option<LevelColliderID>,
    body_b: Option<LevelColliderID>,
    local_point_a: DVec3,
    local_point_b: DVec3,
    local_normal_a: DVec3,
    local_normal_b: DVec3,
    force_amount: f64,
}

pub static PHYSICS_STATE: OnceLock<RwLock<PhysicsState>> = OnceLock::new();

pub fn with_handle<F, R>(handle: jlong, f: F) -> R
where
    F: FnOnce(&PhysicsScene) -> R,
{
    assert!(handle != 0, "null scene handle");
    unsafe { f(&*(handle as *const PhysicsScene)) }
}

#[inline(always)]
pub fn get_physics_state() -> std::sync::RwLockReadGuard<'static, PhysicsState> {
    PHYSICS_STATE
        .get()
        .expect("No physics state!")
        .read()
        .unwrap()
}

#[inline(always)]
pub fn get_physics_state_mut() -> std::sync::RwLockWriteGuard<'static, PhysicsState> {
    PHYSICS_STATE
        .get()
        .expect("No physics state!")
        .write()
        .unwrap()
}

#[inline(always)]
pub fn get_rigid_body_mut<'a>(
    sim: &'a mut SimulationSceneData,
    sable_data: &SableSceneData,
    id: LevelColliderID,
) -> &'a mut RigidBody {
    let handle = sable_data
        .rigid_bodies
        .get(&id)
        .expect("No rigid body for id");
    &mut sim.rigid_body_set[*handle]
}

#[inline(always)]
pub fn get_rigid_body<'a>(
    sim: &'a SimulationSceneData,
    sable_data: &SableSceneData,
    id: LevelColliderID,
) -> &'a RigidBody {
    let handle = sable_data
        .rigid_bodies
        .get(&id)
        .expect("No rigid body for id");
    &sim.rigid_body_set[*handle]
}

struct LogWriter;

impl Write for LogWriter {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        let mut stdout = io::stdout().lock();
        match stdout.write(buf) {
            Err(error) => {
                if error.kind() == BrokenPipe {
                    Ok(buf.len())
                } else {
                    Err(error)
                }
            }
            other => other,
        }
    }

    fn flush(&mut self) -> io::Result<()> {
        let mut stdout = io::stdout().lock();

        match stdout.flush() {
            Err(error) => {
                if error.kind() == BrokenPipe {
                    Ok(())
                } else {
                    Err(error)
                }
            }
            other => other,
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_initialize<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    x: jdouble,
    y: jdouble,
    z: jdouble,
    universal_drag: jdouble,
) -> jlong {
    PHYSICS_STATE.get_or_init(|| {
        let colors = ColoredLevelConfig::new()
            .info(Color::Green)
            .error(Color::Red)
            .debug(Color::Blue);

        let _ = fern::Dispatch::new()
            .format(move |out, message, record| {
                out.finish(format_args!(
                    "[{}] [{}] ({}) {}",
                    humantime::format_rfc3339(std::time::SystemTime::now()),
                    colors.color(record.level()),
                    record.target(),
                    message
                ))
            })
            .level(log::LevelFilter::Info)
            .level_for("jni", log::LevelFilter::Error)
            .chain(fern::Output::writer(Box::new(LogWriter), "\n"))
            .apply();

        RwLock::new(PhysicsState {
            integration_parameters: IntegrationParameters {
                dt: 1.0 / 20.0,

                max_ccd_substeps: 3,
                normalized_prediction_distance: 0.005,

                contact_softness: SpringCoefficients {
                    natural_frequency: 30.0,
                    damping_ratio: 5.0,
                },

                normalized_max_corrective_velocity: 50.0,
                normalized_allowed_linear_error: 0.0025,

                ..IntegrationParameters::default()
            },
            voxel_collider_map: VoxelColliderMap::new(),
        })
    });

    let ground = RigidBodyBuilder::fixed();

    let collider = ColliderBuilder::new(SharedShape::new(LevelCollider::new(None, true)))
        .collision_groups(LEVEL_GROUP)
        .build();

    let sable_data = Arc::new(RwLock::new(SableSceneData {
        main_level_chunks: HashMap::<i64, ChunkSection>::new(),
        octree_chunks: HashMap::<i64, OctreeChunkSection>::new(),
        joint_set: SableJointSet::new(),
        rope_map: RopeMap::default(),
        level_colliders: HashMap::<LevelColliderID, ActiveLevelColliderInfo>::new(),
        rigid_bodies: HashMap::<LevelColliderID, RigidBodyHandle>::new(),
    }));
    let manifold_info_map = Arc::new(SableManifoldInfoMap::default());
    let reported_collisions = Arc::new(ReportedCollisionBuffer::new());
    let current_step_vm = Some(Arc::new(unsafe {
        JavaVM::from_raw(env.get_java_vm().unwrap().get_java_vm_pointer()).unwrap()
    }));

    let dispatcher = SableDispatcher {
        sable_data: Arc::clone(&sable_data),
        manifold_info_map: Arc::clone(&manifold_info_map),
    };

    let mut scene = PhysicsScene {
        sim_data: RwLock::new(SimulationSceneData {
            pipeline: PhysicsPipeline::new(),
            rigid_body_set: RigidBodySet::new(),
            collider_set: ColliderSet::new(),
            island_manager: IslandManager::new(),
            broad_phase: DefaultBroadPhase::new(),
            narrow_phase: NarrowPhase::with_query_dispatcher(
                dispatcher.chain(DefaultQueryDispatcher),
            ),
            impulse_joint_set: ImpulseJointSet::new(),
            multibody_joint_set: MultibodyJointSet::new(),
            ccd_solver: CCDSolver::new(),
            physics_hooks: SablePhysicsHooks {
                sable_data: Arc::clone(&sable_data),
                manifold_info_map: Arc::clone(&manifold_info_map),
                current_step_vm: current_step_vm.clone(),
            },
            event_handler: SableEventHandler {
                reported_collisions: Arc::clone(&reported_collisions),
            },
        }),
        sable_data,
        ground_handle: None,
        reported_collisions,
        current_step_vm,
        gravity: Vec3::new(x as Real, y as Real, z as Real),
        universal_drag: universal_drag as Real,
        manifold_info_map,
    };

    {
        let mut sim_data = scene.sim_data.write().unwrap();
        sim_data.collider_set.insert(collider);

        scene.ground_handle = Some(sim_data.rigid_body_set.insert(ground));
    }

    info!("Rapier scene initialized");
    Arc::into_raw(Arc::new(scene)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_dispose<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Arc::from_raw(handle as *const PhysicsScene));
        }
    }
}

fn panic_message(payload: &Box<dyn std::any::Any + Send>) -> String {
    if let Some(s) = payload.downcast_ref::<&str>() {
        s.to_string()
    } else if let Some(s) = payload.downcast_ref::<String>() {
        s.clone()
    } else {
        "unknown panic".to_string()
    }
}

fn throw_on_panic(env: &mut JNIEnv, result: Result<(), Box<dyn std::any::Any + Send>>) {
    if let Err(payload) = result {
        let msg = format!("Rapier native panic: {}", panic_message(&payload));
        let _ = env.throw_new("java/lang/RuntimeException", &msg);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_tick<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    _time_step: jdouble,
) {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        with_handle(handle, |scene| {
            rope::tick(scene);
            joints::tick(scene);
            compute_buoyancy(scene);
        });
    }));

    throw_on_panic(&mut env, result);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_step<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    time_step: jdouble,
) {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        with_handle(handle, |scene| {
            rope::tick(scene);
            joints::tick(scene);

            scene.manifold_info_map.clear();

            let gravity = scene.gravity;
            let mut params = get_physics_state().integration_parameters;
            params.dt = time_step as Real;

            let mut sim = scene.sim_data.write().unwrap();
            let sim = &mut *sim;

            {
                let sable_data = scene.sable_data.read().unwrap();
                if sable_data.octree_chunks.is_empty() {
                    if sable_data.level_colliders.len() <= 1 {
                        params.max_ccd_substeps = 0;
                    } else {

                        let mut bodies = [(Vec3::ZERO, 0.0 as Real); 64];
                        let mut count = 0usize;
                        let mut overflow = false;
                        for (id, info) in sable_data.level_colliders.iter() {
                            if let (Some(rb_handle), Some(min), Some(max)) = (
                                sable_data.rigid_bodies.get(id),
                                info.local_bounds_min,
                                info.local_bounds_max,
                            ) && let Some(rb) = sim.rigid_body_set.get(*rb_handle)
                            {
                                if count >= bodies.len() {
                                    overflow = true;
                                    break;
                                }
                                let diag = (max - min + 1).as_dvec3().length() * 0.5;
                                let step_reach = rb.linvel().length() * params.dt + 2.0;
                                bodies[count] = (rb.translation(), diag + step_reach);
                                count += 1;
                            }
                        }
                        if !overflow {
                            let mut any_close_pair = false;
                            'pair_check: for i in 0..count {
                                let (pos_a, rad_a) = bodies[i];
                                for j in (i + 1)..count {
                                    let (pos_b, rad_b) = bodies[j];
                                    let max_dist = rad_a + rad_b;
                                    if pos_a.distance_squared(pos_b) <= max_dist * max_dist {
                                        any_close_pair = true;
                                        break 'pair_check;
                                    }
                                }
                            }
                            if !any_close_pair {
                                params.max_ccd_substeps = 0;
                            }
                        }
                    }
                }
            }

            sim.pipeline.step(
                gravity,
                &params,
                &mut sim.island_manager,
                &mut sim.broad_phase,
                &mut sim.narrow_phase,
                &mut sim.rigid_body_set,
                &mut sim.collider_set,
                &mut sim.impulse_joint_set,
                &mut sim.multibody_joint_set,
                &mut sim.ccd_solver,
                &sim.physics_hooks,
                &sim.event_handler,
            );
        });
    }));

    throw_on_panic(&mut env, result);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_getPose<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    store: JDoubleArray<'local>,
) {
    with_handle(handle, |scene| {
        let sim_data = scene.sim_data.read().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&rb_handle) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get(rb_handle) else {
            return;
        };

        let arr: [jdouble; 7] = [
            rb.translation().x as jdouble,
            rb.translation().y as jdouble,
            rb.translation().z as jdouble,
            rb.rotation().x as jdouble,
            rb.rotation().y as jdouble,
            rb.rotation().z as jdouble,
            rb.rotation().w as jdouble,
        ];

        let _ = env.set_double_array_region(&store, 0, &arr);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_setCenterOfMass<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    x: jdouble,
    y: jdouble,
    z: jdouble,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let mut sable_data = scene.sable_data.write().unwrap();
        let Some(info) = sable_data.level_colliders.get_mut(&(id as LevelColliderID)) else {
            return;
        };
        info.center_of_mass = Some(DVec3::new(x, y, z));
        update_collider_aabb(&mut sim_data, info);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_setLocalBounds<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    min_x: jint,
    min_y: jint,
    min_z: jint,
    max_x: jint,
    max_y: jint,
    max_z: jint,
) {
    with_handle(handle, |scene| {
        let physics_state = get_physics_state();
        let collider_map = &physics_state.voxel_collider_map;
        let mut sim_data = scene.sim_data.write().unwrap();
        let mut sable_data = scene.sable_data.write().unwrap();
        let SableSceneData {
            level_colliders,
            main_level_chunks,
            ..
        } = &mut *sable_data;

        let Some(info) = level_colliders.get_mut(&(id as LevelColliderID)) else {
            return;
        };
        info.set_local_bounds(
            IVec3::new(min_x, min_y, min_z),
            IVec3::new(max_x, max_y, max_z),
            main_level_chunks,
            collider_map,
        );
        update_collider_aabb(&mut sim_data, info);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_createSubLevel<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    pose: JDoubleArray<'local>,
) {
    let mut pose_arr: [jdouble; 7] = [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0];
    env.get_double_array_region(pose, 0, &mut pose_arr).unwrap();

    let quat = Quat::from_xyzw(
        pose_arr[3] as Real,
        pose_arr[4] as Real,
        pose_arr[5] as Real,
        pose_arr[6] as Real,
    );

    let mut rigid_body = RigidBodyBuilder::dynamic()
        .ccd_enabled(true)
        .translation(Vec3::new(
            pose_arr[0] as Real,
            pose_arr[1] as Real,
            pose_arr[2] as Real,
        ))
        .build();
    rigid_body.set_rotation(quat, false);
    let activation_params = rigid_body.activation_mut();
    activation_params.angular_threshold = 0.15;
    activation_params.normalized_linear_threshold = 0.15;

    with_handle(handle, |scene| {
        rigid_body.set_linear_damping(scene.universal_drag);
        rigid_body.set_angular_damping(scene.universal_drag);
        rigid_body.enable_gyroscopic_forces(true);

        let mut sim_data = scene.sim_data.write().unwrap();
        let sim_data = &mut *sim_data;
        let mut sable_data = scene.sable_data.write().unwrap();

        let handle = sim_data.rigid_body_set.insert(rigid_body);

        let collider = ColliderBuilder::new(SharedShape::new(LevelCollider::new(
            Some(id as LevelColliderID),
            false,
        )))
        .friction(0.525)
        .active_events(ActiveEvents::CONTACT_FORCE_EVENTS)
        .active_hooks(ActiveHooks::MODIFY_SOLVER_CONTACTS)
        .density(0.0)
        .collision_groups(LEVEL_GROUP)
        .build();

        let collider_handle = sim_data.collider_set.insert_with_parent(
            collider,
            handle,
            &mut sim_data.rigid_body_set,
        );

        sable_data.level_colliders.insert(
            id as LevelColliderID,
            ActiveLevelColliderInfo::new(collider_handle),
        );

        sable_data
            .rigid_bodies
            .insert(id as LevelColliderID, handle);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_removeSubLevel<
    'local,
>(
    mut _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let mut sable_data = scene.sable_data.write().unwrap();

        sable_data.level_colliders.remove(&(id as LevelColliderID));
        let Some(handle) = sable_data.rigid_bodies.remove(&(id as LevelColliderID)) else {
            return;
        };

        let sim_data = &mut *sim_data;
        let rigid_body_set = &mut sim_data.rigid_body_set;
        let island_manager = &mut sim_data.island_manager;
        let collider_set = &mut sim_data.collider_set;
        let impulse_joint_set = &mut sim_data.impulse_joint_set;
        let multibody_joint_set = &mut sim_data.multibody_joint_set;

        rigid_body_set.remove(
            handle,
            island_manager,
            collider_set,
            impulse_joint_set,
            multibody_joint_set,
            true,
        );
    })
}

pub fn insert_block_octree(
    collider_map: &VoxelColliderMap,
    octree: &mut SubLevelOctree,
    state: &BlockState,
    remove: bool,
    x: i32,
    y: i32,
    z: i32,
) {
    let block_collider_id = state.0;
    let block_collider = if block_collider_id > 0 {
        Some(
            collider_map
                .voxel_colliders
                .get(block_collider_id as usize - 1)
                .unwrap(),
        )
    } else {
        None
    };
    let voxel_state = state.1;

    let solid = voxel_state != Interior
        && voxel_state != VoxelPhysicsState::Empty
        && (block_collider_id > 0
            && !block_collider
                .unwrap()
                .as_ref()
                .unwrap()
                .collision_boxes
                .is_empty());

    if remove && !solid {
        octree.insert(x, y, z, -1);
    }

    if solid {
        octree.insert(x, y, z, block_collider_id as i32);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_addChunk<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    x: jint,
    y: jint,
    z: jint,
    data: JIntArray<'local>,
    global: jboolean,
    object_id: jint,
) {
    let mut ints: [jint; 4096] = [0; 4096];
    env.get_int_array_region(data, 0, &mut ints).unwrap();

    let mut blocks = Vec::with_capacity(ints.len());

    for block in ints {

        let block_collider_id = (block >> 16) as u16;
        let voxel_state_id = (block & 0xFFFF) as u16;

        blocks.push((
            block_collider_id as u32,
            ALL_VOXEL_PHYSICS_STATES[voxel_state_id as usize],
        ));
    }

    let chunk = ChunkSection::new(blocks);

    with_handle(handle, |scene| {
        let physics_state = get_physics_state();
        let collider_map = &physics_state.voxel_collider_map;
        let mut sable_data = scene.sable_data.write().unwrap();
        let SableSceneData {
            main_level_chunks,
            level_colliders,
            octree_chunks,
            ..
        } = &mut *sable_data;

        main_level_chunks.insert(pack_section_pos(x, y, z), chunk);

        let chunk = main_level_chunks.get(&pack_section_pos(x, y, z)).unwrap();
        if global == 0 {
            if object_id != -1 {
                let Some(body) = level_colliders.get_mut(&(object_id as LevelColliderID)) else {
                    warn!(
                        "Skipping Rapier3D.addChunk at ({}, {}, {}): no level_collider for object_id {}",
                        x, y, z, object_id
                    );
                    return;
                };

                body.insert_chunk(chunk, x, y, z, collider_map);
            }
        } else {
            for bx in 0..16 {
                for by in 0..16 {
                    for bz in 0..16 {
                        let block = chunk.get_block(bx, by, bz);
                        let x = bx + (x << CHUNK_SHIFT);
                        let y = by + (y << CHUNK_SHIFT);
                        let z = bz + (z << CHUNK_SHIFT);

                        let ox = x >> OCTREE_CHUNK_SHIFT;
                        let oy = y >> OCTREE_CHUNK_SHIFT;
                        let oz = z >> OCTREE_CHUNK_SHIFT;

                        let mut octree_chunk = octree_chunks.get_mut(&pack_section_pos(ox, oy, oz));

                        if octree_chunk.is_none() {
                            octree_chunks
                                .insert(pack_section_pos(ox, oy, oz), OctreeChunkSection::new());
                            octree_chunk = octree_chunks.get_mut(&pack_section_pos(ox, oy, oz));
                        }

                        let Some(octree_chunk) = octree_chunk else {
                            panic!("No octree chunk!")
                        };

                        let lx = x & (OCTREE_CHUNK_SIZE - 1);
                        let ly = y & (OCTREE_CHUNK_SIZE - 1);
                        let lz = z & (OCTREE_CHUNK_SIZE - 1);
                        if block.0 == 0 {
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.liquid_octree,
                                &block,
                                true,
                                lx,
                                ly,
                                lz,
                            );
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.octree,
                                &block,
                                true,
                                lx,
                                ly,
                                lz,
                            );
                        } else if collider_map
                            .voxel_colliders
                            .get((block.0 - 1) as usize)
                            .and_then(|v| v.as_ref())
                            .is_some_and(|v| v.is_fluid)
                        {
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.liquid_octree,
                                &block,
                                true,
                                lx,
                                ly,
                                lz,
                            );
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.octree,
                                &(0, VoxelPhysicsState::Empty),
                                true,
                                lx,
                                ly,
                                lz,
                            );
                        } else {
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.octree,
                                &block,
                                true,
                                lx,
                                ly,
                                lz,
                            );
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.liquid_octree,
                                &(0, VoxelPhysicsState::Empty),
                                true,
                                lx,
                                ly,
                                lz,
                            );
                        }
                    }
                }
            }
        }
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_removeChunk<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    x: jint,
    y: jint,
    z: jint,
    global: jboolean,
) {
    with_handle(handle, |scene| {
        let physics_state = get_physics_state();
        let collider_map = &physics_state.voxel_collider_map;
        let mut sable_data = scene.sable_data.write().unwrap();

        sable_data
            .main_level_chunks
            .remove(&pack_section_pos(x, y, z));

        if global > 0 {
            let octree_chunk = sable_data.octree_chunks.get_mut(&pack_section_pos(
                (x << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
                (y << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
                (z << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
            ));

            if let Some(octree_chunk) = octree_chunk {
                for bx in 0..16 {
                    for by in 0..16 {
                        for bz in 0..16 {
                            let x = bx + (x << CHUNK_SHIFT);
                            let y = by + (y << CHUNK_SHIFT);
                            let z = bz + (z << CHUNK_SHIFT);

                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.octree,
                                &(0, VoxelPhysicsState::Empty),
                                true,
                                x & (OCTREE_CHUNK_SIZE - 1),
                                y & (OCTREE_CHUNK_SIZE - 1),
                                z & (OCTREE_CHUNK_SIZE - 1),
                            );
                            insert_block_octree(
                                collider_map,
                                &mut octree_chunk.liquid_octree,
                                &(0, VoxelPhysicsState::Empty),
                                true,
                                x & (OCTREE_CHUNK_SIZE - 1),
                                y & (OCTREE_CHUNK_SIZE - 1),
                                z & (OCTREE_CHUNK_SIZE - 1),
                            );
                        }
                    }
                }

                if octree_chunk.octree.buffer[0] == 0 && octree_chunk.liquid_octree.buffer[0] == 0 {
                    sable_data.octree_chunks.remove(&pack_section_pos(
                        (x << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
                        (y << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
                        (z << CHUNK_SHIFT) >> OCTREE_CHUNK_SHIFT,
                    ));
                }
            }
        } else {
            let sec_min_x = x << CHUNK_SHIFT;
            let sec_min_y = y << CHUNK_SHIFT;
            let sec_min_z = z << CHUNK_SHIFT;
            let sec_max_x = sec_min_x + 15;
            let sec_max_y = sec_min_y + 15;
            let sec_max_z = sec_min_z + 15;
            let empty_state = (0u32, VoxelPhysicsState::Empty);
            for (_, body) in sable_data.level_colliders.iter_mut() {
                if body.has_own_chunks() {
                    continue;
                }
                let (Some(bmin), Some(bmax)) = (body.local_bounds_min, body.local_bounds_max) else {
                    continue;
                };
                if sec_max_x < bmin.x
                    || sec_min_x > bmax.x
                    || sec_max_y < bmin.y
                    || sec_min_y > bmax.y
                    || sec_max_z < bmin.z
                    || sec_min_z > bmax.z
                {
                    continue;
                }
                let x0 = sec_min_x.max(bmin.x);
                let x1 = sec_max_x.min(bmax.x);
                let y0 = sec_min_y.max(bmin.y);
                let y1 = sec_max_y.min(bmax.y);
                let z0 = sec_min_z.max(bmin.z);
                let z1 = sec_max_z.min(bmax.z);
                for bx in x0..=x1 {
                    for by in y0..=y1 {
                        for bz in z0..=z1 {
                            body.insert_block(bx, by, bz, &empty_state, true, collider_map);
                        }
                    }
                }
            }
        }
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_changeBlock<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    x: jint,
    y: jint,
    z: jint,
    block: jint,
) {
    let block_collider_id = (block >> 16) as u16;
    let voxel_state_id = (block & 0xFFFF) as u16;

    with_handle(handle, |scene| {
        let physics_state = get_physics_state();
        let collider_map = &physics_state.voxel_collider_map;
        let mut sable_data = scene.sable_data.write().unwrap();
        let SableSceneData {
            main_level_chunks,
            level_colliders,
            octree_chunks,
            ..
        } = &mut *sable_data;

        let chunk = main_level_chunks.get_mut(&pack_section_pos(x >> 4, y >> 4, z >> 4));

        if let Some(chunk) = chunk {
            let block_state = (
                block_collider_id as u32,
                ALL_VOXEL_PHYSICS_STATES[voxel_state_id as usize],
            );

            chunk.set_block(x & 15, y & 15, z & 15, block_state);

            let mut any = false;
            for (_, sable_body) in level_colliders.iter_mut() {
                if !sable_body.has_own_chunks() && sable_body.contains(x, y, z) {
                    sable_body.insert_block(x, y, z, &block_state, true, collider_map);
                    any = true;
                    break;
                }
            }

            if !any {

                let ox = x >> OCTREE_CHUNK_SHIFT;
                let oy = y >> OCTREE_CHUNK_SHIFT;
                let oz = z >> OCTREE_CHUNK_SHIFT;

                let mut octree_chunk = octree_chunks.get_mut(&pack_section_pos(ox, oy, oz));

                if octree_chunk.is_none() {
                    octree_chunks.insert(pack_section_pos(ox, oy, oz), OctreeChunkSection::new());
                    octree_chunk = octree_chunks.get_mut(&pack_section_pos(ox, oy, oz));
                }

                let Some(octree_chunk) = octree_chunk else {
                    panic!("No octree chunk!")
                };

                let lx = x & (OCTREE_CHUNK_SIZE - 1);
                let ly = y & (OCTREE_CHUNK_SIZE - 1);
                let lz = z & (OCTREE_CHUNK_SIZE - 1);
                if block_collider_id == 0 {
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.octree,
                        &block_state,
                        true,
                        lx,
                        ly,
                        lz,
                    );
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.liquid_octree,
                        &block_state,
                        true,
                        lx,
                        ly,
                        lz,
                    );
                } else if collider_map
                    .voxel_colliders
                    .get(block_collider_id as usize - 1)
                    .and_then(|v| v.as_ref())
                    .is_some_and(|v| v.is_fluid)
                {
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.liquid_octree,
                        &block_state,
                        true,
                        lx,
                        ly,
                        lz,
                    );
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.octree,
                        &(0, VoxelPhysicsState::Empty),
                        true,
                        lx,
                        ly,
                        lz,
                    );
                } else {
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.octree,
                        &block_state,
                        true,
                        lx,
                        ly,
                        lz,
                    );
                    insert_block_octree(
                        collider_map,
                        &mut octree_chunk.liquid_octree,
                        &(0, VoxelPhysicsState::Empty),
                        true,
                        lx,
                        ly,
                        lz,
                    );
                }
            }
        }
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_setMassProperties<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    mass: jdouble,
    center_of_mass: JDoubleArray<'local>,
    inertia: JDoubleArray<'local>,
) {
    let mut com: [jdouble; 3] = [0.0, 0.0, 0.0];
    env.get_double_array_region(center_of_mass, 0, &mut com)
        .unwrap();

    let mut inertia_arr: [jdouble; 9] = [0.0; 9];
    env.get_double_array_region(inertia, 0, &mut inertia_arr)
        .unwrap();

    let inertia_tensor = Mat3::from_cols(
        Vec3::new(
            inertia_arr[0] as Real,
            inertia_arr[1] as Real,
            inertia_arr[2] as Real,
        ),
        Vec3::new(
            inertia_arr[3] as Real,
            inertia_arr[4] as Real,
            inertia_arr[5] as Real,
        ),
        Vec3::new(
            inertia_arr[6] as Real,
            inertia_arr[7] as Real,
            inertia_arr[8] as Real,
        ),
    );

    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&rb_handle) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get_mut(rb_handle) else {
            return;
        };

        rb.set_additional_mass_properties(
            MassProperties::with_inertia_matrix(Vec3::ZERO, mass as Real, inertia_tensor.into()),
            true,
        );
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_teleportObject<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    x: jdouble,
    y: jdouble,
    z: jdouble,
    i: jdouble,
    j: jdouble,
    k: jdouble,
    r: jdouble,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&rb_handle) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get_mut(rb_handle) else {
            return;
        };

        let mut pose = *rb.position();
        pose.translation = Vec3::new(x as Real, y as Real, z as Real);
        pose.rotation = Quat::from_xyzw(i as Real, j as Real, k as Real, r as Real);
        rb.set_position(pose, true);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_wakeUpObject<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();
        let Some(&rb_handle) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        if let Some(rb) = sim_data.rigid_body_set.get_mut(rb_handle) {
            rb.wake_up(true);
        }
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_addLinearAngularVelocities<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    linear_x: jdouble,
    linear_y: jdouble,
    linear_z: jdouble,
    angular_x: jdouble,
    angular_y: jdouble,
    angular_z: jdouble,
    wake_up: jboolean,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();
        let Some(&rb_handle) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get_mut(rb_handle) else {
            return;
        };

        if wake_up == 0 && rb.is_sleeping() {
            return;
        }

        rb.set_linvel(
            rb.linvel() + Vec3::new(linear_x as Real, linear_y as Real, linear_z as Real),
            wake_up > 0,
        );
        rb.set_angvel(
            rb.angvel() + Vec3::new(angular_x as Real, angular_y as Real, angular_z as Real),
            wake_up > 0,
        );
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_clearCollisions<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> JDoubleArray<'local> {
    let arr: Vec<jdouble> = with_handle(handle, |scene| {
        let mut reported = scene.reported_collisions.lock();

        let max_collisions = 100;

        reported.truncate(max_collisions);
        let mut arr: Vec<jdouble> = Vec::with_capacity(reported.len() * 15);

        for collision in reported.iter() {
            let body_a = if let Some(id) = collision.body_a {
                id as jdouble
            } else {
                -1.0
            };

            let body_b = if let Some(id) = collision.body_b {
                id as jdouble
            } else {
                -1.0
            };

            arr.push(body_a);
            arr.push(body_b);
            arr.push(collision.force_amount as jdouble);
            arr.push(collision.local_normal_a.x as jdouble);
            arr.push(collision.local_normal_a.y as jdouble);
            arr.push(collision.local_normal_a.z as jdouble);
            arr.push(collision.local_normal_b.x as jdouble);
            arr.push(collision.local_normal_b.y as jdouble);
            arr.push(collision.local_normal_b.z as jdouble);
            arr.push(collision.local_point_a.x as jdouble);
            arr.push(collision.local_point_a.y as jdouble);
            arr.push(collision.local_point_a.z as jdouble);
            arr.push(collision.local_point_b.x as jdouble);
            arr.push(collision.local_point_b.y as jdouble);
            arr.push(collision.local_point_b.z as jdouble);
        }

        reported.clear();

        arr
    });

    let double_array = _env.new_double_array(arr.len() as jint).unwrap();
    let _ = _env.set_double_array_region(&double_array, 0, &arr);

    double_array
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_applyForce<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    x: jdouble,
    y: jdouble,
    z: jdouble,
    fx: jdouble,
    fy: jdouble,
    fz: jdouble,
    wake_up: jboolean,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&body) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get_mut(body) else {
            return;
        };

        if wake_up == 0 && rb.is_sleeping() {
            return;
        }

        let rot = rb.rotation();
        let force: Vec3 = rot.mul_vec3(Vec3::new(fx as Real, fy as Real, fz as Real));
        let lever_arm: Vec3 = rot.mul_vec3(Vec3::new(x as Real, y as Real, z as Real));

        rb.apply_impulse(force, wake_up > 0);

        let torque_impulse = lever_arm.cross(force);
        rb.apply_torque_impulse(torque_impulse, wake_up > 0);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_applyForceAndTorque<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    fx: jdouble,
    fy: jdouble,
    fz: jdouble,
    tx: jdouble,
    ty: jdouble,
    tz: jdouble,
    wake_up: jboolean,
) {
    with_handle(handle, |scene| {
        let mut sim_data = scene.sim_data.write().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&body) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get_mut(body) else {
            return;
        };

        if wake_up == 0 && rb.is_sleeping() {
            return;
        }

        let force: Vec3 = rb
            .rotation()
            .mul_vec3(Vec3::new(fx as Real, fy as Real, fz as Real));
        rb.apply_impulse(force, wake_up > 0);

        let torque: Vec3 = rb
            .rotation()
            .mul_vec3(Vec3::new(tx as Real, ty as Real, tz as Real));
        rb.apply_torque_impulse(torque, wake_up > 0);
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_getLinearVelocity<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    store: JDoubleArray<'local>,
) {
    with_handle(handle, |scene| {
        let sim_data = scene.sim_data.read().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&body) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get(body) else {
            return;
        };

        let vel = rb.linvel();

        let _ = _env.set_double_array_region(
            &store,
            0,
            &[vel.x as jdouble, vel.y as jdouble, vel.z as jdouble],
        );
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_getAngularVelocity<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    id: jint,
    store: JDoubleArray<'local>,
) {
    with_handle(handle, |scene| {
        let sim_data = scene.sim_data.read().unwrap();
        let sable_data = scene.sable_data.read().unwrap();

        let Some(&body) = sable_data.rigid_bodies.get(&(id as LevelColliderID)) else {
            return;
        };
        let Some(rb) = sim_data.rigid_body_set.get(body) else {
            return;
        };

        let vel = rb.angvel();

        let _ = _env.set_double_array_region(
            &store,
            0,
            &[vel.x as jdouble, vel.y as jdouble, vel.z as jdouble],
        );
    })
}
