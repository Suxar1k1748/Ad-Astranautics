# Double-precision Sable natives

This folder is a copy of `sable_rapier/src/main/rust` from Sable (sources of 2.0.6, JNI-compatible with 2.0.5, 2.0.6,
and 2.0.7 — 53/53 native signatures verified against `sable_rapier-1.21.1-2.0.7.jar`), licensed under PolyForm Shield 1.0.0 (`LICENSE-SABLE.md`); Rapier is Apache-2.0 (`LICENSE-RAPIER`).
At runtime `Rapier3DNativeLoaderMixin` loads this library instead of Sable's own, see `DoublePrecisionNatives`.

## Changes against upstream Sable

* `marten/src/lib.rs`: `Real = f64`.
* `rapier/Cargo.toml`: `rapier3d-f64` (same fork and revision as Sable) imported as `rapier3d`; `simd-nightly` removed
  (Rapier has no SoA SIMD for f64), `parallel` kept.
* Explicit f32 glam types replaced by Rapier's real-typed aliases (`rapier3d::math::{Vec3, Rot3, Pose3}`), and the
  `as_vec3()` / `as_dvec3()` / `as f32` conversions that only existed to go between f64 and f32 removed
  (algo.rs, boxes.rs, buoyancy.rs, collider.rs, contraptions.rs, dispatcher.rs, event_handler.rs, hooks.rs, joints.rs,
  lib.rs, rope.rs, voxel_collider.rs, marten/src/level.rs).
* `voxel_collider.rs` `newVoxelCollider`: dropped the `dynamic` parameter, which Sable's Java side never passes (the
  native read an argument that did not exist).
* `dispatcher.rs` `adjust_aabb_for_body`: the body box is `[min, max + 1)` grown by the prediction on both sides
  (upstream used `max - prediction`, cutting off the last block layer on the max faces).
* `lib.rs` `Java_dev_ryanhcode_sable_physics_impl_rapier_Rapier3D_addChunk`: replaced `.unwrap()` on
  `level_colliders.get_mut(&(object_id as LevelColliderID))` with a skip + `warn!` if a plot chunk section is
  uploaded before the rigid body exists or after it has been removed, preventing native process aborts.
* Thread-safety & deadlock prevention: replaced unsound `ReportedCollisionBuffer(RefCell)` + `unsafe impl Sync` with
  `std::sync::Mutex`; standardized lock order (`sim_data` before `sable_data`) across all JNI entrypoints and ticks;
  copied `IntegrationParameters` per `step()` instead of mutating global `PHYSICS_STATE`.
* Correctness & JNI ABI fixes: fixed `removeRope` return type (`-> jlong` matching `Rapier3D.removeRope(JJ)J`); fixed
  `dispatcher.rs` swapped `local_p2 += diff`, missing `(!g1.is_static && g2.is_static)` branch, `i64` volume product,
  `is_interior_collision` returning `manifold.points.is_empty()`, and disjoint `adjust_aabb_for_body`; fixed `hooks.rs`
  `collider_b`/`level_collider_b` copy-paste and `attach_current_thread()` + local frame; fixed `octree.rs`
  `allocate_branch` using `.len()`, bounds checks in `insert`, and `merge` guards; fixed `algo.rs` `log2` clamping and
  leaf voxel emission; fixed `buoyancy.rs` using `-scene.gravity`; fixed `applyForce` lever-arm precision at ±30M;
  fixed `addChunk`/`changeBlock`/`removeChunk` octree cleanup; replaced `todo!()` in `collider.rs` and accurate
  `compute_local_bounding_sphere`.

## Updating to a new Sable version

1. Diff the new upstream `sable_rapier/src/main/rust` against the version this copy was taken from and port the
   changes listed above.
2. Regenerate `core/src/main/resources/natives/ad_astranautics/sable_rapier_jni.txt` from the new `Rapier3D` class
   (`javap -p -s`: every `native` method as `name(descriptor)`), and update the Sable `versionRange` in
   `neoforge.mods.toml`.
3. `gradlew build` compiles the library for the build machine; other platforms come from CI (`.github/workflows`)
   or `natives/prebuilt/`.
