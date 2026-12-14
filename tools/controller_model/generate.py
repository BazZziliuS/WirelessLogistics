"""
Generates the GeckoLib model of the Logistics Controller: a logistics rack two blocks tall.

    python tools/controller_model/generate.py

Writes into src/main/resources/assets/wirelesslogistics:
    geo/block/logistics_controller.geo.json
    textures/block/logistics_controller.png            (the atlas)
    textures/block/logistics_controller_glowmask.png   (what glows in the dark, GeckoLib's AutoGlowingGeoLayer)
    animations/block/logistics_controller.animation.json
    textures/block/controller_particle.png             (the breaking particles)

The look follows Mekanism: neutral grey steel with a little noise, a dark outline around each panel, a lighter bevel
on its top and left, rivets, vent slits, a yellow and black hazard band on the plinth. Colour is only in what glows:
two-tone dashed rings around the ports, the LEDs of the drive bays, the screen, the edge strips.

Everything here is in Minecraft's own space, in pixels: x to the east, y up, z to the south, the block from 0 to 16
(the rack from 0 to 32 high), the front (the screen) to the north. GeckoLib's bedrock format mirrors x, turns the up
and down faces and flips the signs of some rotations: [geo] and [convert_animations] convert. Every face is a whole
number of pixels, so every pixel of the texture is one pixel of the model.
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "wirelesslogistics")
NAME = "logistics_controller"
ATLAS = 128

# ---------------------------------------------------------------------------------------------------------------------
# Palette, taken from Mekanism's textures (digital miner, electrolytic separator, ports_led, leds)

# a little lighter than Mekanism's own: GeckoLib lights the model like an entity, its sides come out darker than a block's
OUTLINE = 0x36
STEEL = 0x66
STEEL_HI = 0x76
STEEL_LO = 0x58
RECESS = 0x2A
DARK = 0x20
RAIL = 0x92
RAIL_HI = 0xAC
HAZARD = (0xCA, 0xA8, 0x4E)

# glowing: a light and a dark tone, dashed like Mekanism's port rings
ITEMS = ((0x64, 0xD1, 0x7E), (0x32, 0x95, 0x4E))
ENERGY = ((0xE8, 0xC4, 0x5A), (0x9C, 0x7C, 0x2C))
FLUID = ((0x64, 0xD1, 0xC7), (0x32, 0x95, 0x91))
CHEMICAL = ((0x74, 0xA6, 0xF2), (0x3A, 0x5E, 0xA8))
ACCENT = ((0x5C, 0xC8, 0xFF), (0x2A, 0x7C, 0xB8))  # the mod's blue: edge strips, the emitter
SCREEN_BG = (0x0E, 0x1C, 0x2C)
SCREEN_GRID = (0x14, 0x27, 0x3C)
SCREEN_LINK = (0x2C, 0x80, 0xB4)
SCREEN_NODE = (0x3E, 0x6C, 0x8C)
SCREEN_TEXT = (0x7C, 0xD8, 0xFF)
PACKET = (0xE0, 0xF8, 0xFF)


def grey(level):
    level = max(0, min(255, int(level)))
    return level, level, level


class Face:
    """The pixels of one face, as seen from outside: row 0 at the top (for the top face: the north edge), column 0
    at the viewer's left. [glow] marks the pixels that light up in the dark."""

    def __init__(self, w, h, seed):
        self.w, self.h = w, h
        self.px = [[grey(STEEL)] * w for _ in range(h)]
        self.glow = [[False] * w for _ in range(h)]
        self.random = random.Random(seed)

    def set(self, x, y, color, glow=False):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y][x] = color if isinstance(color, tuple) else grey(color)
            self.glow[y][x] = glow

    def rect(self, x0, y0, x1, y1, color, glow=False):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, color, glow)

    def noisy(self, x0, y0, x1, y1, level, spread=3):
        """Steel: Mekanism's metal is never one flat grey"""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, level + self.random.randint(-spread, spread))

    def frame(self, x0, y0, x1, y1, color, glow=False):
        self.rect(x0, y0, x1, y0, color, glow)
        self.rect(x0, y1, x1, y1, color, glow)
        self.rect(x0, y0, x0, y1, color, glow)
        self.rect(x1, y0, x1, y1, color, glow)

    def dashed(self, x0, y0, x1, y1, tones):
        """A glowing ring of two alternating tones around a rectangle, like Mekanism's ports"""
        cells = [(x, y0) for x in range(x0, x1 + 1)] + [(x1, y) for y in range(y0 + 1, y1 + 1)] + \
                [(x, y1) for x in range(x1 - 1, x0 - 1, -1)] + [(x0, y) for y in range(y1 - 1, y0, -1)]
        for i, (x, y) in enumerate(cells):
            self.set(x, y, tones[i % 2], True)


# ---------------------------------------------------------------------------------------------------------------------
# Painters: (face) -> None. A face is created with the size of the side of the cube, the painter draws on it.

def panel(rivets=True, vents=0, base=STEEL):
    """Mekanism's panel: a dark outline, a bevel lighter at the top and left, darker at the bottom and right"""
    def paint(f):
        f.noisy(0, 0, f.w - 1, f.h - 1, base)
        if f.w >= 3 and f.h >= 3:
            f.frame(0, 0, f.w - 1, f.h - 1, OUTLINE)
            f.rect(1, 1, f.w - 2, 1, STEEL_HI)
            f.rect(1, 1, 1, f.h - 2, STEEL_HI)
            f.rect(1, f.h - 2, f.w - 2, f.h - 2, STEEL_LO)
            f.rect(f.w - 2, 2, f.w - 2, f.h - 2, STEEL_LO)
        if rivets and f.w >= 8 and f.h >= 8:
            for x, y in ((2, 2), (f.w - 3, 2), (2, f.h - 3), (f.w - 3, f.h - 3)):
                f.set(x, y, 0x34)
        if vents:
            # horizontal slits in the middle, each with a lit lip under it
            top = (f.h - vents * 2) // 2
            for i in range(vents):
                y = top + i * 2
                f.rect(3, y, f.w - 4, y, RECESS)
                f.rect(3, y + 1, f.w - 4, y + 1, STEEL_HI)
    return paint


def flat(level, spread=2):
    def paint(f):
        f.noisy(0, 0, f.w - 1, f.h - 1, level, spread)
    return paint


def rim(level=STEEL):
    """A thin side: a light top line over the steel"""
    def paint(f):
        f.noisy(0, 0, f.w - 1, f.h - 1, level)
        f.rect(0, 0, f.w - 1, 0, STEEL_HI)
        if f.h >= 3:
            f.rect(0, f.h - 1, f.w - 1, f.h - 1, OUTLINE)
    return paint


def plinth_front(f):
    f.noisy(0, 0, f.w - 1, f.h - 1, 0x4C)
    # the hazard band, Mekanism's digital miner: a two row checker of yellow and black
    for x in range(2, f.w - 2):
        for y in range(f.h):
            f.set(x, y, HAZARD if (x + y) % 2 == 0 else DARK)


def plinth_side(f):
    f.noisy(0, 0, f.w - 1, f.h - 1, 0x4C)
    f.rect(0, 0, f.w - 1, 0, STEEL_HI)
    f.rect(0, f.h - 1, f.w - 1, f.h - 1, OUTLINE)


def cabinet_front(f):
    """Around the drive bays: the panel, with the dark bay well where they slide in"""
    panel(rivets=False)(f)
    f.rect(2, 1, f.w - 3, f.h - 2, RECESS)
    for y in range(3, f.h - 1, 3):
        f.rect(2, y, f.w - 3, y, DARK)


def bay_front(f):
    """A drive bay: a steel drawer with a grip on the left and a dark socket for its LED on the right"""
    f.noisy(0, 0, f.w - 1, f.h - 1, 0x70)
    f.rect(0, 0, f.w - 1, 0, 0x82)
    f.rect(0, f.h - 1, f.w - 1, f.h - 1, 0x56)
    f.rect(1, 0, 3, f.h - 1, 0x4C)
    f.rect(2, 0, 2, f.h - 1, 0x34)
    f.rect(f.w - 4, 0, f.w - 2, f.h - 1, DARK)


def led(tones):
    def paint(f):
        for x in range(f.w):
            for y in range(f.h):
                f.set(x, y, tones[(x + y) % 2], True)
    return paint


def port_face(tones):
    """A port: a steel bezel, a glowing dashed ring, a dark mouth"""
    def paint(f):
        f.noisy(0, 0, f.w - 1, f.h - 1, 0x70)
        f.frame(0, 0, f.w - 1, f.h - 1, OUTLINE)
        f.dashed(1, 1, f.w - 2, f.h - 2, tones)
        f.rect(2, 2, f.w - 3, f.h - 3, DARK)
        f.set(2, 2, RECESS)
    return paint


def waist_side(f):
    """The ledge between the cabinet and the top: steel with a glowing strip"""
    f.noisy(0, 0, f.w - 1, f.h - 1, STEEL)
    f.rect(0, 0, f.w - 1, 0, STEEL_HI)
    for x in range(2, f.w - 2):
        f.set(x, f.h - 1, ACCENT[0] if x % 4 else ACCENT[1], True)
    f.set(1, f.h - 1, OUTLINE)
    f.set(f.w - 2, f.h - 1, OUTLINE)


def waist_top(f):
    """Seen only when the top half is missing: a closed hatch"""
    panel(rivets=True)(f)
    f.frame(3, 3, f.w - 4, f.h - 4, OUTLINE)
    f.rect(4, 4, f.w - 5, 4, STEEL_HI)
    f.rect(f.w // 2, 4, f.w // 2, f.h - 5, OUTLINE)


def post(glow_col):
    """A corner post of light steel; the column at the corner carries a glowing strip"""
    def paint(f):
        f.noisy(0, 0, f.w - 1, f.h - 1, RAIL, 4)
        f.rect(0, 0, f.w - 1, 0, RAIL_HI)
        f.rect(0, f.h - 1, f.w - 1, f.h - 1, 0x6E)
        if glow_col is not None:
            for y in range(1, f.h - 1):
                f.set(glow_col, y, ACCENT[0] if y % 3 else ACCENT[1], True)
    return paint


def monitor_front(f):
    """The screen: the node graph of the controller, glowing on dark blue, in a steel bezel"""
    f.noisy(0, 0, f.w - 1, f.h - 1, 0x74)
    f.frame(0, 0, f.w - 1, f.h - 1, OUTLINE)
    for y in range(1, f.h - 1):
        for x in range(1, f.w - 1):
            f.set(x, y, SCREEN_GRID if (x % 2 == 0 and y % 2 == 0) else SCREEN_BG, True)
    # a title bar
    f.rect(1, 1, f.w - 2, 1, (0x16, 0x34, 0x4C), True)
    f.rect(2, 1, 4, 1, SCREEN_TEXT, True)
    f.set(f.w - 3, 1, ITEMS[0], True)

    # three nodes: a coloured header over a body, and the links between them
    def node(x, y, w, header):
        f.rect(x, y, x + w - 1, y, header, True)
        f.rect(x, y + 1, x + w - 1, y + 1, SCREEN_NODE, True)
    node(2, 3, 2, ITEMS[0])
    node(7, 3, 3, ENERGY[0])
    node(4, 6, 3, FLUID[0])
    f.rect(4, 4, 6, 4, SCREEN_LINK, True)
    f.set(8, 5, SCREEN_LINK, True)
    f.set(7, 6, SCREEN_LINK, True)
    f.set(8, 6, SCREEN_LINK, True)


def monitor_back(f):
    panel(rivets=True, vents=2)(f)


def body_side(f):
    panel(rivets=True, vents=3)(f)


def cap_top(f):
    panel(rivets=True)(f)
    # the emitter sits in a ring
    cx, cy = (f.w - 1) / 2, (f.h - 1) / 2
    for y in range(f.h):
        for x in range(f.w):
            if 3.0 <= math.hypot(x - cx, y - cy) < 4.0:
                f.set(x, y, OUTLINE)


def glow_solid(tones):
    def paint(f):
        for y in range(f.h):
            for x in range(f.w):
                f.set(x, y, tones[(x + y) % 2], True)
    return paint


def mast(f):
    f.noisy(0, 0, f.w - 1, f.h - 1, RAIL, 4)
    for y in range(0, f.h, 2):
        f.rect(0, y, f.w - 1, y, 0x6E)


# ---------------------------------------------------------------------------------------------------------------------
# The model, in Minecraft's space

class Bone:
    def __init__(self, name, parent=None, pivot=(8, 0, 8), rotation=None):
        self.name, self.parent, self.pivot, self.rotation = name, parent, pivot, rotation


class Cube:
    def __init__(self, bone, frm, to, faces):
        self.bone, self.frm, self.to, self.faces = bone, frm, to, faces

    def size(self):
        return [self.to[i] - self.frm[i] for i in range(3)]


SIDES = ("north", "south", "east", "west")


def faces(**kw):
    """Painters per face; "sides" stands for the four sides, "all" for every face"""
    out = {}
    if "all" in kw:
        for side in SIDES + ("up", "down"):
            out[side] = kw["all"]
    if "sides" in kw:
        for side in SIDES:
            out[side] = kw["sides"]
    for side in SIDES + ("up", "down"):
        if side in kw:
            out[side] = kw[side]
    return out


def column(side, frm, to, value):
    """The image column of a side face that shows the given x (north, south) or z (east, west) pixel"""
    if side == "north":
        return to[0] - value - 1
    if side == "south":
        return value - frm[0]
    if side == "east":
        return to[2] - value - 1
    return value - frm[2]


# the drive bays: the bottom y of each and the colour of its LED, from the bottom up
BAYS = [(3, CHEMICAL), (6, FLUID), (9, ENERGY), (12, ITEMS)]


def build():
    bones = [
        Bone("root"),
        Bone("plinth", "root"),
        Bone("cabinet", "root"),
        Bone("ports", "cabinet", (8, 8, 8)),
        Bone("waist", "root"),
        # everything of the top half: hidden when the top half is missing (see ControllerBlockRenderer)
        Bone("upper", "root", (8, 16.5, 8)),
        Bone("frame", "upper", (8, 17, 8)),
        Bone("monitor", "upper", (8, 22.5, 1)),
        Bone("packet", "monitor", (8, 22.5, 0)),
        Bone("emitter", "upper", (8, 28, 8)),
        Bone("ring", "emitter", (8, 29.5, 8)),
        Bone("tip", "emitter", (8, 31, 8)),
    ]
    for i, (y, _) in enumerate(BAYS):
        bones.append(Bone("bay%d" % i, "cabinet", (8, y + 1, 1)))
        bones.append(Bone("led%d" % i, "bay%d" % i, (5.5, y + 1, 0)))

    port_sides = dict(up=flat(0x6E), down=flat(0x4C))
    cubes = [
        Cube("plinth", (0, 0, 0), (16, 2, 16), faces(sides=plinth_side, north=plinth_front, up=panel(), down=flat(0x40))),
        Cube("cabinet", (1, 2, 1), (15, 15, 15), faces(north=cabinet_front, south=panel(), east=panel(), west=panel())),
        # ports: items to the west, energy to the east, fluids and chemicals at the back
        Cube("ports", (0, 5, 5), (1, 11, 11), faces(west=port_face(ITEMS), north=rim(), south=rim(), **port_sides)),
        Cube("ports", (15, 5, 5), (16, 11, 11), faces(east=port_face(ENERGY), north=rim(), south=rim(), **port_sides)),
        Cube("ports", (2, 5, 15), (8, 11, 16), faces(south=port_face(FLUID), east=rim(), west=rim(), **port_sides)),
        Cube("ports", (8, 5, 15), (14, 11, 16), faces(south=port_face(CHEMICAL), east=rim(), west=rim(), **port_sides)),
        Cube("waist", (0, 15, 0), (16, 17, 16), faces(sides=waist_side, up=waist_top, down=flat(0x46))),
        # the top: the body, four corner posts, the cap
        Cube("frame", (2, 17, 3), (14, 27, 14), faces(north=flat(RECESS), east=body_side, west=body_side, south=monitor_back)),
        Cube("frame", (1, 27, 1), (15, 28, 15), faces(sides=rim(), up=cap_top, down=flat(0x46))),
        Cube("monitor", (2, 18, 0), (14, 27, 2), faces(north=monitor_front, east=rim(0x6A), west=rim(0x6A), up=flat(0x6E), down=flat(0x4C))),
        # the packet that runs along the first link of the screen (image column 4, row 4: x 9..10, y 22..23)
        Cube("packet", (9, 22, -0.02), (10, 23, -0.02), faces(north=glow_solid((PACKET, PACKET)))),
        Cube("emitter", (6, 28, 6), (10, 29, 10), faces(sides=rim(), up=panel(rivets=False))),
        Cube("emitter", (7, 29, 7), (9, 31, 9), faces(sides=mast)),
        Cube("ring", (5, 29, 5), (11, 30, 6), faces(all=glow_solid(ACCENT))),
        Cube("ring", (5, 29, 10), (11, 30, 11), faces(all=glow_solid(ACCENT))),
        Cube("ring", (5, 29, 6), (6, 30, 10), faces(all=glow_solid(ACCENT))),
        Cube("ring", (10, 29, 6), (11, 30, 10), faces(all=glow_solid(ACCENT))),
        Cube("tip", (7, 31, 7), (9, 32, 9), faces(all=glow_solid(((0xD8, 0xF4, 0xFF), ACCENT[0])))),
    ]
    # corner posts: the glowing strip runs down the outer corner
    for x0 in (1, 13):
        for z0 in (1, 13):
            frm, to = (x0, 17, z0), (x0 + 2, 27, z0 + 2)
            west_post, north_post = x0 == 1, z0 == 1
            paints = {}
            for side in SIDES:
                outward = {"west": west_post, "east": not west_post, "north": north_post, "south": not north_post}[side]
                if not outward:
                    paints[side] = post(None)
                    continue
                if side in ("north", "south"):
                    corner = x0 if west_post else x0 + 1
                else:
                    corner = z0 if north_post else z0 + 1
                paints[side] = post(column(side, frm, to, corner))
            cubes.append(Cube("frame", frm, to, paints))
    for i, (y, tones) in enumerate(BAYS):
        cubes.append(Cube("bay%d" % i, (3, y, 0), (13, y + 2, 1), faces(north=bay_front, up=flat(0x74), down=flat(0x4C), east=rim(), west=rim())))
        # the LED: a plane just in front of the bay's dark socket (image columns 6..8 of the bay are x 4..7)
        cubes.append(Cube("led%d" % i, (4, y, -0.02), (7, y + 2, -0.02), faces(north=led(tones))))
    return bones, cubes


def face_size(side, size):
    sx, sy, sz = size
    if side in ("north", "south"):
        return sx, sy
    if side in ("east", "west"):
        return sz, sy
    return sx, sz


class Atlas:
    """Shelf packing with a one pixel gutter that repeats the edge of each face, so faces never bleed into each other"""

    def __init__(self, size):
        self.size = size
        self.image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.mask = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.x, self.y, self.row = 1, 1, 0
        self.cache = {}

    def place(self, face):
        key = (tuple(map(tuple, face.px)), tuple(map(tuple, face.glow)))
        if key in self.cache:
            return self.cache[key]
        if self.x + face.w + 1 > self.size:
            self.x, self.y, self.row = 1, self.y + self.row + 2, 0
        if self.y + face.h + 1 > self.size:
            raise RuntimeError("the atlas is full")
        x0, y0 = self.x, self.y
        for gy in range(-1, face.h + 1):
            for gx in range(-1, face.w + 1):
                sx = min(max(gx, 0), face.w - 1)
                sy = min(max(gy, 0), face.h - 1)
                color = face.px[sy][sx] + (255,)
                self.image.putpixel((x0 + gx, y0 + gy), color)
                if face.glow[sy][sx]:
                    self.mask.putpixel((x0 + gx, y0 + gy), color)
        self.x += face.w + 2
        self.row = max(self.row, face.h)
        self.cache[key] = (x0, y0)
        return x0, y0


def paint_faces(cubes, atlas):
    """Paints every face into the atlas: (cube, side) -> (u, v, w, h, face)"""
    painted = {}
    seed = 0
    for cube in cubes:
        for side, painter in cube.faces.items():
            w, h = face_size(side, cube.size())
            w, h = max(1, int(round(w))), max(1, int(round(h)))
            seed += 1
            face = Face(w, h, seed * 7919)
            painter(face)
            u, v = atlas.place(face)
            painted[(id(cube), side)] = (u, v, w, h, face)
    return painted


def geo(bones, cubes, painted):
    """GeckoLib's bedrock geometry: x mirrored, the block centred on x and z"""
    out = []
    for bone in bones:
        entry = {"name": bone.name, "pivot": [8 - bone.pivot[0], bone.pivot[1], bone.pivot[2] - 8]}
        if bone.parent:
            entry["parent"] = bone.parent
        if bone.rotation:
            entry["rotation"] = [-bone.rotation[0], -bone.rotation[1], bone.rotation[2]]
        boxes = []
        for cube in cubes:
            if cube.bone != bone.name:
                continue
            size = cube.size()
            uv = {}
            for side in cube.faces:
                u, v, w, h, _ = painted[(id(cube), side)]
                if side in ("up", "down"):
                    # GeckoLib turns these faces half a turn: give them reversed, like Blockbench does
                    uv[side] = {"uv": [u + w, v + h], "uv_size": [-w, -h]}
                else:
                    uv[side] = {"uv": [u, v], "uv_size": [w, h]}
            boxes.append({"origin": [8 - cube.frm[0] - size[0], cube.frm[1], cube.frm[2] - 8], "size": size, "uv": uv})
        if boxes:
            entry["cubes"] = boxes
        out.append(entry)
    return {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": "geometry." + NAME,
                "texture_width": ATLAS,
                "texture_height": ATLAS,
                "visible_bounds_width": 2,
                "visible_bounds_height": 3,
                "visible_bounds_offset": [0, 1, 0],
            },
            "bones": out,
        }],
    }


# ---------------------------------------------------------------------------------------------------------------------
# Animations, in Minecraft's space too (converted like the geometry)

def k(vector, easing=None):
    return {"vector": vector, "easing": easing} if easing else vector


def hold(times_values):
    """Keyframes that jump: each value holds until the next one (GeckoLib interpolates, so two keys per jump)"""
    out = {}
    previous = None
    for t, value in times_values:
        if previous is not None and t > 0:
            out["%.2f" % (t - 0.01)] = previous
        out["%.2f" % t] = value
        previous = value
    return out


def animations():
    deploy = {
        # the top rises out of the ledge (folded up inside it, under its top face)
        "upper": {"scale": {"0.0": [1, 0, 1], "0.1": [1, 0, 1], "0.6": k([1, 1, 1], "easeOutBack")}},
        # the screen switches on like an old tube: a line that opens up
        "monitor": {"scale": {"0.0": [1, 0, 1], "0.55": [1, 0, 1], "0.65": [1, 0.12, 1], "0.95": k([1, 1, 1], "easeOutBack")}},
        "packet": {"scale": hold([(0.0, [0, 0, 0]), (1.0, [1, 1, 1])])},
        # the ports push out
        "ports": {"scale": {"0.0": [0.85, 1, 0.85], "0.6": [0.85, 1, 0.85], "0.9": k([1, 1, 1], "easeOutBack")}},
        # the emitter comes up and its ring unfolds, the tip flashes
        "emitter": {"position": {"0.0": [0, -3, 0], "1.3": [0, -3, 0], "1.7": k([0, 0, 0], "easeOutCubic")}},
        "ring": {"scale": {"0.0": [0, 1, 0], "1.5": [0, 1, 0], "1.85": k([1, 1, 1], "easeOutBack")}},
        "tip": {"scale": {"0.0": [1, 1, 1], "1.8": [1, 1, 1], "1.88": [1.6, 1.6, 1.6], "2.0": [1, 1, 1]}},
    }
    # the drive bays slide out one after the other, each LED lights when its bay is out
    for i in range(len(BAYS)):
        start = 0.85 + i * 0.12
        deploy["bay%d" % i] = {"position": {"0.0": [0, 0, 1.5], "%.2f" % start: [0, 0, 1.5], "%.2f" % (start + 0.25): k([0, 0, 0], "easeOutBack")}}
        deploy["led%d" % i] = {"scale": hold([(0.0, [0, 0, 0]), (round(start + 0.3, 2), [1, 1, 1])])}

    working = {
        "ring": {"rotation": {"0.0": [0, 0, 0], "4.0": [0, -360, 0]}},
        "tip": {"scale": {"0.0": [1, 1, 1], "2.0": k([1.25, 1.25, 1.25], "easeInOutSine"), "4.0": k([1, 1, 1], "easeInOutSine")}},
        # a packet runs along the link on the screen, from the green node to the yellow one
        "packet": {"position": hold([(0.0, [0, 0, 0]), (0.5, [-1, 0, 0]), (1.0, [-2, 0, 0]), (1.5, [-2, 0, 0]), (2.0, [0, 0, 0]),
                                     (2.5, [-1, 0, 0]), (3.0, [-2, 0, 0]), (3.5, [-2, 0, 0]), (4.0, [0, 0, 0])])},
    }
    # the LEDs blink, each in its own rhythm: busy drives
    patterns = [[0.0, 0.7, 0.9, 2.2, 2.4, 3.1, 3.3], [0.0, 1.3, 1.5, 3.6, 3.8], [0.0, 0.4, 0.6, 1.9, 2.1, 2.9, 3.1], [0.0, 2.6, 2.8]]
    for i, times in enumerate(patterns):
        keys = []
        on = True
        for t in times:
            keys.append((t, [1, 1, 1] if on else [0, 0, 0]))
            on = not on
        keys.append((4.0, [1, 1, 1]))
        working["led%d" % i] = {"scale": hold(keys)}
    return {"deploy": (2.0, False, deploy), "working": (4.0, True, working)}


def convert_animations(anims):
    def channel(name, frames):
        out = {}
        for t, value in frames.items():
            vector = value["vector"] if isinstance(value, dict) else value
            if name == "rotation":
                vector = [-vector[0], -vector[1], vector[2]]
            elif name == "position":
                vector = [-vector[0], vector[1], vector[2]]
            out[t] = {"vector": vector, "easing": value["easing"]} if isinstance(value, dict) else vector
        return out

    result = {}
    for name, (length, loop, bones) in anims.items():
        entry = {"animation_length": length, "bones": {
            bone: {ch: channel(ch, frames) for ch, frames in channels.items()} for bone, channels in bones.items()}}
        if loop:
            entry["loop"] = True
        result[name] = entry
    return {"format_version": "1.8.0", "animations": result, "geckolib_format_version": 2}


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        json.dump(data, out, indent=2)
        out.write("\n")


def particle():
    f = Face(16, 16, 1)
    panel(rivets=True, vents=3)(f)
    image = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), f.px[y][x] + (255,))
    return image


def main():
    bones, cubes = build()
    atlas = Atlas(ATLAS)
    painted = paint_faces(cubes, atlas)
    write_json(os.path.join(ASSETS, "geo", "block", NAME + ".geo.json"), geo(bones, cubes, painted))
    write_json(os.path.join(ASSETS, "animations", "block", NAME + ".animation.json"), convert_animations(animations()))
    textures = os.path.join(ASSETS, "textures", "block")
    atlas.image.save(os.path.join(textures, NAME + ".png"))
    atlas.mask.save(os.path.join(textures, NAME + "_glowmask.png"))
    particle().save(os.path.join(textures, "controller_particle.png"))
    print("atlas used up to row", atlas.y + atlas.row, "of", ATLAS)


if __name__ == "__main__":
    main()
