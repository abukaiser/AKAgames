"""
The roadside for Moto Rush: trees, bushes, rocks and palms from Quaternius' CC0 Ultimate Stylized
Nature pack; houses, cabins, towers, lamps, poles, cacti, the tunnel mouth, bridges and gantries of
our own; the far hills; the road and ground textures; and materials.glb, which only lends its
materials to the road the game builds itself.
"""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
import bmesh  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402
from PIL import Image, ImageFilter  # noqa: E402

import common as C  # noqa: E402

NATURE = os.path.join(C.SRC, "nature")
TMP = os.path.join(os.environ.get("TMPDIR", "/tmp"), "moto3d_tex")
TEX = os.path.join(C.ASSETS, "tex")


# ---------------------------------------------------------------- textures

def small(name, size, mode="RGBA", fmt="PNG", tint=None, lighten=0.0):
    """A smaller copy of a pack texture, optionally tinted or lightened (for snow)."""
    os.makedirs(TMP, exist_ok=True)
    src = os.path.join(NATURE, "Textures", name)
    im = Image.open(src).convert(mode).resize((size, size), Image.LANCZOS)
    if tint is not None or lighten:
        a = np.asarray(im).astype(np.float32)
        rgb = a[..., :3]
        if tint is not None:
            g = rgb.mean(axis=2, keepdims=True)
            rgb = g * np.array(tint, np.float32)[None, None, :] * 1.6
        if lighten:
            rgb = rgb * (1 - lighten) + 255 * lighten
        a[..., :3] = np.clip(rgb, 0, 255)
        im = Image.fromarray(a.astype(np.uint8), mode)
    ext = "png" if fmt == "PNG" else "jpg"
    out = os.path.join(TMP, f"{os.path.splitext(name)[0]}_{size}{'_t' if tint else ''}{'_l' if lighten else ''}.{ext}")
    im.save(out, fmt, quality=85) if fmt == "JPEG" else im.save(out, fmt, optimize=True)
    return out


def tex_mat(name, image, alpha_clip=False, rough=0.8, double=False):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    b.inputs["Roughness"].default_value = rough
    t = nt.nodes.new("ShaderNodeTexImage")
    t.image = bpy.data.images.load(image)
    nt.links.new(t.outputs["Color"], b.inputs["Base Color"])
    if alpha_clip:
        r = nt.nodes.new("ShaderNodeMath")
        r.operation = "ROUND"
        nt.links.new(t.outputs["Alpha"], r.inputs[0])
        nt.links.new(r.outputs[0], b.inputs["Alpha"])
        m.surface_render_method = "DITHERED"
    m.use_backface_culling = not double
    return m


def noise(size, scale, seed, octaves=4):
    """Tileable value noise in 0..1."""
    rng = np.random.default_rng(seed)
    out = np.zeros((size, size), np.float32)
    amp = 1.0
    tot = 0.0
    for o in range(octaves):
        n = max(2, int(scale * (2 ** o)))
        g = rng.random((n, n)).astype(np.float32)
        im = Image.fromarray((g * 255).astype(np.uint8)).resize((size, size), Image.BICUBIC)
        # Tile: blend with a wrapped copy so the edges match.
        a = np.asarray(im).astype(np.float32) / 255
        a = (a + np.roll(a, size // 2, axis=0) + np.roll(a, size // 2, axis=1) + np.roll(np.roll(a, size // 2, 0), size // 2, 1)) / 4
        out += a * amp
        tot += amp
        amp *= 0.5
    out /= tot
    out = (out - out.min()) / (out.max() - out.min() + 1e-6)
    return out


def road_textures():
    """Asphalt and the ground beside the road for each scene, as tiling 512px images."""
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(TMP, exist_ok=True)
    rng = np.random.default_rng(7)
    S = 512
    # Asphalt: fine grey grain with darker patches and pale stones.
    n = noise(S, 6, 1) * 0.5 + noise(S, 48, 2, 2) * 0.5
    grain = rng.random((S, S)).astype(np.float32)
    v = 0.36 + (n - 0.5) * 0.12 + (grain - 0.5) * 0.1
    v[grain > 0.985] += 0.18
    img = np.stack([v, v, v * 1.02], -1)
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(os.path.join(TEX, "asphalt.jpg"), quality=86)

    def ground(name, base, var, spots=None, streak=False, seed=3):
        a = noise(S, 5, seed) * 0.6 + noise(S, 32, seed + 1, 2) * 0.4
        g = rng.random((S, S)).astype(np.float32)
        col = np.array(base, np.float32)[None, None, :] * (1 + (a[..., None] - 0.5) * var) * (1 + (g[..., None] - 0.5) * var * 0.5)
        if spots is not None:
            m = noise(S, 10, seed + 5) > 0.62
            col[m] = col[m] * 0.5 + np.array(spots, np.float32) * 0.5
        if streak:
            # Wind ripples in the sand.
            y = np.arange(S)[:, None] + a * 30
            col *= (1 + 0.06 * np.sin(y / 5.0))[..., None]
        Image.fromarray((np.clip(col, 0, 1) * 255).astype(np.uint8)).save(os.path.join(TEX, f"ground_{name}.jpg"), quality=86)

    ground("grass", (0.32, 0.5, 0.2), 0.55, spots=(0.42, 0.45, 0.22), seed=3)
    ground("snow", (0.9, 0.93, 0.97), 0.12, spots=(0.8, 0.85, 0.92), seed=11)
    ground("sand", (0.82, 0.62, 0.4), 0.3, streak=True, seed=21)
    ground("pave", (0.3, 0.31, 0.33), 0.35, seed=31)
    # Tower windows: a grid of panes, some lit, for the night city.
    W = 256
    win = np.zeros((W, W, 4), np.float32)
    win[..., :3] = 0.08
    win[..., 3] = 0
    cell = W // 8
    for i in range(8):
        for j in range(8):
            lit = rng.random()
            x0, y0 = i * cell + 4, j * cell + 6
            c = (0.95, 0.78, 0.45) if lit > 0.45 else (0.12, 0.15, 0.2)
            if lit > 0.85:
                c = (0.7, 0.85, 1.0)
            win[y0:y0 + cell - 12, x0:x0 + cell - 8, :3] = c
            win[y0:y0 + cell - 12, x0:x0 + cell - 8, 3] = 1.0 if lit > 0.45 else 0.0
    Image.fromarray((win[..., :3] * 255).astype(np.uint8)).save(os.path.join(TMP, "windows.png"))
    em = win[..., :3] * win[..., 3:4]
    Image.fromarray((em * 255).astype(np.uint8)).save(os.path.join(TMP, "windows_e.png"))


# ---------------------------------------------------------------- the pack's plants and rocks

def _pack_object(name):
    path = os.path.join(NATURE, "AllModels.blend")
    with bpy.data.libraries.load(path, link=False) as (s, d):
        d.objects = [name]
    o = d.objects[0]
    bpy.context.scene.collection.objects.link(o)
    o.location = (0, 0, 0)
    bpy.context.view_layer.update()
    return o


BARK = {}


def plant(out, src, height, leaves=None, bark=None, snow=0.0, tint=None, rot=0.0):
    """One plant or rock from the pack, scaled to [height], with our own small textures."""
    C.reset()
    o = _pack_object(src)
    me = o.data
    lo = min(v.co.z for v in me.vertices)
    hi = max(v.co.z for v in me.vertices)
    cx = sum(v.co.x for v in me.vertices) / len(me.vertices)
    cy = sum(v.co.y for v in me.vertices) / len(me.vertices)
    s = height / (hi - lo)
    me.transform(Matrix.Rotation(rot, 4, "Z") @ Matrix.Diagonal((s, s, s, 1)) @ Matrix.Translation((-cx, -cy, -lo)))
    o.matrix_world = Matrix.Identity(4)
    names = [m.name.split(".")[0] for m in me.materials]
    new = []
    for n in names:
        if "Leaves" in n or n in ("Flowers", "Grass"):
            img = small(leaves or f"{n}.png", 512, "RGBA", "PNG", tint=tint, lighten=snow)
            new.append(tex_mat(n + ("Snow" if snow else ""), img, alpha_clip=True, rough=0.85, double=True))
        elif "Bark" in n or "Trunk" in n:
            img = small(bark or f"{n}.png", 256, "RGB", "JPEG")
            new.append(tex_mat(n, img, rough=0.9))
        elif n.startswith("Rock"):
            img = small("Rocks.png", 512, "RGB", "JPEG", tint=tint)
            new.append(tex_mat("Rock" + ("Tint" if tint else ""), img, rough=0.95))
        else:
            new.append(me.materials[names.index(n)])
    keep = [p.material_index for p in me.polygons]
    me.materials.clear()
    for m in new:
        me.materials.append(m)
    me.polygons.foreach_set("material_index", keep)
    if snow and not any("Leaves" in n for n in names):
        # Snow lying on the tops of rocks.
        sm = C.mat("Snow", (0.93, 0.95, 0.98), rough=0.6)
        me.materials.append(sm)
        k = len(me.materials) - 1
        for p in me.polygons:
            if p.normal.z > 0.55:
                p.material_index = k
    o.name = "Plant"
    me.name = "Plant"
    C.export_glb(os.path.join(C.ASSETS, out), [o])


# ---------------------------------------------------------------- our own buildings and props

def house(out, wall, roof, cabin=False):
    C.reset()
    wm = C.mat("Wall", wall, rough=0.85)
    rm = C.mat("Roof", roof, rough=0.7)
    trim = C.mat("WoodTrim", (0.85, 0.83, 0.78) if not cabin else (0.35, 0.22, 0.12), rough=0.7)
    glass = C.mat("Window", (0.12, 0.18, 0.25), metal=0.3, rough=0.1)
    lit = C.mat("WindowLit", (0.9, 0.7, 0.4), emit=(1.0, 0.75, 0.45), strength=1.2)
    door = C.mat("Door", (0.3, 0.17, 0.1), rough=0.6)
    L, W, H = (9.0, 7.0, 3.2) if not cabin else (7.0, 5.5, 2.8)
    ov = 0.45
    ridge = H + (2.3 if not cabin else 2.0)
    # The walls and gables as one closed five-sided prism along the house.
    bm = bmesh.new()
    prof = [(-W / 2, 0), (W / 2, 0), (W / 2, H), (0, ridge - 0.1), (-W / 2, H)]
    back = [bm.verts.new((x, -L / 2, z)) for x, z in prof]
    front = [bm.verts.new((x, L / 2, z)) for x, z in prof]
    bm.faces.new(back)
    bm.faces.new(front)
    for i in range(5):
        j = (i + 1) % 5
        bm.faces.new((back[i], back[j], front[j], front[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])
    parts = [C.obj_from_bmesh("Walls", bm, wm, smooth=False)]
    # A pitched roof of two slabs with eaves and overhanging ends.
    for sx in (-1, 1):
        x0 = sx * (W / 2 + ov)
        z0 = H - 0.15
        dx, dz = -x0, ridge + 0.05 - z0
        ln = math.hypot(dx, dz)
        ang = math.atan2(dz, abs(dx))
        parts.append(C.box(f"Roof{sx}", (x0 + dx / 2, 0, z0 + dz / 2 + 0.09), (ln + 0.1, L + 2 * ov, 0.18), rm,
                           rot=(0, sx * ang, 0)))
    rnd = random.Random(hash(out) & 0xFFFF)
    for sx in (-1, 1):
        for k in range(3 if not cabin else 2):
            y = -L / 2 + (k + 0.8) * L / (3.6 if not cabin else 2.6)
            m = lit if rnd.random() < 0.35 else glass
            parts.append(C.box(f"Win{sx}{k}", (sx * (W / 2 + 0.02), y, 1.7), (0.06, 1.1, 1.2), m))
            parts.append(C.box(f"Frame{sx}{k}", (sx * (W / 2 + 0.03), y, 1.7), (0.04, 1.3, 1.4), trim))
    parts.append(C.box("Door", (W / 2 + 0.03, L / 2 - 1.2, 1.05), (0.06, 1.0, 2.1), door))
    parts.append(C.box("Chimney", (W / 4, -L / 4, ridge - 0.2), (0.6, 0.6, 1.6), C.mat("Brick", (0.45, 0.2, 0.15), rough=0.9)))
    if cabin:
        for k in range(8):
            parts.append(C.cylinder(f"Log{k}", (W / 2 + 0.05, 0, 0.2 + k * 0.33), 0.16, L + 0.3, trim, axis="Y", segs=8))
            parts.append(C.cylinder(f"LogB{k}", (-W / 2 - 0.05, 0, 0.2 + k * 0.33), 0.16, L + 0.3, trim, axis="Y", segs=8))
    ob = C.join("House", parts)
    C.export_glb(os.path.join(C.ASSETS, out), [ob])


def towers():
    """Night-city blocks: boxes clad in a window texture that glows."""
    for k, (h, w, d, col) in enumerate(((26, 12, 10, (0.2, 0.23, 0.28)), (40, 14, 12, (0.26, 0.24, 0.23)), (58, 16, 14, (0.17, 0.2, 0.24)))):
        C.reset()
        m = bpy.data.materials.new("Windows")
        m.use_nodes = True
        nt = m.node_tree
        b = nt.nodes["Principled BSDF"]
        t = nt.nodes.new("ShaderNodeTexImage")
        t.image = bpy.data.images.load(os.path.join(TMP, "windows.png"))
        e = nt.nodes.new("ShaderNodeTexImage")
        e.image = bpy.data.images.load(os.path.join(TMP, "windows_e.png"))
        nt.links.new(t.outputs["Color"], b.inputs["Base Color"])
        nt.links.new(e.outputs["Color"], b.inputs["Emission Color"])
        b.inputs["Emission Strength"].default_value = 2.5
        b.inputs["Roughness"].default_value = 0.35
        b.inputs["Metallic"].default_value = 0.3
        bm = bmesh.new()
        bmesh.ops.create_cube(bm, size=1.0)
        bmesh.ops.scale(bm, vec=(w, d, h), verts=bm.verts)
        bmesh.ops.translate(bm, vec=(0, 0, h / 2), verts=bm.verts)
        uv = bm.loops.layers.uv.verify()
        for f in bm.faces:
            n = f.normal
            for l in f.loops:
                p = l.vert.co
                if abs(n.z) > 0.5:
                    l[uv].uv = (0.0, 0.0)
                elif abs(n.x) > 0.5:
                    l[uv].uv = (p.y / 8.0 + k * 0.37, p.z / 8.0)
                else:
                    l[uv].uv = (p.x / 8.0 + k * 0.21, p.z / 8.0)
        body = C.obj_from_bmesh("Tower", bm, m, smooth=False)
        roof = C.box("Roof", (0, 0, h + 0.3), (w + 0.4, d + 0.4, 0.6), C.mat("TowerTrim", col, rough=0.6))
        top = C.box("Plant", (w * 0.2, -d * 0.1, h + 1.6), (w * 0.3, d * 0.3, 2.2), C.mat("TowerTrim", col, rough=0.6))
        beacon = C.sphere("Beacon", (-w * 0.3, d * 0.3, h + 2.0), 0.35, C.mat("Beacon", (1, 0.1, 0.1), emit=(1, 0.1, 0.05), strength=8.0))
        mast = C.tube("Mast", [(-w * 0.3, d * 0.3, h + 0.6), (-w * 0.3, d * 0.3, h + 2.0)], 0.08, C.mat("TowerTrim", col))
        ob = C.join("Tower", [body, roof, top, beacon, mast])
        # Keep only the window UVs, so the texture reads the first (and only) UV set.
        while len(ob.data.uv_layers) > 1:
            ob.data.uv_layers.remove(ob.data.uv_layers[-1])
        C.export_glb(os.path.join(C.ASSETS, f"tower_{k}.glb"), [ob])


def props():
    # A street lamp whose arm reaches over the road (towards -X).
    C.reset()
    grey = C.mat("LampPost", (0.25, 0.27, 0.3), metal=0.7, rough=0.4)
    glow = C.mat("LampGlow", (1, 0.9, 0.7), emit=(1.0, 0.85, 0.55), strength=12.0)
    parts = [
        C.cylinder("Base", (0, 0, 0.4), 0.18, 0.8, grey, axis="Z", segs=12),
        C.cylinder("Pole", (0, 0, 4.5), 0.1, 9.0, grey, axis="Z", segs=12, radius2=0.07),
        C.smooth_tube("Arm", [(0, 0, 8.6), (-0.6, 0, 9.2), (-2.4, 0, 9.3)], 0.07, grey, segs=8),
        C.box("Head", (-2.5, 0, 9.22), (0.9, 0.35, 0.16), grey, bevel=0.04),
        C.box("Light", (-2.5, 0, 9.13), (0.75, 0.26, 0.03), glow),
    ]
    C.export_glb(os.path.join(C.ASSETS, "lamp.glb"), [C.join("Lamp", parts)])
    # A wooden telegraph pole.
    C.reset()
    wood = C.mat("PoleWood", (0.32, 0.22, 0.14), rough=0.9)
    parts = [
        C.cylinder("Pole", (0, 0, 4.5), 0.13, 9.0, wood, axis="Z", segs=10, radius2=0.1),
        C.box("Cross", (0, 0, 8.4), (2.4, 0.14, 0.14), wood),
    ]
    for x in (-1.0, -0.4, 0.4, 1.0):
        parts.append(C.cylinder(f"Ins{x}", (x, 0, 8.58), 0.05, 0.2, C.mat("Insulator", (0.85, 0.85, 0.8), rough=0.3), axis="Z", segs=8))
    C.export_glb(os.path.join(C.ASSETS, "pole.glb"), [C.join("Pole", parts)])
    # Saguaro cacti.
    for k, (h, arms) in enumerate(((4.5, ((0.5, 1.6, 1.1), (-0.45, 2.2, 0.9))), (6.0, ((0.55, 2.2, 1.5), (-0.5, 2.8, 1.2), (0.5, 3.4, 0.8))))):
        C.reset()
        g = C.mat("Cactus", (0.22, 0.4, 0.18), rough=0.75)
        parts = [C.loft("Trunk", [(0, 0, 0, 0.3, 0.3), (h * 0.5, 0, 0, 0.33, 0.33), (h - 0.3, 0, 0, 0.28, 0.28), (h, 0, 0, 0.05, 0.05)], g, n=12, subdiv=0)]
        trunk = parts[0]
        # loft builds along Y; stand it up.
        trunk.data.transform(Matrix.Rotation(math.pi / 2, 4, "X"))
        for sx, z, up in arms:
            parts.append(C.tube(f"Arm{z}", [(0, 0, z), (sx * 0.7, 0, z), (sx * 0.9, 0, z + 0.2), (sx * 0.95, 0, z + 0.5), (sx * 0.95, 0, z + up)], 0.2, g, segs=10))
        C.export_glb(os.path.join(C.ASSETS, f"cactus_{k}.glb"), [C.join("Cactus", parts)])


def structures():
    half = 7.0 + 1.4  # road half width plus shoulder
    # The rock face round a tunnel mouth, the opening facing -Y, towards the rider coming in.
    C.reset()
    rock = tex_mat("PortalRock", small("Rocks.png", 512, "RGB", "JPEG", tint=(0.62, 0.34, 0.2)), rough=0.95)
    frame = C.mat("Concrete", (0.72, 0.7, 0.66), rough=0.85)
    bm = bmesh.new()
    uv = bm.loops.layers.uv.new()
    r = half + 1.9  # the opening's half width; the game's tunnel is as wide
    top = 7.2  # and as high
    rng = random.Random(4)
    cols, rows = 40, 12
    grid = []
    for j in range(rows + 1):
        row = []
        for i in range(cols + 1):
            x = -60 + 120 * i / cols
            hump = 30 * max(0.0, 1 - (x / 62) ** 2) ** 0.7 + 2
            z = hump * j / rows
            inner = 0 < i < cols and 0 < j < rows
            jx, jy, jz = (rng.uniform(-0.9, 0.9), rng.uniform(-1.4, 1.4), rng.uniform(-0.6, 0.6)) if inner else (0, 0, 0)
            if j == rows:
                z += rng.uniform(-2.5, 1.5)
            y = abs(x) * 0.12 + z * 0.35 + jy
            row.append(bm.verts.new((x + jx, y, max(0.0, z + jz))))
        grid.append(row)
    for j in range(rows):
        for i in range(cols):
            a, b, c, d = grid[j][i], grid[j][i + 1], grid[j + 1][i + 1], grid[j + 1][i]
            cx = (a.co.x + c.co.x) / 2
            cz = (a.co.z + c.co.z) / 2
            if abs(cx) < r + 1.6 and cz < top + 2.0:
                continue  # behind the concrete headwall
            f = bm.faces.new((a, b, c, d))
            for l in f.loops:
                l[uv].uv = (l.vert.co.x / 9.0, l.vert.co.z / 9.0)
    face = C.obj_from_bmesh("Face", bm, rock, smooth=False)
    parts = [face,
             C.box("WallL", (-r - 0.9, -0.4, (top + 2.6) / 2), (1.8, 1.0, top + 2.6), frame),
             C.box("WallR", (r + 0.9, -0.4, (top + 2.6) / 2), (1.8, 1.0, top + 2.6), frame),
             C.box("WallTop", (0, -0.4, top + 1.3), (2 * r, 1.0, 2.6), frame),
             C.box("Lintel", (0, -0.95, top + 0.25), (2 * r + 3.8, 0.2, 0.5), C.mat("Stripe", (0.9, 0.62, 0.1), rough=0.6))]
    C.export_glb(os.path.join(C.ASSETS, "portal.glb"), [C.join("Portal", parts)])
    # A road bridge crossing over the highway, along X.
    C.reset()
    conc = C.mat("Concrete", (0.72, 0.7, 0.66), rough=0.85)
    rail = C.mat("BridgeRail", (0.55, 0.58, 0.62), metal=0.6, rough=0.4)
    parts = [C.box("Deck", (0, 0, 6.15), (48, 7, 1.1), conc, bevel=0.05)]
    for sx in (-1, 1):
        parts.append(C.box(f"Pier{sx}", (sx * (half + 2.2), 0, 2.8), (1.2, 5.0, 5.6), conc, bevel=0.05))
        parts.append(C.box(f"Parapet{sx}", (0, sx * 3.4, 7.1), (48, 0.25, 0.9), rail))
    C.export_glb(os.path.join(C.ASSETS, "bridge.glb"), [C.join("Bridge", parts)])
    # The checkpoint gantry: two posts and a chequered banner.
    C.reset()
    white = C.mat("GantryWhite", (0.92, 0.92, 0.92), rough=0.5)
    black = C.mat("GantryBlack", (0.03, 0.04, 0.06), rough=0.5)
    post = C.mat("GantryPost", (0.85, 0.86, 0.88), metal=0.5, rough=0.35)
    parts = []
    for sx in (-1, 1):
        parts.append(C.cylinder(f"Post{sx}", (sx * (half + 0.5), 0, 3.1), 0.22, 6.2, post, axis="Z", segs=12))
    n = 14
    span = 2 * half + 1.0
    for k in range(n):
        for row in range(2):
            x = -span / 2 + (k + 0.5) * span / n
            m = white if (k + row) % 2 == 0 else black
            parts.append(C.box(f"Sq{k}{row}", (x, 0, 5.3 + row * 0.6), (span / n, 0.12, 0.6), m))
    C.export_glb(os.path.join(C.ASSETS, "gantry.glb"), [C.join("Gantry", parts)])


def backdrops():
    """Far hills round the horizon, one ring per scene, 1200 m out."""
    specs = {
        "countryside": ((0.36, 0.5, 0.42), (0.5, 0.62, 0.52), 90, None),
        "snow": ((0.55, 0.6, 0.68), (0.95, 0.97, 1.0), 260, 0.55),
        "desert": ((0.66, 0.4, 0.26), (0.78, 0.52, 0.34), 160, None),
        "city": ((0.05, 0.06, 0.09), (0.08, 0.09, 0.12), 120, None),
    }
    for name, (low, high, peak, snowline) in specs.items():
        C.reset()
        rng = random.Random(name)
        R = 1200.0
        n = 180
        bm = bmesh.new()
        base = []
        top = []
        hs = []
        for i in range(n):
            a = 2 * math.pi * i / n
            h = peak * (0.35 + 0.65 * abs(math.sin(a * 3 + rng.random()) * math.sin(a * 7.3 + 1.1))) + rng.uniform(0, peak * 0.15)
            if name == "desert":
                h = peak * (0.3 if math.sin(a * 5 + 0.7) < 0.2 else 0.8) + rng.uniform(0, 12)
            hs.append(h)
        for i in range(n):
            a = 2 * math.pi * i / n
            base.append(bm.verts.new((R * math.cos(a), R * math.sin(a), -20)))
            top.append(bm.verts.new((R * 1.02 * math.cos(a), R * 1.02 * math.sin(a), hs[i])))
        col = bm.loops.layers.color.new("Col")
        for i in range(n):
            j = (i + 1) % n
            f = bm.faces.new((base[i], top[i], top[j], base[j]))
            for l in f.loops:
                z = l.vert.co.z
                t = max(0.0, z) / peak
                c = [lo + (hi - lo) * min(1, t) for lo, hi in zip(low, high)]
                if snowline and t > snowline:
                    c = [0.93, 0.95, 0.98]
                l[col] = (*c, 1.0)
        m = bpy.data.materials.new("Hills")
        m.use_nodes = True
        nt = m.node_tree
        b = nt.nodes["Principled BSDF"]
        ca = nt.nodes.new("ShaderNodeVertexColor")
        ca.layer_name = "Col"
        nt.links.new(ca.outputs["Color"], b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 1.0
        ob = C.obj_from_bmesh("Hills", bm, m, smooth=True)
        if name == "city":
            # A skyline of lit blocks in front of the dark hills.
            parts = [ob]
            win = C.mat("FarWindows", (0.9, 0.7, 0.4), emit=(1.0, 0.75, 0.4), strength=1.5)
            dark = C.mat("FarBlock", (0.04, 0.05, 0.07), rough=0.9)
            for i in range(120):
                a = 2 * math.pi * i / 120 + rng.uniform(-0.01, 0.01)
                rr = R * rng.uniform(0.75, 0.95)
                h = rng.uniform(30, 160)
                w = rng.uniform(25, 60)
                b = C.box(f"B{i}", (rr * math.cos(a), rr * math.sin(a), h / 2), (w, w, h), dark)
                b.rotation_euler = (0, 0, a)
                parts.append(b)
                for k in range(int(h / 18)):
                    if rng.random() < 0.6:
                        s = C.box(f"W{i}{k}", ((rr - w / 2 - 0.5) * math.cos(a), (rr - w / 2 - 0.5) * math.sin(a), 8 + k * 18), (w * 0.7, 1, 3), win)
                        s.rotation_euler = (0, 0, a)
                        parts.append(s)
            bpy.context.view_layer.update()
            ob = C.join("Hills", parts)
        C.export_glb(os.path.join(C.ASSETS, f"hills_{name}.glb"), [ob])


def donor_materials():
    """materials.glb: one small quad per material the game uses on the road and sky it builds."""
    C.reset()
    os.makedirs(TMP, exist_ok=True)
    dummy = os.path.join(TMP, "white4.png")
    Image.new("RGB", (4, 4), (255, 255, 255)).save(dummy)
    objs = []

    def quad(name, m, x, vcol=False):
        bm = bmesh.new()
        v = [bm.verts.new((x + a, b, 0)) for a, b in ((0, 0), (1, 0), (1, 1), (0, 1))]
        f = bm.faces.new(v)
        uv = bm.loops.layers.uv.new()
        if vcol:
            col = bm.loops.layers.color.new("Col")
        for l, t in zip(f.loops, ((0, 0), (1, 0), (1, 1), (0, 1))):
            l[uv].uv = t
            if vcol:
                l[col] = (1, 1, 1, 1)
        ob = C.obj_from_bmesh(name, bm, m, smooth=False)
        objs.append(ob)

    def vc_mat(name, rough, metal=0.0, image=None, emit=None):
        m = bpy.data.materials.new(name)
        m.use_nodes = True
        nt = m.node_tree
        b = nt.nodes["Principled BSDF"]
        b.inputs["Roughness"].default_value = rough
        b.inputs["Metallic"].default_value = metal
        ca = nt.nodes.new("ShaderNodeVertexColor")
        ca.layer_name = "Col"
        if image:
            t = nt.nodes.new("ShaderNodeTexImage")
            t.image = bpy.data.images.load(image)
            mix = nt.nodes.new("ShaderNodeMix")
            mix.data_type = "RGBA"
            mix.blend_type = "MULTIPLY"
            mix.inputs["Factor"].default_value = 1.0
            nt.links.new(t.outputs["Color"], mix.inputs["A"])
            nt.links.new(ca.outputs["Color"], mix.inputs["B"])
            nt.links.new(mix.outputs["Result"], b.inputs["Base Color"])
        else:
            nt.links.new(ca.outputs["Color"], b.inputs["Base Color"])
        if emit:
            b.inputs["Emission Color"].default_value = (*emit, 1)
            b.inputs["Emission Strength"].default_value = 4.0
        return m

    quad("Asphalt", vc_mat("Asphalt", 0.82, image=dummy), 0, True)
    quad("Ground", vc_mat("Ground", 0.95, image=dummy), 2, True)
    quad("Paint", vc_mat("Paint", 0.55), 4, True)
    quad("Metal", vc_mat("Metal", 0.35, metal=0.8), 6, True)
    quad("Matte", vc_mat("Matte", 0.92), 8, True)
    quad("Glow", vc_mat("Glow", 0.5, emit=(1.0, 0.85, 0.6)), 10, True)
    # Unlit: the vertex colour straight to the output, which the exporter writes as
    # KHR_materials_unlit. The game paints its sky dome with it.
    m = bpy.data.materials.new("Unlit")
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.remove(nt.nodes["Principled BSDF"])
    ca = nt.nodes.new("ShaderNodeVertexColor")
    ca.layer_name = "Col"
    nt.links.new(ca.outputs["Color"], nt.nodes["Material Output"].inputs["Surface"])
    quad("Unlit", m, 12, True)
    C.export_glb(os.path.join(C.ASSETS, "materials.glb"), objs)


PINE = (0.2, 0.36, 0.2)


def main(what):
    if "tex" in what:
        road_textures()
    if "plants" in what:
        P = [
            ("pine_0.glb", "PineTree_2", 12.0, dict(tint=PINE)),
            ("pine_1.glb", "PineTree_4", 9.0, dict(tint=PINE)),
            ("pine_2.glb", "PineTree_1", 10.5, dict(tint=PINE)),
            ("snowpine_0.glb", "PineTree_2", 12.0, dict(snow=0.55)),
            ("snowpine_1.glb", "PineTree_5", 9.5, dict(snow=0.55)),
            ("tree_0.glb", "NormalTree_1", 9.0, {}),
            ("tree_1.glb", "MapleTree_1", 8.5, {}),
            ("tree_2.glb", "BirchTree_2", 10.0, {}),
            ("bush_0.glb", "Bush_Large", 1.8, {}),
            ("bush_1.glb", "Bush_Small_Flowers", 1.5, {}),
            ("rock_0.glb", "Rock_2", 1.8, {}),
            ("rock_1.glb", "Rock_5", 2.6, {}),
            ("snowrock_0.glb", "Rock_5", 2.6, dict(snow=0.5)),
            ("redrock_0.glb", "Rock_4", 4.5, dict(tint=(0.62, 0.34, 0.2))),
            ("redrock_1.glb", "Rock_5", 3.2, dict(tint=(0.62, 0.34, 0.2))),
            ("palm_0.glb", "PalmTree_1", 9.0, {}),
            ("palm_1.glb", "PalmTree_2", 10.0, {}),
            ("deadtree_0.glb", "DeadTree_1", 6.5, {}),
        ]
        for out, src, h, kw in P:
            plant(out, src, h, **kw)
            print("wrote", out, os.path.getsize(os.path.join(C.ASSETS, out)) // 1024, "KiB")
    if "buildings" in what:
        house("house_0.glb", (0.9, 0.86, 0.77), (0.6, 0.23, 0.18))
        house("house_1.glb", (0.78, 0.7, 0.56), (0.33, 0.29, 0.27))
        house("cabin_0.glb", (0.42, 0.27, 0.16), (0.93, 0.95, 0.98), cabin=True)
        towers()
    if "props" in what:
        props()
        structures()
    if "hills" in what:
        backdrops()
    if "donor" in what:
        donor_materials()


if __name__ == "__main__":
    main(sys.argv[1:] or ["tex", "plants", "buildings", "props", "hills", "donor"])
