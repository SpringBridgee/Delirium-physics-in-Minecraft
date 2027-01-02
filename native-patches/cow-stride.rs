// GPL-3.0-only. Included in Playroom's horse_ours module.
// Adapt the paired leg phases and start-up ramp from horse_object::step_object
// to the articulated controller. These are muscle targets, never body poses.
struct Stride {
    velocity: Vec3,
    offsets: [Vec3; 4],
    swing: [bool; 4],
}

impl Horse {
    fn cow_stride(&mut self, fr: &[Transform], up: Vec3, dt: f32) -> Option<Stride> {
        if self.walk == Vec3::ZERO {
            self.waddle = 0.0;
            self.obj_amp = 0.0;
            self.stride_speed = 0.0;
            return None;
        }
        let forward = (fr[super::SHOULDERS].translation - fr[super::PELVIS].translation)
            .with_z(0.0).normalize_or_zero();
        let right = forward.cross(Vec3::Z);
        let target = self.walk.dot(forward).max(0.0);
        self.stride_speed += (target - self.stride_speed).clamp(-5.0 * dt, 5.0 * dt);
        let speed = self.stride_speed;
        let trot = ((speed - 1.1) / 0.7).clamp(0.0, 1.0);
        let hz = 1.33 + trot * 0.42;
        let air = 0.36 + trot * 0.07;
        self.obj_amp = (self.obj_amp + dt * 4.0).min(1.0);
        self.waddle = (self.waddle + hz * dt).fract();

        // Right hind, left hind, right fore, left fore. Each foreleg follows
        // the same-side hind leg at a walk, pairing diagonally at a trot.
        let lead = 0.13 * (1.0 - trot);
        let phases = [0.0, 0.5, 0.5 - lead, 1.0 - lead];
        let half = (speed * (1.0 - air) / (2.0 * hz)).clamp(0.09, 0.36) * 0.9;
        let side = (up.dot(right) * -1.1).clamp(-0.17, 0.17);
        let mut swing = [false; 4];
        let offsets = std::array::from_fn(|i| {
            let cycle = (self.waddle + 1.0 - phases[i]).fract();
            swing[i] = cycle < air;
            let (sweep, lift) = if swing[i] {
                let s = cycle / air;
                (2.0 * s * s * (3.0 - 2.0 * s) - 1.0, (std::f32::consts::PI * s).sin())
            } else {
                // Move the supporting foot back in body space as the hip passes it.
                (1.0 - 2.0 * (cycle - air) / (1.0 - air), 0.0)
            };
            let x = sweep * half * self.obj_amp;
            let y = lift * 0.16 * self.obj_amp;
            let stance = if i % 2 == 0 { 0.14 } else { -0.14 };
            let length = if i < 2 { 0.88 } else { 0.72 };
            forward * x + right * (stance + side) - Vec3::Z * (length - y)
        });
        Some(Stride { velocity: forward * speed, offsets, swing })
    }

    // Like Playroom's stayUpright, distribute a bounded roll/pitch torque
    // across the trunk. Do not prop up a fall, an airborne cow or a hit.
    fn balance_stride(&self, torque: &mut [Vec3], up: Vec3, height: f32) {
        if up.z <= 0.85 || !LEGS.iter().any(|l| self.doll.touch[l[2]] & 0x20 != 0) {
            return;
        }
        let omega = self.doll.vel(MID).1.with_z(0.0);
        let correction = (up.cross(Vec3::Z) * 6.0 - omega * 1.35).clamp_length_max(4.0);
        super::spread(torque, correction * self.doll.mass() * height);
    }

    fn stride_targets(&self, fr: &[Transform], base: &[Quat], pose: &mut [Quat], stride: &Stride) {
        for (i, &[upper, lower, hoof]) in LEGS.iter().enumerate() {
            let part = &self.build.parts[upper];
            let parent = part.parent.unwrap_or(MID);
            let hip = fr[upper].transform_point(part.anchor);
            // Playroom's reach() solves both hinges and the hip in the current
            // parent frame. The same solver drives stance and swing.
            if let Some(q) = self.reach(i, base, fr[parent].rotation, hip, hip + stride.offsets[i]) {
                pose[upper] = q[0];
                pose[lower] = q[1];
                pose[hoof] = q[2];
            }
        }
    }
}
