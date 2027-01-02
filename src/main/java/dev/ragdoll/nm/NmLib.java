package dev.ragdoll.nm;

import com.sun.jna.Library;
import com.sun.jna.Pointer;

/**
 * JNA binding of the Delirium Physics C API (crates/delirium-sdk/include/delirium_physics.h,
 * GPL-3.0, https://github.com/PVCPC/delirium-physics). Only the calls this mod uses.
 * NM space: Z up, right handed, metres; quaternions x y z w.
 */
public interface NmLib extends Library {
    int nm_version();
    int nm_detached_contacts_supported();
    int nm_static_impacts_supported();
    int nm_item_world_version();
    Pointer nm_item_world_create();
    void nm_item_world_destroy(Pointer world);
    int nm_item_world_add(Pointer world, int id, float[] state, float[] parts, int count, float mass, float restitution);
    void nm_item_world_remove(Pointer world, int id);
    void nm_item_world_block(Pointer world, long block, float[] boxes, int count, float friction, float restitution);
    int nm_item_world_set_movers(Pointer world, float[] boxes, int count);
    void nm_item_world_set_mover_collision(Pointer world, int id, int enabled);
    void nm_item_world_input(Pointer world, int id, float vx, float vy, float vz, float buoyancy, float drag);
    void nm_item_world_step(Pointer world);
    int nm_item_world_read(Pointer world, int id, float[] out);
    float nm_item_world_ray(Pointer world, int id, float[] ray);
    int nm_crash_report(byte[] dir);
    int nm_last_error(byte[] buf, int len);
    /** Active Ragdoll SDK 0.4.0+. Selects built-in numbers, tasks and a character, returning its base build. */
    Pointer nm_build_standalone();
    /** Your GTA IV folder, its GTAIV.exe, or (patched SDK only) a numbers file nm_export_numbers wrote. */
    int nm_unlock(byte[] exePath);
    /** Patched SDK only (feat/numbers-file): writes the unlocked numbers to a small local file. */
    int nm_export_numbers(byte[] outPath);
    int nm_init(byte[] xrtPath);
    int nm_load_task_params(byte[] path);
    int nm_part_name(int i, byte[] buf, int len);

    Pointer nm_world_create();
    /** Playroom farm cow. Local Z-up metres, one owned native animal per live host or corpse. */
    Pointer nm_cow_create(float yaw);
    void nm_cow_destroy(Pointer cow);
    int nm_cow_hit(Pointer cow, int part, float x, float y, float z, float damage);
    int nm_cow_step(Pointer cow, Pointer world, float targetX, float targetY);
    int nm_cow_frames(Pointer cow, float[] data, int capacity);
    int nm_world_set_scale(Pointer w, float scale);
    void nm_world_destroy(Pointer w);
    int nm_world_add_floor(Pointer w, float x, float y, float z, float half);
    int nm_world_set_walls(Pointer w, float[] boxes, int count);
    int nm_world_set_mesh(Pointer w, int id, float[] positions, int vertices, int[] triangles, int count, byte[] materials);
    int nm_world_raycast(Pointer w, float[] from, float[] direction, float length, float[] distance, float[] normal);
    /** Moving boxes: 13 floats each (centre, quaternion x y z w, half size, velocity), set before each step. */
    int nm_set_surface(int material, float friction, float elasticity);
    int nm_world_set_boxes(Pointer w, float[] boxes, int count);
    int nm_world_set_box_kinds(Pointer w, int[] kinds, int count);
    void nm_set_step_limit(int on);

    Pointer nm_build_load(byte[] path);
    void nm_build_destroy(Pointer b);
    int nm_build_part_count(Pointer b);
    int nm_build_part_info(Pointer b, int i, float[] mass, float[] radius, float[] half, int[] parent);
    Pointer nm_build_fit_sized(Pointer base, float[] joints, int mode);
    int nm_build_set_head(Pointer b, float raise, float grow);
    int nm_build_set_weight(Pointer b, float kg);
    float nm_build_get_weight(Pointer b);
    float nm_build_get_scale(Pointer b);
    int nm_build_tune(Pointer b, int tries);
    int nm_tune_file(byte[] path);
    int nm_build_part_frame(Pointer b, int i, float[] pos, float[] rot);

    Pointer nm_agent_create(Pointer build, float[] pos, float yaw, float seed);
    void nm_agent_destroy(Pointer a);
    int nm_agent_step(Pointer a, Pointer w, float dt);
    int nm_agent_get_part_transform(Pointer a, int part, float[] position, float[] rotation);
    int nm_agent_get_part_transforms(Pointer a, float[] out, int parts);
    int nm_agent_set_part_state(Pointer a, int i, float[] pos, float[] rot, float[] vel, float[] angvel);
    int nm_agent_set_part_states(Pointer a, float[] states, int parts);
    int nm_agent_get_part_contact(Pointer a, int part);
    int nm_agent_is_resting(Pointer a, Pointer w);
    int nm_agent_set_water(Pointer a, Pointer w, float level);
    int nm_agent_in_water(Pointer a);
    int nm_agent_get_com(Pointer a, float[] pos, float[] vel);
    int nm_agent_get_part_velocity(Pointer a, int part, float[] vel, float[] angvel);
    int nm_agent_leash(Pointer a, int part, float[] point, float[] anchor, float length);
    int nm_agent_unleash(Pointer a, int part);
    int nm_agent_apply_impulse(Pointer a, int i, float[] at, float[] impulse);
    int nm_agent_apply_push(Pointer a, float[] at, float[] impulse);
    int nm_agent_add_velocity(Pointer a, float[] dv);
    int nm_agent_aim_hit(Pointer a, float[] from, float[] dir, float[] point);
    int nm_agent_raycast(Pointer a, float[] from, float[] to, float[] point, float[] normal);
    float nm_agent_get_joint_angle(Pointer a, int i, float[] angles);
    int nm_agent_get_joint(Pointer a, int i, int[] parent, float[] pivot, float[] frame, float[] limits, float[] armature);
    int nm_agent_recentre_joint(Pointer a, int i);

    int nm_msg_send_text(Pointer a, Pointer w, String line);
    int nm_agent_set_override(Pointer a, String behaviour, String param, float value);
    int nm_agent_set_strength(Pointer a, float k);
    int nm_agent_keyframe(Pointer a, String mask, int on);
    int NM_PARTIAL_OFF = 0, NM_PARTIAL_UPPER = 2;
    int nm_agent_partial(Pointer a, int mode);
    int nm_agent_partial_state(Pointer a);
    int nm_agent_hold(Pointer a, String mask, float stiffness, float damping, float opposeGravity);
    int nm_agent_follow(Pointer a, String mask, float weight);

    int nm_agent_is_balancing(Pointer a);
    int nm_agent_has_fallen(Pointer a);
    int nm_agent_is_settled(Pointer a);
    int nm_agent_is_dead(Pointer a);
    int nm_agent_set_dead(Pointer a, int dead);
    int nm_agent_should_get_up(Pointer a, float after);
    float nm_agent_get_lying(Pointer a, float[] head, int[] faceUp);
    int nm_agent_task_running(Pointer a);
    int nm_agent_task_stop(Pointer a);
    int nm_agent_check(Pointer a, byte[] buf, int len);
    int nm_agent_feedback_count(Pointer a);
    int nm_agent_feedback_get(Pointer a, int i, byte[] buf, int len, int[] slot, float[] value);

    void nm_set_headshot_kills(int enabled);
    int nm_agent_task_shot(Pointer a, Pointer w, String set, int part, float[] at, float[] dir, float health);
    int nm_agent_task_shot_force(Pointer a, Pointer w, String set, int part, float[] at, float[] dir, float health, float force);
    int nm_agent_task_shotgun(Pointer a, Pointer w, String set, float[] hits, int count, float health, float force);
    int nm_agent_task_balance(Pointer a, Pointer w, String set, float[] look);
    int nm_agent_task_melee_hit(Pointer a, Pointer w, float[] at, float[] impulse, float[] head, int passive);
    int nm_agent_task_flinch(Pointer a, Pointer w, String set, float[] from);
    int nm_agent_task_explosion(Pointer a, Pointer w, float[] at, float radius, float speed);
    int nm_agent_task_relax(Pointer a, float stiffness, float damping);
    int nm_agent_task_high_fall(Pointer a, Pointer w, String set, int player);
    int nm_agent_task_catch_fall(Pointer a, String set);
    int nm_agent_task_grab(Pointer a, Pointer w, float[] left, float[] right, float hold);
    int nm_agent_task_on_fire(Pointer a, Pointer w, float health);
    int nm_agent_set_on_fire(Pointer a, int burning, float health);
    int nm_agent_is_burning(Pointer a);
    int nm_agent_task_brace(Pointer a, Pointer w, String set);
    int nm_agent_task_brace_control(Pointer a, Pointer w, float[] car, float[] hit, float[] look);
    int nm_agent_car_hit(Pointer a, Pointer w, float health, int agility, int playerDriver, float[] damage, int[] box);
    int nm_agent_take_static_impact(Pointer a, float health, int[] part, float[] out);
    int nm_agent_set_stick(Pointer a, int on, float x, float y, float camera);
    int NM_XR_WINDMILL = 1, NM_XR_ARMS_OUT = 256;
    int nm_agent_set_reactions(Pointer a, int bits);

    int nm_rig_joints(int bones, int[] parents, float[] rest, int[] map, float[] joints);
    int nm_rig_check(int bones, int[] parents, float[] rest, int[] map, byte[] buf, int len);
    int nm_rig_part_for_name(String name);
    Pointer nm_rig_create(Pointer a, int bones, int[] parents, float[] rest, int[] map);
    void nm_rig_destroy(Pointer r);
    int nm_rig_pose(Pointer r, Pointer a, float[] out);
    int nm_rig_take(Pointer r, Pointer a, float[] now, float[] before, float dt);
    int nm_rig_incoming(Pointer r, Pointer a, float[] now);
    int nm_agent_sever(com.sun.jna.Pointer a,com.sun.jna.Pointer w,int part,float[] kick,float[] spin);
    int nm_agent_is_severed(com.sun.jna.Pointer a,int part);
}
