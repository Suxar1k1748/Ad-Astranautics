use crate::Real;
use crate::octree::SubLevelOctree;
use jni::JNIEnv;
use jni::descriptors::Desc;
use jni::objects::{GlobalRef, JMethodID};

pub const CHUNK_SHIFT: u8 = 4;

pub const CHUNK_SIZE: u8 = 1 << CHUNK_SHIFT;

pub const CHUNK_MASK: i32 = (CHUNK_SIZE - 1) as i32;

pub type BlockState = (u32, VoxelPhysicsState);

#[derive(Debug)]
pub struct ChunkSection {
    blocks: Vec<BlockState>,
}

impl ChunkSection {

    pub fn new(blocks: Vec<BlockState>) -> Self {

        if blocks.len() != (CHUNK_SIZE as usize).pow(3) {
            panic!("Invalid block count: {}", blocks.len());
        }

        Self { blocks }
    }

    #[inline(always)]
    fn get_index(&self, x: i32, y: i32, z: i32) -> usize {
        (x + (z << 4) + (y << 8)) as usize
    }

    pub fn set_block(&mut self, x: i32, y: i32, z: i32, state: BlockState) {
        let index = self.get_index(x, y, z);
        self.blocks[index] = state;
    }

    pub fn get_block(&self, x: i32, y: i32, z: i32) -> BlockState {
        let index = self.get_index(x, y, z);
        self.blocks
            .get(index)
            .copied()
            .unwrap_or((0, VoxelPhysicsState::Empty))
    }
}

#[derive(Debug)]
pub struct SableMethodID(pub JMethodID);

unsafe impl<'local> Desc<'local, JMethodID> for &SableMethodID {
    type Output = JMethodID;

    fn lookup(self, _env: &mut JNIEnv<'local>) -> jni::errors::Result<Self::Output> {
        Ok(self.0)
    }
}

#[derive(Debug)]
pub struct VoxelColliderData {

    pub collision_boxes: Vec<(Real, Real, Real, Real, Real, Real)>,

    pub is_fluid: bool,

    pub friction: Real,
    pub volume: Real,
    pub restitution: Real,

    pub contact_events: Option<GlobalRef>,

    pub contact_method: Option<SableMethodID>,

    pub dynamic: bool,
}

pub const NEEDS_HOOKS_USER_DATA: u32 = 1;
pub const NO_HOOKS_USER_DATA: u32 = 0;

impl VoxelColliderData {
    pub fn get_user_data(&self) -> u32 {
        if self.contact_events.is_some() || self.friction != 1.0 || self.restitution != 0.0 {
            NEEDS_HOOKS_USER_DATA
        } else {
            NO_HOOKS_USER_DATA
        }
    }

    pub fn needs_hooks(data: u32) -> bool {
        data & NEEDS_HOOKS_USER_DATA > 0
    }
}

pub const OCTREE_CHUNK_SHIFT: i32 = 6;
pub const OCTREE_CHUNK_SIZE: i32 = 1 << OCTREE_CHUNK_SHIFT;

pub struct OctreeChunkSection {
    pub octree: SubLevelOctree,
    pub liquid_octree: SubLevelOctree,
}

impl OctreeChunkSection {
    pub fn new() -> Self {
        Self {
            octree: SubLevelOctree::new(OCTREE_CHUNK_SHIFT),
            liquid_octree: SubLevelOctree::new(OCTREE_CHUNK_SHIFT),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum VoxelPhysicsState {
    Empty,
    Face,
    Edge,
    Corner,
    Interior,
}

pub const ALL_VOXEL_PHYSICS_STATES: [VoxelPhysicsState; 5] = [
    VoxelPhysicsState::Empty,
    VoxelPhysicsState::Face,
    VoxelPhysicsState::Edge,
    VoxelPhysicsState::Corner,
    VoxelPhysicsState::Interior,
];
