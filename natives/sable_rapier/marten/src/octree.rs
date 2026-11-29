const MAX_SIZE: i32 = i32::MAX - 8 * 2;

const RESIZE_FRACTION: f32 = 1.5;

#[derive(Debug)]
pub struct SubLevelOctree {

    pub log_size: i32,

    pub buffer: Vec<i32>,

    size: i32,

    free_space_index_head: i32,

}

impl SubLevelOctree {

    pub fn new(log_size: i32) -> Self {
        Self {
            log_size,
            buffer: vec![0; 256],
            size: 1,
            free_space_index_head: -1,

        }
    }

    #[inline(always)]
    fn get_octant_index(x: i32, y: i32, z: i32) -> i32 {
        (x & 1) | ((y & 1) << 1) | ((z & 1) << 2)
    }

    fn allocate_branch(&mut self) -> i32 {

        if self.free_space_index_head != -1 {
            let index = self.free_space_index_head - 1;
            self.free_space_index_head = self.buffer[index as usize];

            return index;
        }

        if self.size + 8 > self.buffer.len() as i32 {
            let new_size = (self.buffer.len() as f32 * RESIZE_FRACTION).ceil() as i32;

            if new_size > MAX_SIZE {
                panic!("Octree buffer is full");
            }

            let mut new_buffer = vec![0; new_size as usize];
            let old_len = self.buffer.len();
            new_buffer[..old_len].copy_from_slice(&self.buffer);
            self.buffer = new_buffer;
        }

        let index = self.size;
        self.size += 8;

        index
    }

    fn split(&mut self, index: i32) {
        let node = self.buffer[index as usize];
        let branch_start_index = self.allocate_branch();
        self.buffer[index as usize] = branch_start_index;

        for i in 0..8 {
            self.buffer[(branch_start_index + i) as usize] = node;
        }
    }

    pub fn merge(&mut self, index: i32) {
        let branch_start_index = self.buffer[index as usize];
        if branch_start_index <= 0 {
            return;
        }
        let node = self.buffer[branch_start_index as usize];

        for i in 1..8 {
            if self.buffer[(branch_start_index + i) as usize] != node {
                return;
            }
        }

        if node == 0 {
            self.buffer[index as usize] = node;
            self.delete_children(branch_start_index);
            self.free_space_index_head = branch_start_index + 1;
        }
    }

    fn delete_children(&mut self, branch_start_index: i32) {
        self.buffer[branch_start_index as usize] = self.free_space_index_head;
        self.free_space_index_head = branch_start_index;
        for i in 1..8 {
            self.buffer[(branch_start_index + i) as usize] = 0;
        }
    }

    pub fn insert(&mut self, x: i32, y: i32, z: i32, block: i32) -> bool {
        let size = 1 << self.log_size;
        if x < 0 || y < 0 || z < 0 || x >= size || y >= size || z >= size {
            return false;
        }
        let mut shift = self.log_size - 1;
        let mut index = 0;
        let mut node = self.buffer[index as usize];

        let mut branch_index = 0;
        let mut branches_visited = vec![0; self.log_size as usize];

        while shift >= 0 {
            if node == self.block_id_to_node(block) {
                return false;
            }

            let octant_index = Self::get_octant_index(x >> shift, y >> shift, z >> shift);

            branches_visited[branch_index as usize] = index;
            branch_index += 1;
            if node <= 0 {
                self.split(index);
            }

            let branch_start_index = self.buffer[index as usize];
            index = branch_start_index + octant_index;
            node = self.buffer[index as usize];

            shift -= 1;
        }

        self.buffer[index as usize] = self.block_id_to_node(block);

        for i in (0..branch_index).rev() {
            self.merge(branches_visited[i as usize]);
        }

        true
    }

    pub fn query(&self, x: i32, y: i32, z: i32, log_size_of_target: i32) -> i32 {
        let size = 1 << self.log_size;

        if x < 0 || y < 0 || z < 0 || x >= size || y >= size || z >= size {
            return -2;
        }

        let mut shift = self.log_size - 1;
        let mut index = 0;
        let mut node: i32 = *unsafe { self.buffer.get_unchecked(index as usize) };

        while shift >= log_size_of_target {
            if node < 0 {
                return self.node_to_block_id(node);
            } else if node == 0 {
                return -2;
            }

            let octant_index = Self::get_octant_index(x >> shift, y >> shift, z >> shift);

            index = node + octant_index;
            node = *unsafe { self.buffer.get_unchecked(index as usize) };

            shift -= 1;
        }
        match node {
            ..0 => self.node_to_block_id(node),
            0 => -2,
            _ => -1,
        }
    }

    fn block_id_to_node(&self, block: i32) -> i32 {
        -block - 1
    }

    #[inline(always)]
    fn node_to_block_id(&self, node: i32) -> i32 {
        -node - 1
    }

    pub fn is_empty(&self) -> bool {
        return self.buffer[0] == 0;
    }
}
