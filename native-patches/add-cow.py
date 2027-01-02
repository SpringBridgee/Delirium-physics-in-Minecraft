"""Add the Playroom quadruped to a patched 0.4.0 SDK source tree, offline.
Usage: py add-cow.py <patched SDK root> <Delirium 0.9.3 source root>
"""
import hashlib
from pathlib import Path
import re
import sys
from xml.etree import ElementTree

sdk, upstream = map(Path, sys.argv[1:])
room = upstream / 'crates/delirium-room/src'
out = sdk / 'crates/delirium-sdk/src'
hashes = {
    'horse.rs': 'd40756614b1937836de971cbb3fc72c531a545926c912d0de4524a30720ba798',
    'horse_rdr2.rs': 'a5088514e2dee8d7d665e6367a685af3602d4f6d2e5676ea737795c88fec116f',
    'horse_ours.rs': '12b649f9cd8e7750578c4512794324444fc124b3a0192a9fcc83003066a20ec5',
    'rdr2frag.rs': '8989b0555cec7a97709adb9929729ce856cd46373883b39e193befdab5f0d2e6',
    'horse_body/farm_cow.txt': 'de4153d664bdbeb9425cbba2dca9e26dbd9f8d3094bd886b1fc578c8bf9fa3f3',
    'horse_body/horse.xml': 'e61669d7f2786b8777a33cee46bf84bcba365fb29a4ca3edadbb7bbf6492b5d4',
}


def read(name):
    data = (room / name).read_bytes().replace(b'\r\n', b'\n')
    if hashlib.sha256(data).hexdigest() != hashes[name]:
        raise SystemExit(f'Unexpected Playroom input: {name}')
    return data.decode()


def write(name, data):
    if name in ('horse.rs', 'horse_ours.rs', 'horse_rdr2.rs'):
        data = data.replace('std::env::var', 'crate::horse::settings::var')
    (out / name).write_bytes(data.replace('use bevy::prelude::*;', 'use delirium::prelude::*;').encode())


def without(text, start, end):
    left = text.index(start)
    return text[:left] + text[text.index(end, left):]


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise SystemExit(f'Expected one Playroom hook for {old!r}')
    return text.replace(old, new)


sources = {name: read(name) for name in hashes}
# Retain only numeric constraint inputs used by Horse::new. No XML, graphics,
# game archive reader, Playroom console, imported objects or script VM in the DLL.
fields = re.findall(r'n\("(\w+)"\)\?', sources['horse.rs'].split('fn read_xml(')[1].split('fn room(')[0])
joints = []
for joint in ElementTree.fromstring(sources['horse_body/horse.xml']).iter('threedof'):
    values = [float(joint.findtext(key)) for key in fields]
    child, parent, a, b, c, d, e, f, strength, spring, damping, lean, twist = values
    joints.append(f'XmlJoint {{ child: {int(child)+1}, parent: {int(parent)}, limits: [({a},{b}),({c},{d}),({e},{f})], '
                  f'muscle: [{strength},{spring},{damping}], caps: [{lean},{twist}] }}')
if len(joints) != 22:
    raise SystemExit('Invalid quadruped joint set')
write('cow_joints.rs', 'vec![\n' + ',\n'.join(joints) + '\n]\n')
write('farm_cow.txt', sources['horse_body/farm_cow.txt'])
frag = without(sources['rdr2frag.rs'], 'pub const BUILT_IN_XML', 'impl Link {')
write('rdr2frag.rs', frag)
horse = sources['horse.rs']
horse = horse[:horse.index('#[derive(Component)]')] + '\nfn live() -> bool { true }\n'
horse = without(horse, '    pub fn task(', '    pub fn saddle(')
horse = without(horse, 'fn field(', 'struct XmlJoint')
horse = without(horse, 'fn read_xml(', 'fn room(')
horse = horse.replace('xml: &str, fr:', 'fr:').replace('read_xml(xml)?', 'include!("cow_joints.rs")')
horse = without(horse, '#[path = "horse_object.rs"]', 'use bevy::')
horse = without(horse, '        if crate::animal_fit::object(self.animal) {', '        if self.ours_down')
horse = without(horse, '        let (stiff, lock) = if crate::animal_fit', '        if std::env::var_os("HORSE_NONET")')
horse = horse.replace(' && !crate::animal_fit::object(self.animal)', '')
horse = without(horse, '        if crate::animal_fit::object(self.animal) {', '        if self.rdr2 && !self.dead')
horse = replace_once(horse, 'obj_way: f32,', 'stride_speed: f32,')
horse = replace_once(horse, 'obj_way: 1.0,', 'stride_speed: 0.0,')
write('horse.rs', horse + '\ninclude!("cow.rs");\n')
brain = sources['horse_rdr2.rs']
brain = without(brain, '    pub fn message(', '\n}\n')
brain = without(brain, '        if crate::animal_fit::look(', '        for i in 0..4 {')
brain = without(brain, '        if let Ok(dir) = std::env::var("HORSE_STANDPOSE")', '        if let Some(f) = std::env::var("HORSE_FIT")')
brain = without(brain, '        if let Ok(dir) = std::env::var("HORSE_NEUTRAL_OUT")', '        if c.tr && std::env::var_os("HORSE_FK")')
brain = without(brain, '    static NET:', '\n}\nfn net_run').replace('fn net() -> Option<&\'static Vec<f32>> {', 'fn net() -> Option<&\'static Vec<f32>> { None')
brain = replace_once(brain, '} else if soft.is_some_and(|i| LEGS[i].contains(&k)) {',
                     '''} else if self.walk != Vec3::ZERO && LEGS.iter().any(|l| l[0] == k) {
                (ls * 1.25, ld)
            } else if soft.is_some_and(|i| LEGS[i].contains(&k)) {''')
write('horse_rdr2.rs', brain)
# Keep the Playroom balance controller, stance torque distribution, joint
# solver and uncommanded catch steps. Only request strides while navigating.
ours = sources['horse_ours.rs']
ours = replace_once(ours, 'self.plan_step(&mut o, &fr, &hooves, com, vel, unit, &planted, dt);',
                    '''let stride = self.cow_stride(&fr, up, dt);
        if let Some(stride) = &stride {
            o.step = None;
            o.pair = None;
            planted.retain(|&i| !stride.swing[i]);
        } else {
            self.plan_step(&mut o, &fr, &hooves, com, vel, unit, &planted, dt);
        }''')
ours = replace_once(ours, 'if !planted.contains(&i) && o.air[i]',
                    'if stride.as_ref().is_none_or(|s| !s.swing[i]) && !planted.contains(&i) && o.air[i]')
ours = replace_once(ours, 'k_centre * (mid - com) - d(k_centre) * vel',
                    'k_centre * (mid - com) - d(k_centre) * (vel - stride.as_ref().map_or(Vec3::ZERO, |s| s.velocity))')
ours = replace_once(ours, 'self.kept.force = force;',
                    '''if stride.is_some() { self.balance_stride(&mut torque, up, o.height); }
        self.kept.force = force;''')
ours = replace_once(ours, 'self.ours_drive(&pose, ks, most, dt,',
                    '''if let Some(s) = &stride { self.stride_targets(&fr, &o.pose, &mut pose, s); }
        self.ours_drive(&pose, if stride.is_some() { LEG_STIFF } else { ks }, most, dt,''')
write('cow-stride.rs', Path(__file__).with_name('cow-stride.rs').read_text(encoding='utf8'))
write('horse_ours.rs', ours + '\ninclude!("cow-stride.rs");\n')
write('cow.rs', Path(__file__).with_name('cow.rs').read_text(encoding='utf8'))
lib = (out / 'lib.rs').read_text(encoding='utf8')
if 'mod horse;' not in lib:
    write('lib.rs', lib + '\n#[allow(dead_code)] mod rdr2frag;\n#[allow(dead_code, unused_imports)] mod horse;\n')
