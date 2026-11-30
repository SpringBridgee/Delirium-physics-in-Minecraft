package dev.ragdoll.nm;

import com.sun.jna.Library;
import com.sun.jna.Pointer;

public interface NmLib extends Library {
   int nm_version();

   int nm_crash_report(byte[] var1);

   int nm_last_error(byte[] var1, int var2);

   int nm_unlock(byte[] var1);

   int nm_export_numbers(byte[] var1);

   int nm_init(byte[] var1);

   int nm_load_task_params(byte[] var1);

   int nm_part_name(int var1, byte[] var2, int var3);

   Pointer nm_world_create();

   int nm_world_set_scale(Pointer var1, float var2);

   void nm_world_destroy(Pointer var1);

   int nm_world_add_floor(Pointer var1, float var2, float var3, float var4, float var5);

   int nm_world_set_walls(Pointer var1, float[] var2, int var3);

   int nm_world_set_mesh(Pointer var1, int var2, float[] var3, int var4, int[] var5, int var6, byte[] var7);

   int nm_world_set_boxes(Pointer var1, float[] var2, int var3);

   int nm_world_set_box_kinds(Pointer var1, int[] var2, int var3);

   void nm_set_step_limit(int var1);

   Pointer nm_build_load(byte[] var1);

   void nm_build_destroy(Pointer var1);

   int nm_build_part_count(Pointer var1);

   int nm_build_part_info(Pointer var1, int var2, float[] var3, float[] var4, float[] var5, int[] var6);

   Pointer nm_build_fit_sized(Pointer var1, float[] var2, int var3);

   int nm_build_set_head(Pointer var1, float var2, float var3);

   int nm_build_set_weight(Pointer var1, float var2);

   float nm_build_get_weight(Pointer var1);

   float nm_build_get_scale(Pointer var1);

   int nm_build_tune(Pointer var1, int var2);

   int nm_tune_file(byte[] var1);

   int nm_build_part_frame(Pointer var1, int var2, float[] var3, float[] var4);

   Pointer nm_agent_create(Pointer var1, float[] var2, float var3, float var4);

   void nm_agent_destroy(Pointer var1);

   int nm_agent_step(Pointer var1, Pointer var2, float var3);

   int nm_agent_get_part_transforms(Pointer var1, float[] var2, int var3);

   int nm_agent_set_part_state(Pointer var1, int var2, float[] var3, float[] var4, float[] var5, float[] var6);

   int nm_agent_set_part_states(Pointer var1, float[] var2, int var3);

   int nm_agent_get_com(Pointer var1, float[] var2, float[] var3);

   int nm_agent_get_part_velocity(Pointer var1, int var2, float[] var3, float[] var4);

   int nm_agent_apply_impulse(Pointer var1, int var2, float[] var3, float[] var4);

   int nm_agent_apply_push(Pointer var1, float[] var2, float[] var3);

   int nm_agent_add_velocity(Pointer var1, float[] var2);

   int nm_agent_aim_hit(Pointer var1, float[] var2, float[] var3, float[] var4);

   int nm_agent_raycast(Pointer var1, float[] var2, float[] var3, float[] var4, float[] var5);

   float nm_agent_get_joint_angle(Pointer var1, int var2, float[] var3);

   int nm_agent_get_joint(Pointer var1, int var2, int[] var3, float[] var4, float[] var5, float[] var6, float[] var7);

   int nm_agent_recentre_joint(Pointer var1, int var2);

   int nm_msg_send_text(Pointer var1, Pointer var2, String var3);

   int nm_agent_set_override(Pointer var1, String var2, String var3, float var4);

   int nm_agent_set_strength(Pointer var1, float var2);

   int nm_agent_keyframe(Pointer var1, String var2, int var3);

   int nm_agent_hold(Pointer var1, String var2, float var3, float var4, float var5);

   int nm_agent_follow(Pointer var1, String var2, float var3);

   int nm_agent_is_balancing(Pointer var1);

   int nm_agent_has_fallen(Pointer var1);

   int nm_agent_is_settled(Pointer var1);

   int nm_agent_is_dead(Pointer var1);

   int nm_agent_set_dead(Pointer var1, int var2);

   int nm_agent_should_get_up(Pointer var1, float var2);

   float nm_agent_get_lying(Pointer var1, float[] var2, int[] var3);

   int nm_agent_task_running(Pointer var1);

   int nm_agent_task_stop(Pointer var1);

   int nm_agent_check(Pointer var1, byte[] var2, int var3);

   int nm_agent_feedback_count(Pointer var1);

   int nm_agent_feedback_get(Pointer var1, int var2, byte[] var3, int var4, int[] var5, float[] var6);

   void nm_set_headshot_kills(int var1);

   int nm_agent_task_shot(Pointer var1, Pointer var2, String var3, int var4, float[] var5, float[] var6, float var7);

   int nm_agent_task_shot_force(Pointer var1, Pointer var2, String var3, int var4, float[] var5, float[] var6, float var7, float var8);

   int nm_agent_task_shotgun(Pointer var1, Pointer var2, String var3, float[] var4, int var5, float var6, float var7);

   int nm_agent_near_miss(Pointer agent, Pointer world, float[] from, float[] direction);

   int nm_agent_task_balance(Pointer var1, Pointer var2, String var3, float[] var4);

   int nm_agent_task_melee_hit(Pointer var1, Pointer var2, float[] var3, float[] var4, float[] var5, int var6);

   int nm_agent_task_explosion(Pointer var1, Pointer var2, float[] var3, float var4, float var5);

   int nm_agent_task_relax(Pointer var1, float var2, float var3);

   int nm_agent_task_high_fall(Pointer var1, Pointer var2, String var3, int var4);

   int nm_agent_task_catch_fall(Pointer var1, String var2);

   int nm_agent_task_grab(Pointer var1, Pointer var2, float[] var3, float[] var4, float var5);

   int nm_agent_task_on_fire(Pointer var1, Pointer var2, float var3);

   int nm_agent_set_on_fire(Pointer var1, int var2, float var3);

   int nm_agent_is_burning(Pointer var1);

   int nm_agent_task_brace(Pointer var1, Pointer var2, String var3);

   int nm_agent_task_brace_control(Pointer var1, Pointer var2, float[] var3, float[] var4, float[] var5);

   int nm_agent_car_hit(Pointer var1, Pointer var2, float var3, int var4, int var5, float[] var6, int[] var7);

   int nm_agent_set_stick(Pointer var1, int var2, float var3, float var4, float var5);

   int nm_agent_set_reactions(Pointer var1, int var2);

   int nm_rig_joints(int var1, int[] var2, float[] var3, int[] var4, float[] var5);

   int nm_rig_check(int var1, int[] var2, float[] var3, int[] var4, byte[] var5, int var6);

   int nm_rig_part_for_name(String var1);

   Pointer nm_rig_create(Pointer var1, int var2, int[] var3, float[] var4, int[] var5);

   void nm_rig_destroy(Pointer var1);

   int nm_rig_pose(Pointer var1, Pointer var2, float[] var3);

   int nm_rig_take(Pointer var1, Pointer var2, float[] var3, float[] var4, float var5);

   int nm_rig_incoming(Pointer var1, Pointer var2, float[] var3);
}
