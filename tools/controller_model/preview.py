"""
Draws the model of generate.py without the game, for working on it: a sheet of views by day and at night, and
frames of the animations.

    python tools/controller_model/preview.py <out.png> [deploy|working]

Orthographic, flat shading per face like Minecraft's (the top bright, the sides darker), nearest texels. At night
everything is dark but the glowing pixels. Uses generate.py's own description of the model, in Minecraft's space,
so what it shows is what the game shows if generate.py converts right.
"""
import math
import os
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(__file__))
import generate  # noqa: E402

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}


def corners(side, frm, to):
    """The corners of a face as its image shows them: top-left, top-right, bottom-right, bottom-left"""
    x0, y0, z0 = frm
    x1, y1, z1 = to
    return {
        "north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
        "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
        "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }[side]


def rotation(rx, ry, rz):
    def m(axis, a):
        c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
        if axis == 0:
            return [[1, 0, 0], [0, c, -s], [0, s, c]]
        if axis == 1:
            return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
        return [[c, -s, 0], [s, c, 0], [0, 0, 1]]

    def mul(a, b):
        return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    # GeckoLib turns around z, then y, then x (the last turn of the pose stack applies first)
    return mul(m(2, rz), mul(m(1, ry), m(0, rx)))


def sample(frames, time):
    if not frames:
        return None

    def vec(v):
        return v["vector"] if isinstance(v, dict) else v
    keys = sorted((float(t), vec(v)) for t, v in frames.items())
    if time <= keys[0][0]:
        return keys[0][1]
    for (t0, v0), (t1, v1) in zip(keys, keys[1:]):
        if t0 <= time <= t1:
            f = (time - t0) / (t1 - t0) if t1 > t0 else 1
            return [a + (b - a) * f for a, b in zip(v0, v1)]
    return keys[-1][1]


def render(bones, cubes, painted, view=(-1, 0.75, -1), night=False, pose=None, time=0.0, scale=10, size=(260, 420),
           hidden=()):
    by_name = {b.name: b for b in bones}
    pose = pose or {}

    def hidden_bone(name):
        while name:
            if name in hidden:
                return True
            name = by_name[name].parent
        return False

    def transform(name, p):
        while name:
            bone = by_name[name]
            channels = pose.get(name, {})
            r = sample(channels.get("rotation"), time) or [0, 0, 0]
            rest = bone.rotation or [0, 0, 0]
            s = sample(channels.get("scale"), time) or [1, 1, 1]
            t = sample(channels.get("position"), time) or [0, 0, 0]
            q = [(p[i] - bone.pivot[i]) * s[i] for i in range(3)]
            m = rotation(rest[0] + r[0], rest[1] + r[1], rest[2] + r[2])
            q = [sum(m[i][j] * q[j] for j in range(3)) for i in range(3)]
            p = [q[i] + bone.pivot[i] + t[i] for i in range(3)]
            name = bone.parent
        return p

    # the camera looks from [view] at the middle of the rack
    d = [-v for v in view]
    n = math.sqrt(sum(v * v for v in d))
    d = [v / n for v in d]
    right = [d[1] * 0 - d[2] * 1, d[2] * 0 - d[0] * 0, d[0] * 1 - d[1] * 0]
    n = math.sqrt(sum(v * v for v in right))
    right = [v / n for v in right]
    up = [right[1] * d[2] - right[2] * d[1], right[2] * d[0] - right[0] * d[2], right[0] * d[1] - right[1] * d[0]]
    centre = (8, 16, 8)

    def project(p):
        q = [p[i] - centre[i] for i in range(3)]
        return (size[0] / 2 + scale * sum(q[i] * right[i] for i in range(3)),
                size[1] / 2 - scale * sum(q[i] * up[i] for i in range(3)),
                -sum(q[i] * d[i] for i in range(3)))

    image = Image.new("RGBA", size, (14, 15, 18, 255) if night else (52, 56, 62, 255))
    pix = image.load()
    depth = [[-1e9] * size[0] for _ in range(size[1])]
    for cube in cubes:
        if hidden_bone(cube.bone):
            continue
        for side in cube.faces:
            _, _, w, h, face = painted[(id(cube), side)]
            # back faces are not drawn
            normal = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}[side]
            pts = [project(transform(cube.bone, c)) for c in corners(side, cube.frm, cube.to)]
            uvs = [(0, 0), (w, 0), (w, h), (0, h)]
            for tri in ((0, 1, 2), (0, 2, 3)):
                a, b, c = (pts[i] for i in tri)
                ta, tb, tc = (uvs[i] for i in tri)
                area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
                if area <= 1e-9:
                    continue
                xs = (a[0], b[0], c[0])
                ys = (a[1], b[1], c[1])
                for py in range(max(0, int(min(ys))), min(size[1] - 1, int(max(ys)) + 1) + 1):
                    for px in range(max(0, int(min(xs))), min(size[0] - 1, int(max(xs)) + 1) + 1):
                        qx, qy = px + 0.5, py + 0.5
                        w0 = ((b[0] - qx) * (c[1] - qy) - (b[1] - qy) * (c[0] - qx)) / area
                        w1 = ((c[0] - qx) * (a[1] - qy) - (c[1] - qy) * (a[0] - qx)) / area
                        w2 = 1 - w0 - w1
                        if w0 < 0 or w1 < 0 or w2 < 0:
                            continue
                        z = w0 * a[2] + w1 * b[2] + w2 * c[2]
                        if z <= depth[py][px]:
                            continue
                        u = w0 * ta[0] + w1 * tb[0] + w2 * tc[0]
                        v = w0 * ta[1] + w1 * tb[1] + w2 * tc[1]
                        tx, ty = min(face.w - 1, max(0, int(u))), min(face.h - 1, max(0, int(v)))
                        color = face.px[ty][tx]
                        lit = face.glow[ty][tx]
                        shade = 1.0 if lit and night else SHADE[side] * (0.13 if night else 1.0)
                        depth[py][px] = z
                        pix[px, py] = (int(color[0] * shade), int(color[1] * shade), int(color[2] * shade), 255)
            del normal
    return image


def main():
    out = sys.argv[1]
    mode = sys.argv[2] if len(sys.argv) > 2 else "views"
    bones, cubes = generate.build()
    painted = generate.paint_faces(cubes, generate.Atlas(generate.ATLAS))
    anims = generate.animations()
    if mode == "views":
        shots = [("front left", dict(view=(-1, 0.7, -1))), ("front right", dict(view=(1, 0.7, -1))),
                 ("back right", dict(view=(1, 0.7, 1))), ("night", dict(view=(-1, 0.7, -1), night=True)),
                 ("no top half", dict(view=(-1, 0.7, -1), hidden=("upper",)))]
    else:
        length, _, pose = anims[mode]
        steps = 8
        shots = [("%s %.2fs" % (mode, length * i / (steps - 1)), dict(pose=pose, time=length * i / (steps - 1), view=(-1, 0.7, -1),
                                                                       night=mode == "working"))
                 for i in range(steps)]
    tiles = [(label, render(bones, cubes, painted, **kw)) for label, kw in shots]
    w, h = tiles[0][1].size
    sheet = Image.new("RGBA", (w * len(tiles), h + 16), (30, 30, 30, 255))
    draw = ImageDraw.Draw(sheet)
    for i, (label, tile) in enumerate(tiles):
        sheet.paste(tile, (i * w, 16))
        draw.text((i * w + 4, 2), label, fill=(230, 230, 230))
    sheet.save(out)


if __name__ == "__main__":
    main()
