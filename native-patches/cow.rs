// GPL-3.0-only. Included in the simulation-only Playroom horse module.
// Positions use the unscaled NmWorld frame (metres, Z up), local to each cow.
use crate::{NmWorld, NM_E_ARG, NM_E_STATE, fail, put3, put4};

// Playroom's "ours" support/step controller hands off to step_rdr2 on
// loss of balance. Keep these options local to the SDK, never set process env.
mod settings {
    pub fn var_os(_: &str) -> Option<String> { None }
    pub fn var(name: &str) -> Result<String, ()> {
        Ok(match name {
            "HORSE_BRAIN" => "ours",
            "HORSE_OURSRELAX" => "0",
            "HORSE_OURSHIP" => "0.35",
            "HORSE_OURSMS" => "2.5",
            "HORSE_OURSL" => "1.5",
            _ => return Err(()),
        }.to_owned())
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn nm_cow_create(yaw: f32) -> *mut Horse {
    if !yaw.is_finite() { return std::ptr::null_mut(); }
    let cow = rdr2frag::Frag::from_text(include_str!("farm_cow.txt"))
        .and_then(|fr| Horse::new(fr, Vec3::ZERO, yaw));
    match cow {
        Ok(mut h) => {
            h.animal = 1;
            h.body = 3;
            h.rdr2 = true;
            h.hold = false;
            h.held = false;
            Box::into_raw(Box::new(h))
        }
        Err(e) => {
            fail(NM_E_STATE, e);
            std::ptr::null_mut()
        }
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_cow_destroy(ptr: *mut Horse) {
    if !ptr.is_null() { drop(unsafe { Box::from_raw(ptr) }); }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_cow_hit(ptr: *mut Horse, part: i32, x: f32, y: f32, z: f32, damage: f32) -> i32 {
    let Some(h) = (unsafe { ptr.as_mut() }) else { return NM_E_ARG };
    let v = Vec3::new(x, y, z);
    if !(0..26).contains(&part) || !v.is_finite() || !damage.is_finite() { return NM_E_ARG; }
    let k = part as usize;
    h.obj_amp = 0.0;
    h.stride_speed = 0.0;
    h.waddle = 0.0;
    h.walk = Vec3::ZERO;
    // Interrupt a Playroom get-up before applying the contact to the same doll.
    if h.held {
        h.rise = None;
        h.hold = false;
        h.held = false;
        h.doll.unpin();
    }
    if damage < 0.0 { h.dead = true; }
    let at = h.doll.frames().nth(k).unwrap().translation;
    let impulse = v.clamp_length_max(3.0) * h.doll.mass();
    // A blocky limb covers several tiny links. Bound the local share for a
    // light link and transmit the rest through the trunk.
    let local = impulse.clamp_length_max(6.0 * h.doll.mass_inertia(k).0);
    let mid = h.doll.frames().nth(MID).unwrap().translation;
    h.doll.impulse(MID, mid, impulse - local);
    h.hit(k, at, local, damage.max(0.0));
    0
}

// Three 60 Hz Playroom substeps per Minecraft tick. The caller supplies only
// navigation intent. The native controller owns contacts, balance and recovery.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_cow_step(ptr: *mut Horse, world: *const NmWorld, x: f32, y: f32) -> i32 {
    let (Some(h), Some(w)) = (unsafe { (ptr.as_mut(), world.as_ref()) }) else { return NM_E_ARG };
    let wanted = Vec3::new(x, y, 0.0);
    if !wanted.is_finite() { return NM_E_ARG; }
    for _ in 0..3 {
        // Playroom pins every link during its staged get-up. Applying the
        // previous fall's drive to a fully pinned rig can leave the SDK at
        // the last crouch frame. Sample those same keys while all links are
        // pinned. A hit or a disappearing floor interrupts this phase.
        if let Some(rise) = &h.rise {
            let mid = h.doll.frames().nth(MID).unwrap().translation;
            let support = w.0.ground(mid.with_z(rise.ground + 0.35), 0.65);
            if support.is_some() && !h.dead {
                h.walk = Vec3::ZERO;
                h.think(&w.0, 1.0 / 60.0, &w.1, &[]);
                for (k, f) in h.pose.iter().enumerate() {
                    h.doll.set_body(k, f.translation, f.rotation, Vec3::ZERO, Vec3::ZERO);
                }
                if h.rise.is_none() {
                    // Clear cached impulses/contacts from the lying position.
                    // Playroom's remake preserves all current link transforms.
                    h.remake();
                    h.anchor = [None; 4];
                    h.kept = Default::default();
                }
                continue;
            }
            h.rise = None;
            h.held = false;
            h.hold = false;
            h.ours_down = true;
            h.doll.unpin();
        }
        let grounded = LEGS.iter().any(|l| h.doll.touch[l[2]] & 0x20 != 0);
        let moving = h.standing() && h.rise.is_none() && wanted.length_squared() > 0.001;
        h.walk = if moving { wanted.clamp_length_max(1.9) } else { Vec3::ZERO };
        if !h.standing() || h.ours_down {
            h.stride_speed = 0.0;
            h.obj_amp = 0.0;
            h.waddle = 0.0;
        }
        // Shorten the last stride on a normal stop. Impacts clear stride_speed
        // immediately so the legs never continue their drive through a hit.
        if !moving && h.stride_speed > 0.0 {
            h.stride_speed = (h.stride_speed - 6.0 / 60.0).max(0.0);
            let pelvis = h.doll.frames().nth(PELVIS).unwrap().translation;
            let chest = h.doll.frames().nth(SHOULDERS).unwrap().translation;
            h.walk = (chest - pelvis).with_z(0.0).normalize_or_zero() * h.stride_speed;
        }
        if moving && grounded {
            let pelvis = h.doll.frames().nth(PELVIS).unwrap().translation;
            let chest = h.doll.frames().nth(SHOULDERS).unwrap().translation;
            let forward = (chest - pelvis).with_z(0.0).normalize_or_zero();
            let side = Vec3::Z.cross(forward);
            let angle = h.walk.dot(side).atan2(h.walk.dot(forward));
            // Steering is a horizontal couple about Z. No vertical drive or
            // roll correction from the navigation layer.
            let yaw_rate = h.doll.vel(MID).1.z;
            let limit = 1.5 + (angle.abs() - 0.8).clamp(0.0, 1.5);
            let steer = (angle * 2.8 - yaw_rate).clamp(-limit, limit);
            let turn = side * steer * h.doll.mass() * (1.5 / 60.0);
            h.doll.impulse(SHOULDERS, chest, turn);
            h.doll.impulse(PELVIS, pelvis, -turn);
        }
        h.step(&w.0, 1.0 / 60.0, &w.1, &[]);
    }
    0
}

// 26 tuples of (position, orientation xyzw, joint pivot), then torso up,
// support height, COM velocity, foot contact mask, standing and rising flags.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_cow_frames(ptr: *const Horse, out: *mut f32, count: i32) -> i32 {
    let Some(h) = (unsafe { ptr.as_ref() }) else { return NM_E_ARG };
    if out.is_null() || count < 270 { return NM_E_ARG; }
    for (k, f) in h.doll.frames().enumerate() {
        if !f.translation.is_finite() || !f.rotation.is_finite() { return NM_E_STATE; }
        unsafe {
            put3(out.add(k*10), f.translation);
            put4(out.add(k*10+3), f.rotation);
            put3(out.add(k*10+7), f.transform_point(h.build.parts[k].anchor));
            if k == MID { put3(out.add(260), f.rotation * h.stand); }
        }
    }
    let floor = h.capsules().iter().map(|c| c.0.z.min(c.1.z) - c.2).fold(f32::MAX, f32::min);
    let mask = LEGS.iter().enumerate().fold(0, |m, (i, l)| m | (((h.doll.touch[l[2]] & 0x20 != 0) as u32) << i));
    unsafe {
        *out.add(263) = floor;
        put3(out.add(264), h.doll.com().1);
        *out.add(267) = mask as f32;
        *out.add(268) = h.standing() as i32 as f32;
        *out.add(269) = h.rise.is_some() as i32 as f32;
    }
    0
}
