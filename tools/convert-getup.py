"""Offline converter for CMU subject 140, Bruce Hahne's 2010 BVH conversion.

Run python tools/convert-getup.py PATH_TO_140 from the repository root.
Requires NumPy and SciPy only on the conversion machine. See THIRD_PARTY.md.
"""
import hashlib
import sys
from pathlib import Path

import numpy as np
from scipy.interpolate import PchipInterpolator
from scipy.spatial.transform import Rotation, Slerp

# Pinned inputs. Trim the idle lead-in and the actor settling back into a crouch.
# Each row marks the opening, weight transfer, supported squat, push and upright.
TAKES = {
    1: ([112, 256, 398, 482, 570], '0e877369973888a526fc9230661ab53c12cd1a20023a71e0a3abcc8c1507bbc5'),
    8: ([101, 295, 515, 594, 660], '70e80d6da7acbbf840eeb0b149715e5668dff0d18b15168d2a1ad82d3de8d30c'),
    2: ([152, 313, 492, 586, 661], '280026527779f443ad02dccf9232e914202e469d9a91908ca8561737fa7f1ed5'),
    9: ([65, 223, 438, 508, 578], 'f436f560e73b6b67d6afc179bb35d584bbfe2f95b34d5166395bcd2dccda6cc2'),
    3: ([122, 355, 609, 690, 757], '7ba705b771ab9febcfd0bac22d7fcd4039de382cfc4a92ead264ca5c6fc1bb41'),
    4: ([200, 465, 679, 766, 840], 'a35821a3ed48106a3c1867d3785d216a624207c5de315ee7e8dbadd817444cf1'),
}
BONES = ('Hips LowerBack Spine Spine1 Neck1 Head '
         'LeftArm LeftForeArm LeftHand RightArm RightForeArm RightHand '
         'LeftUpLeg LeftLeg LeftFoot RightUpLeg RightLeg RightFoot').split()
SAMPLES = 61

def read(path):
    hierarchy, frames = path.read_text().split('MOTION')
    raw = np.loadtxt(frames.strip().splitlines()[2:])
    names, stack, pos, rot = [], [], {}, {}
    for line in hierarchy.splitlines():
        args = line.split()
        if not args:
            continue
        if args[0] in ('ROOT', 'JOINT', 'End'):
            stack.append(args[1])
        if args[0] == '}':
            stack.pop()
        if args[0] == 'OFFSET':
            offset = np.array(args[1:], float)
        if args[0] == 'CHANNELS':
            assert args[-3:] == ['Zrotation', 'Yrotation', 'Xrotation']
            name = stack[-1]
            start = 3 + len(names)*3
            r = Rotation.from_euler('ZYX', raw[:, start:start+3], degrees=True)
            if names:
                parent = stack[-2]
                pos[name] = pos[parent] + rot[parent].apply(offset)
                rot[name] = rot[parent] * r
            else:
                pos[name], rot[name] = raw[:, :3], r
            names.append(name)
    assert raw.shape[1] == 3 + 3*len(names)
    return pos, rot

def convert(path, markers):
    pos, rot = read(path)
    # Retime the main effort, leaving time for the planted leg to take the load.
    t = np.linspace(0, 1, SAMPLES)
    frames = PchipInterpolator([0, .23, .44, .60, .84], markers)(np.minimum(.84, t))
    upright = markers[-1]
    # A CMU T-pose faces +Z with Y up. Our bind faces -Y with Z up.
    up = Rotation.from_euler('X', 90, degrees=True)
    left = up.apply(pos['LeftUpLeg'][upright] - pos['RightUpLeg'][upright])
    turn = Rotation.from_euler('Z', -np.arctan2(left[1], left[0]))
    to_rig = turn * up
    hip = (pos['LeftUpLeg'] + pos['RightUpLeg']) / 2
    scale = (.75 - 1.5 / 16) / (hip[upright, 1] - min(pos[n][upright, 1] for n in ('LeftFoot', 'RightFoot')))
    root = to_rig.apply(PchipInterpolator(np.arange(len(hip)), hip)(frames) - hip[upright]) * scale
    root[:, 2] += .75
    settle = np.clip((t - .65) / .35, 0, 1)
    settle = settle * settle * (3 - 2 * settle)
    result = [np.rint(root * 10000)]
    for name in BONES:
        r = rot[name]
        # Use the inserted T frame for the bind only. Correct arm spread for the
        # downward Minecraft arms, including the one-pixel shoulder-to-elbow offset.
        bind = Rotation.identity()
        if name.endswith(('Arm', 'Hand')):
            side = 1 if name.startswith('Left') else -1
            axis = r[0].apply([side, 0, 0])
            out = np.arctan2(axis[0], -axis[1])
            bind = Rotation.from_euler('Z', out - (side * np.arctan(.25) if 'Arm' in name and 'Fore' not in name else 0))
        world = to_rig * Slerp(np.arange(len(hip)), r)(frames) * r[0].inv() * bind * up.inv()
        # Take out residual twist gradually. Snap the final sample to the rig's exact bind.
        q = world.as_quat()
        q[np.sum(q * q[-1], axis=1) < 0] *= -1
        target = np.array([0., 0., 0., np.sign(q[-1, 3])])
        q = q * (1 - settle[:, None]) + target * settle[:, None]
        q /= np.linalg.norm(q, axis=1, keepdims=True)
        result.append(np.rint(q * 32767))
    packed = np.column_stack(result)
    assert np.max(np.abs(packed)) <= 32767
    return packed.astype('>i2').tobytes()


if __name__ == '__main__':
    data = bytearray(b'CMU1') + bytes([len(TAKES), SAMPLES])
    for take, (markers, digest) in TAKES.items():
        path = Path(sys.argv[1]) / f'140_{take:02d}.bvh'
        if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError(f'Unexpected BVH revision for {path.name}')
        data.append(take)
        data.extend(convert(path, markers))
    output = Path('src/main/resources/data/activeragdoll/motion/getup.cmu')
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(data)
    print(output, len(data), hashlib.sha256(data).hexdigest())
