#!/usr/bin/env python3
"""Generate Minecart Mania's icon: a minecart barrelling down a lit powered rail,
seen inventory-style from above and to the side, sparks spraying back off its
wheels and speed streaks trailing behind it on a clear sky.

The cart is the vanilla minecart model built box by box from its own entity
texture's UVs, the rail is vanilla's powered rail, switched on.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow, the same
script generated art approach as the rest of the suite. Deterministic: re-running produces
identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the sprite is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))




OUT = os.path.join(HERE, "src/main/resources/assets/minecart-mania-justfatlard/icon.png")

SIZE = 128
SKY = (0x78, 0xA7, 0xFF, 0xFF)
OUTLINE = (0x1B, 0x1E, 0x24, 0xFF)
STREAK = (0xF4, 0xF8, 0xFF, 0xFF)
STREAK_DIM = (0xC4, 0xD8, 0xFF, 0xFF)
SPARK_HOT = (0xFF, 0xFB, 0xD8, 0xFF)
SPARK = (0xFF, 0xD8, 0x3A, 0xFF)
SPARK_COOL = (0xF0, 0x7A, 0x18, 0xFF)

# Inventory lighting: top full, the face toward the viewer's left a little
# darker, the face toward the right darker again.
TOP, LEFT, RIGHT = 1.0, 0.82, 0.64


class Scene:
    """An inventory-style isometric view, measured in texels: x runs down and
    to the right (the way the train travels), z down and to the left, y up.
    One texel is K pixels across and K/2 down per step along the ground."""

    def __init__(self, k, ox, oy):
        self.k, self.ox, self.oy = k, ox, oy
        self.px = [[SKY] * SIZE for _ in range(SIZE)]
        self.mask = [[0] * SIZE for _ in range(SIZE)]

    def project(self, x, y, z):
        return (self.ox + (x - z) * self.k, self.oy + (x + z) * self.k / 2 - y * self.k)

    def vec(self, x, y, z):
        return ((x - z) * self.k, (x + z) * self.k / 2 - y * self.k)

    def face(self, tex, tu, tv, w, h, origin, u, v, shade, tag=1):
        """Map the w x h texel patch at (tu, tv) onto the face whose top-left
        corner is origin, u stepping one texel right along the patch and v one
        texel down it. Every pixel takes the texel under its centre."""
        ox, oy = self.project(*origin)
        ax, ay = self.vec(*u)
        bx, by = self.vec(*v)
        det = ax * by - ay * bx
        if abs(det) < 1e-9:
            return
        xs = [ox, ox + ax * w, ox + bx * h, ox + ax * w + bx * h]
        ys = [oy, oy + ay * w, oy + by * h, oy + ay * w + by * h]
        for py in range(max(0, int(min(ys)) - 1), min(SIZE, int(max(ys)) + 2)):
            for px in range(max(0, int(min(xs)) - 1), min(SIZE, int(max(xs)) + 2)):
                dx, dy = px + 0.5 - ox, py + 0.5 - oy
                s = (dx * by - dy * bx) / det
                t = (ax * dy - ay * dx) / det
                if 0 <= s < w and 0 <= t < h:
                    c = tex[tv + int(t)][tu + int(s)]
                    if c[3] < 128:
                        continue
                    self.px[py][px] = tuple(min(255, int(ch * shade + 0.5)) for ch in c[:3]) + (255,)
                    self.mask[py][px] = tag

    def outline(self, tag):
        """A one-pixel dark rim round everything drawn with this tag, so grey
        iron does not melt into grey rail or pale sky."""
        edge = []
        for y in range(SIZE):
            for x in range(SIZE):
                if self.mask[y][x] == tag:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < SIZE and 0 <= ny < SIZE and self.mask[ny][nx] == tag:
                        edge.append((x, y))
                        break
        for x, y in edge:
            self.px[y][x] = OUTLINE
            self.mask[y][x] = tag


def rail_tile(scene, rail, x):
    """One block of powered rail lying along x, z 0..16."""
    scene.face(rail, 0, 0, 16, 16, (x, 0, 16), (0, 0, -1), (1, 0, 0), TOP, tag=2)


def minecart(scene, cart, x, y=0, tag=3):
    """The vanilla minecart model, cut from its own UVs (entity/minecart):
    a 20 x 16 x 2 floor with four 8-high walls standing on it, the walls'
    riveted faces outside and their dark panelled faces in, the floor's dark
    panel up. Boxes go back to front so the near walls cover the far ones."""
    f = scene.face
    # floor
    f(cart, 24, 12, 20, 16, (x, y + 2, 0), (1, 0, 0), (0, 0, 1), TOP, tag)
    f(cart, 2, 10, 20, 2, (x, y + 2, 16), (1, 0, 0), (0, -1, 0), LEFT, tag)
    f(cart, 22, 12, 2, 16, (x + 20, y + 2, 16), (0, -1, 0), (0, 0, -1), RIGHT, tag)
    top = y + 10
    # back wall (the trailing end), seen from inside
    f(cart, 2, 2, 16, 8, (x + 2, top, 16), (0, 0, -1), (0, -1, 0), RIGHT, tag)
    f(cart, 0, 2, 2, 8, (x, top, 16), (1, 0, 0), (0, -1, 0), LEFT, tag)
    f(cart, 2, 0, 16, 2, (x, top, 16), (0, 0, -1), (1, 0, 0), TOP, tag)
    # far side wall, seen from inside
    f(cart, 2, 2, 16, 8, (x + 2, top, 2), (1, 0, 0), (0, -1, 0), LEFT, tag)
    f(cart, 2, 0, 16, 2, (x + 2, top, 0), (1, 0, 0), (0, 0, 1), TOP, tag)
    # near side wall, riveted outside
    f(cart, 20, 2, 16, 8, (x + 2, top, 16), (1, 0, 0), (0, -1, 0), LEFT, tag)
    f(cart, 2, 0, 16, 2, (x + 2, top, 14), (1, 0, 0), (0, 0, 1), TOP, tag)
    # front wall, riveted outside
    f(cart, 20, 2, 16, 8, (x + 20, top, 16), (0, 0, -1), (0, -1, 0), RIGHT, tag)
    f(cart, 18, 2, 2, 8, (x + 18, top, 16), (1, 0, 0), (0, -1, 0), LEFT, tag)
    f(cart, 2, 0, 16, 2, (x + 18, top, 16), (0, 0, -1), (1, 0, 0), TOP, tag)


# Sparks thrown back off a wheel where it grinds the rail: white at the
# contact (#), yellow, then orange as they fly back and cool. One cell is one
# texel of the scene.
SPRAY = [
    "....o.....y.....",
    ".o.....y........",
    "......y..yy.....",
    "...o.y.yyYYWW...",
    "o..y..yyYYWWW#..",
    "....o.yy.YYW....",
    "..o....y..y.....",
    "......o...o.....",
]
SPRAY_COLOURS = {"#": SPARK_HOT, "W": SPARK_HOT, "Y": SPARK, "y": SPARK, "o": SPARK_COOL}


def spray(scene, wx, carts):
    """Sparks off the near wheel at x = wx, drawn behind the cart."""
    sx, sy = scene.project(wx, 0, 16)
    sx, sy, k = int(sx), int(sy), scene.k
    cy, cx = next((r, line.index("#")) for r, line in enumerate(SPRAY) if "#" in line)
    for r, line in enumerate(SPRAY):
        for c, ch in enumerate(line):
            if ch == ".":
                continue
            for dy in range(k):
                for dx in range(k):
                    x = sx + k * (c - cx) + dx
                    y = sy + k * (r - cy) + dy - k // 2
                    if 0 <= x < SIZE and 0 <= y < SIZE and scene.mask[y][x] not in carts:
                        scene.px[y][x] = SPRAY_COLOURS[ch]


def streak(scene, x, y, length, thick):
    """A speed line parallel to the track, two pixels along for one up, over
    sky only so it passes behind whatever it meets; its tail fades."""
    for i in range(length):
        for t in range(thick):
            px, py = x - i, y - i // 2 + t
            if 0 <= px < SIZE and 0 <= py < SIZE and scene.mask[py][px] == 0:
                scene.px[py][px] = STREAK if i < length * 3 // 4 else STREAK_DIM


K = 3                     # pixels per texel across; one scale for the whole scene
TRAILS = ((-3, 10, 2, 34), (-3, 4, -2, 26))   # streaks off the cart's back: x, y, z, length
STREAKS = ((127, 12, 30),)                     # a streak in the open sky ahead: px, py, length
WHEELS = (6.5, 16.5)      # where the axle marks on the floor's edge sit, in texels


def build_icon():
    cart = vanilla("entity/minecart/minecart.png")
    rail = vanilla("block/powered_rail_on.png")
    # The cart spans x 0..20, z 0..16, y 0..10: centre it, a little low, so
    # the track runs corner to corner and the sky above it holds the streaks.
    xmin, xmax = -16 * K, 20 * K
    ymin, ymax = -10 * K, 36 * K / 2
    scene = Scene(K, round(64 - (xmin + xmax) / 2), round(64 - (ymin + ymax) / 2) + 4)
    for x in range(-96, 160, 16):
        rail_tile(scene, rail, x)
    scene.outline(2)
    minecart(scene, cart, 0, tag=3)
    scene.outline(3)
    for wx, wy, wz, n in TRAILS:
        px, py = scene.project(wx, wy, wz)
        streak(scene, int(px), int(py), n, K)
    for x, y, n in STREAKS:
        streak(scene, x, y, n, K)
    for wx in WHEELS:
        spray(scene, wx, (3,))
    return scene.px


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
