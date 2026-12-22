"""
Sky Patrol's aircraft and ground vehicles, modelled in Blender and rendered from straight above
with Cycles into sprites (transparent WebP) the game draws. Run with the bpy module:

    python jets.py [name ...]

Every model faces +Y (its nose) with X to its right and Z up, in metres. Planes are rendered at
five angles of bank, -36 to +36 degrees (frame 2 level, higher frames banking right); bosses and
the ground vehicles once, the vehicles' turrets in a sprite of their own so the game can turn them.

All the designs are our own: modern jets in the manner of today's fighters, not copies of any one.
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "moto3d"))

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Vector  # noqa: E402

import common as C  # noqa: E402

OUT = os.path.join(HERE, "..", "..", "app", "src", "main", "res", "drawable-nodpi")
TMP = os.path.join(os.environ.get("TMPDIR", "/tmp"), "sky3d")
BANKS = [-36, -18, 0, 18, 36]


# ---------------------------------------------------------------- materials

def camo(name, colors, scale=0.12, rough=0.55, metal=0.15):
    """Paint in soft-edged patches of [colors] (two or three), from a noise texture."""
    m = bpy.data.materials.get(name)
    if m is not None:
        return m
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    noise = nt.nodes.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = scale * 10
    noise.inputs["Detail"].default_value = 2.0
    ramp = nt.nodes.new("ShaderNodeValToRGB")
    cr = ramp.color_ramp
    cr.interpolation = "CONSTANT"
    while len(cr.elements) < len(colors):
        cr.elements.new(0.5)
    for k, c in enumerate(colors):
        cr.elements[k].position = k / len(colors) + (0.08 if k else 0)
        cr.elements[k].color = (*c, 1)
    nt.links.new(noise.outputs["Fac"], ramp.inputs["Fac"])
    nt.links.new(ramp.outputs["Color"], b.inputs["Base Color"])
    m.diffuse_color = (*colors[0], 1)
    return m


def palette():
    return dict(
        dark=C.mat("Nozzle", (0.08, 0.08, 0.09), metal=0.85, rough=0.35),
        burnt=C.mat("Burnt", (0.25, 0.2, 0.18), metal=0.9, rough=0.3),
        black=C.mat("Black", (0.02, 0.02, 0.025), rough=0.6),
        glass=C.mat("Canopy", (0.05, 0.06, 0.04), metal=0.6, rough=0.06),
        goldglass=C.mat("GoldCanopy", (0.35, 0.25, 0.06), metal=0.9, rough=0.08),
        white=C.mat("White", (0.85, 0.86, 0.88), rough=0.4),
        red=C.mat("Red", (0.62, 0.05, 0.04), rough=0.45),
        yellow=C.mat("Yellow", (0.85, 0.65, 0.08), rough=0.45),
        rubber=C.mat("Rubber", (0.03, 0.03, 0.03), rough=0.9),
        steel=C.mat("Steel", (0.32, 0.33, 0.34), metal=0.8, rough=0.45),
        deck=C.mat("Deck", (0.28, 0.3, 0.32), rough=0.7),
        lamp=C.mat("Lamp", (1, 0.9, 0.6), emit=(1, 0.85, 0.5), strength=4),
        lowvis=C.mat("LowVis", (0.42, 0.44, 0.47), rough=0.6),
    )


# ---------------------------------------------------------------- shapes

def slab(name, outline, origin, u, v, thick, mat, bevel=0.03):
    """A flat plate: [outline] (u, v) pairs in the plane of vectors [u] and [v] from [origin], [thick] through."""
    o, u, v = Vector(origin), Vector(u), Vector(v)
    n = u.cross(v).normalized()
    bm = bmesh.new()
    lo = [bm.verts.new(o + u * a + v * b - n * thick / 2) for a, b in outline]
    hi = [bm.verts.new(o + u * a + v * b + n * thick / 2) for a, b in outline]
    bm.faces.new(lo)
    bm.faces.new(list(reversed(hi)))
    k = len(outline)
    for i in range(k):
        bm.faces.new((lo[i], lo[(i + 1) % k], hi[(i + 1) % k], hi[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    ob = C.obj_from_bmesh(name, bm, mat, smooth=False)
    if bevel:
        m = ob.modifiers.new("bev", "BEVEL")
        m.width = min(bevel, thick * 0.45)
        m.segments = 2
    return ob


def wing(name, pts, z, thick, mat, dihedral=0.0, mirror=True):
    """A wing from its right-hand planform, (x out, y forward) points from root to tip and back."""
    parts = []
    d = math.radians(dihedral)
    for sx in ((-1, 1) if mirror else (1,)):
        u = Vector((sx * math.cos(d), 0, math.sin(d)))
        outline = [(x, y) for x, y in pts] if sx > 0 else [(x, y) for x, y in reversed(pts)]
        parts.append(slab(f"{name}{sx}", outline, (0, 0, z), u, (0, 1, 0), thick, mat))
    return parts


def fin(name, pts, x, z, thick, mat, cant=0.0):
    """A tail fin from its side outline, (y forward, h up) points, leaning out by [cant] degrees."""
    parts = []
    c = math.radians(cant)
    for sx in ((-1, 1) if x else (1,)):
        v = Vector((sx * math.sin(c), 0, math.cos(c)))
        parts.append(slab(f"{name}{sx}", [(y, h) for y, h in pts], (sx * x, 0, z), (0, 1, 0), v, thick, mat))
    return parts


def body(name, stations, mat, n=20, power=2.2):
    """A fuselage through (y, x, z, half width, half height[, flat bottom]) stations."""
    return C.loft(name, stations, mat, n=n, power=power)


def nozzle(name, y, x, z, r, length, M):
    parts = [C.cylinder(name, (x, y, z), r, length, M["dark"], axis="Y", segs=20, radius2=r * 0.88)]
    parts.append(C.cylinder(name + "In", (x, y - length / 2 - 0.01, z), r * 0.75, 0.04, M["burnt"], axis="Y", segs=20))
    return parts


def missile(name, x, y, z, length, r, M):
    parts = [C.cylinder(name, (x, y, z), r, length, M["white"], axis="Y", segs=10)]
    parts.append(C.cylinder(name + "Nose", (x, y + length / 2 + r, z), r, r * 2, M["white"], axis="Y", segs=10, radius2=0.01))
    for k in range(2):
        parts.append(C.box(name + f"Fin{k}", (x, y - length / 2 + 0.1, z), (r * 5 if k == 0 else 0.02, 0.18, 0.02 if k == 0 else r * 5), M["lowvis"]))
    return parts


def star(name, x, y, z, r, mat, ring=None):
    """A five-pointed star lying flat, in a ring if [ring] is a material."""
    parts = []
    pts = []
    for k in range(10):
        a = math.pi / 2 + k * math.pi / 5
        rr = r if k % 2 == 0 else r * 0.4
        pts.append((x + rr * math.cos(a), y + rr * math.sin(a)))
    parts.append(slab(name, pts, (0, 0, z + 0.012), (1, 0, 0), (0, 1, 0), 0.01, mat, bevel=0))
    if ring is not None:
        parts.append(C.cylinder(name + "Ring", (x, y, z), r * 1.15, 0.008, ring, axis="Z", segs=24))
    return parts


# ---------------------------------------------------------------- the player's jets

def falcon(M):
    """A light single-engined fighter: blended strakes, a cropped delta wing, a bubble canopy, chin intake."""
    paint = camo("FalconPaint", [(0.5, 0.53, 0.57), (0.42, 0.45, 0.49)], scale=0.08, metal=0.25, rough=0.45)
    p = []
    p.append(body("Fuselage", [
        (7.6, 0, 1.25, 0.02, 0.02), (7.0, 0, 1.25, 0.22, 0.22), (5.8, 0, 1.3, 0.42, 0.42), (4.2, 0, 1.35, 0.55, 0.6),
        (2.0, 0, 1.3, 0.62, 0.62, 0.3), (-1.0, 0, 1.25, 0.66, 0.58, 0.3), (-4.0, 0, 1.25, 0.6, 0.55), (-6.0, 0, 1.3, 0.5, 0.48),
        (-7.0, 0, 1.3, 0.48, 0.46),
    ], paint))
    p.append(C.loft("Radome", [(8.0, 0, 1.25, 0.01, 0.01), (7.5, 0, 1.25, 0.16, 0.16), (6.8, 0, 1.25, 0.25, 0.25)], M["lowvis"], n=16))
    p.append(C.loft("Canopy", [(5.4, 0, 1.75, 0.02, 0.02), (4.8, 0, 1.75, 0.3, 0.3), (3.6, 0, 1.8, 0.34, 0.33), (2.4, 0, 1.75, 0.22, 0.2)], M["goldglass"], n=18))
    # The strakes blend into the wing.
    p += wing("Strake", [(0.5, 4.2), (1.6, 0.5), (0.5, 0.2)], 1.2, 0.12, paint)
    p += wing("Wing", [(0.5, 1.2), (4.7, -2.5), (4.75, -3.4), (0.5, -3.6)], 1.15, 0.16, paint)
    p += wing("Stab", [(0.4, -4.8), (2.9, -6.6), (2.9, -7.2), (0.4, -7.0)], 1.15, 0.1, paint, dihedral=-6)
    p += fin("Fin", [(-3.6, 0), (-6.4, 3.3), (-7.2, 3.3), (-7.0, 0)], 0, 1.7, 0.12, paint)
    p.append(C.box("Intake", (0, 4.0, 0.55), (1.1, 1.8, 0.6), M["black"], bevel=0.2))
    p += nozzle("Nozzle", -7.4, 0, 1.3, 0.48, 1.0, M)
    for sx in (-1, 1):
        p += missile(f"Tip{sx}", sx * 4.85, -2.0, 1.15, 2.6, 0.07, M)
        p += missile(f"Pylon{sx}", sx * 3.2, -1.0, 0.95, 3.0, 0.09, M)
        p += star(f"Star{sx}", sx * 3.0, -2.2, 1.24, 0.42, M["lowvis"], ring=None)
    return p, dict(length=16.0, span=10.4)


def arrow(M):
    """A twin-engined stealth fighter: diamond wing, faceted body, canted twin tails, flat nozzles."""
    paint = camo("ArrowPaint", [(0.36, 0.38, 0.41), (0.3, 0.32, 0.35), (0.41, 0.43, 0.46)], scale=0.06, metal=0.3, rough=0.5)
    p = []
    p.append(body("Fuselage", [
        (9.0, 0, 1.3, 0.02, 0.02), (8.0, 0, 1.3, 0.4, 0.25), (6.0, 0, 1.35, 0.8, 0.45), (3.5, 0, 1.4, 1.35, 0.5, 0.5),
        (0.0, 0, 1.4, 1.6, 0.55, 0.5), (-4.0, 0, 1.35, 1.55, 0.5, 0.5), (-7.0, 0, 1.35, 1.3, 0.42), (-8.6, 0, 1.35, 1.2, 0.36),
    ], paint, power=3.5))
    p.append(C.loft("Canopy", [(7.0, 0, 1.78, 0.02, 0.02), (6.2, 0, 1.82, 0.33, 0.28), (4.6, 0, 1.86, 0.38, 0.3), (3.2, 0, 1.75, 0.18, 0.15)], M["goldglass"], n=18))
    p += wing("Wing", [(1.6, 3.4), (6.8, -2.0), (6.8, -2.9), (4.0, -3.4), (1.6, -5.4)], 1.3, 0.14, paint)
    p += wing("Stab", [(1.3, -5.6), (4.4, -8.0), (4.0, -9.0), (1.3, -8.6)], 1.3, 0.1, paint)
    p += fin("Fin", [(-4.6, 0), (-7.0, 2.9), (-8.2, 2.9), (-7.4, 0)], 1.5, 1.6, 0.12, paint, cant=28)
    for sx in (-1, 1):
        p.append(C.box(f"Intake{sx}", (sx * 1.6, 4.0, 1.15), (0.6, 1.6, 0.6), M["black"], bevel=0.05, rot=(0, 0, math.radians(sx * 8))))
        p.append(C.box(f"Nozzle{sx}", (sx * 0.65, -8.9, 1.32), (1.1, 0.9, 0.35), M["dark"], bevel=0.05))
        p.append(C.box(f"NozzleIn{sx}", (sx * 0.65, -9.36, 1.32), (0.9, 0.04, 0.22), M["burnt"]))
        p += star(f"Star{sx}", sx * 4.0, -1.0, 1.39, 0.42, M["lowvis"])
    return p, dict(length=18.8, span=13.6)


def hornet(M):
    """A twin-engined naval fighter: long leading-edge extensions to the cockpit, straight-ish wing, canted tails."""
    paint = camo("HornetPaint", [(0.6, 0.63, 0.66), (0.53, 0.56, 0.6)], scale=0.08, metal=0.2, rough=0.5)
    p = []
    p.append(body("Fuselage", [
        (8.4, 0, 1.3, 0.02, 0.02), (7.4, 0, 1.3, 0.32, 0.32), (5.6, 0, 1.35, 0.52, 0.52), (3.2, 0, 1.4, 0.7, 0.62),
        (0.0, 0, 1.35, 1.1, 0.6, 0.3), (-4.0, 0, 1.3, 1.15, 0.55, 0.3), (-7.0, 0, 1.3, 1.0, 0.5), (-8.2, 0, 1.3, 0.95, 0.45),
    ], paint, power=2.6))
    p.append(C.loft("Radome", [(8.9, 0, 1.3, 0.01, 0.01), (8.2, 0, 1.3, 0.24, 0.24), (7.4, 0, 1.3, 0.32, 0.32)], M["lowvis"], n=16))
    p.append(C.loft("Canopy", [(6.2, 0, 1.78, 0.02, 0.02), (5.6, 0, 1.82, 0.32, 0.3), (3.8, 0, 1.88, 0.36, 0.32), (2.6, 0, 1.74, 0.2, 0.15)], M["glass"], n=18))
    p += wing("Lex", [(0.6, 5.4), (1.6, 1.0), (0.6, 0.6)], 1.4, 0.12, paint)
    p += wing("Wing", [(1.0, 1.3), (6.2, -1.6), (6.2, -2.6), (1.0, -3.6)], 1.3, 0.15, paint)
    p += wing("Stab", [(1.0, -5.0), (3.4, -7.0), (3.4, -8.0), (1.0, -7.6)], 1.25, 0.1, paint, dihedral=-4)
    p += fin("Fin", [(-2.8, 0), (-5.2, 2.8), (-6.2, 2.8), (-5.6, 0)], 1.2, 1.6, 0.12, paint, cant=20)
    for sx in (-1, 1):
        p.append(C.box(f"Intake{sx}", (sx * 1.15, 1.6, 0.85), (0.5, 1.2, 0.55), M["black"], bevel=0.1))
        p += nozzle(f"Nozzle{sx}", -8.6, sx * 0.55, 1.3, 0.45, 0.9, M)
        p += missile(f"Tip{sx}", sx * 6.3, -1.2, 1.3, 2.6, 0.07, M)
        p += missile(f"Pylon{sx}", sx * 4.0, -1.0, 1.05, 3.4, 0.1, M)
        p += star(f"Star{sx}", sx * 3.3, -2.3, 1.39, 0.45, M["lowvis"])
    return p, dict(length=17.6, span=13.0)


# ---------------------------------------------------------------- the enemy aircraft

ENEMY_RED = [(0.5, 0.52, 0.5), (0.42, 0.45, 0.4), (0.32, 0.36, 0.32)]


def scout(M):
    """A small, fast delta-winged interceptor with a nose intake."""
    paint = camo("ScoutPaint", [(0.56, 0.6, 0.64), (0.47, 0.52, 0.57), (0.38, 0.43, 0.48)], scale=0.1)
    p = []
    p.append(body("Fuselage", [
        (7.0, 0, 1.2, 0.36, 0.36), (5.0, 0, 1.25, 0.5, 0.5), (1.0, 0, 1.25, 0.58, 0.58), (-4.0, 0, 1.25, 0.56, 0.55), (-6.4, 0, 1.25, 0.48, 0.48),
    ], paint))
    p.append(C.cylinder("Cone", (0, 7.2, 1.2), 0.22, 0.7, M["lowvis"], axis="Y", segs=14, radius2=0.02))
    p.append(C.cylinder("NoseIntake", (0, 7.05, 1.2), 0.36, 0.08, M["black"], axis="Y", segs=16))
    p.append(C.loft("Canopy", [(5.0, 0, 1.68, 0.02, 0.02), (4.4, 0, 1.72, 0.26, 0.24), (3.0, 0, 1.68, 0.2, 0.16)], M["glass"], n=14))
    p += wing("Wing", [(0.5, 2.4), (3.6, -3.0), (3.6, -3.4), (0.5, -3.4)], 1.1, 0.12, paint)
    p += wing("Stab", [(0.4, -4.4), (1.9, -5.6), (1.9, -6.0), (0.4, -6.0)], 1.15, 0.08, paint)
    p += fin("Fin", [(-2.4, 0), (-5.4, 2.6), (-6.2, 2.6), (-6.0, 0)], 0, 1.6, 0.1, paint)
    p += nozzle("Nozzle", -6.7, 0, 1.25, 0.45, 0.8, M)
    p.append(C.box("NoseBand", (0, 5.9, 1.2), (1.08, 0.35, 1.08), M["red"]))
    for sx in (-1, 1):
        p += star(f"Mark{sx}", sx * 2.2, -2.2, 1.18, 0.4, M["red"])
    return p, dict(length=14.4, span=7.4)


def fighter(M):
    """A big twin-engined air-superiority fighter: long drooping nose, widely spaced engines, twin tails."""
    paint = camo("FighterPaint", [(0.46, 0.54, 0.62), (0.36, 0.44, 0.54), (0.6, 0.66, 0.72)], scale=0.06)
    p = []
    p.append(body("Fuselage", [
        (10.8, 0, 1.25, 0.02, 0.02), (9.8, 0, 1.25, 0.3, 0.3), (7.5, 0, 1.35, 0.5, 0.5), (5.0, 0, 1.45, 0.65, 0.6),
        (2.0, 0, 1.45, 0.8, 0.5, 0.3), (-3.0, 0, 1.4, 0.6, 0.45), (-8.0, 0, 1.45, 0.35, 0.3), (-10.0, 0, 1.45, 0.2, 0.2),
    ], paint))
    p.append(C.loft("Canopy", [(7.0, 0, 1.95, 0.02, 0.02), (6.2, 0, 2.0, 0.34, 0.3), (4.6, 0, 2.02, 0.36, 0.3), (3.2, 0, 1.9, 0.2, 0.15)], M["glass"], n=16))
    p += wing("Lerx", [(0.6, 6.0), (2.6, 1.0), (0.6, 0.8)], 1.3, 0.12, paint)
    p += wing("Wing", [(1.6, 1.6), (7.3, -3.0), (7.3, -3.8), (1.6, -4.6)], 1.2, 0.15, paint)
    p += wing("Stab", [(1.8, -6.6), (5.0, -8.8), (5.0, -9.6), (1.8, -9.2)], 1.2, 0.1, paint)
    p += fin("Fin", [(-4.6, 0), (-7.6, 3.4), (-8.8, 3.4), (-8.2, 0)], 1.7, 1.6, 0.12, paint)
    for sx in (-1, 1):
        p.append(C.loft(f"Nacelle{sx}", [(3.0, sx * 1.4, 0.8, 0.5, 0.45), (-2.0, sx * 1.4, 0.85, 0.6, 0.5), (-8.0, sx * 1.4, 0.95, 0.55, 0.5), (-9.6, sx * 1.4, 1.0, 0.52, 0.48)], paint, n=16))
        p.append(C.box(f"Intake{sx}", (sx * 1.4, 3.1, 0.7), (0.95, 0.2, 0.75), M["black"]))
        p += nozzle(f"Nozzle{sx}", -10.1, sx * 1.4, 1.0, 0.5, 1.0, M)
        p += missile(f"Tip{sx}", sx * 7.45, -2.0, 1.2, 3.0, 0.08, M)
        p += star(f"Mark{sx}", sx * 4.2, -2.4, 1.28, 0.55, M["red"])
    return p, dict(length=21.8, span=15.0)


def bomber(M):
    """A heavy jet bomber: long body, swept wings with four podded engines and a T-tail."""
    paint = camo("BomberPaint", [(0.32, 0.34, 0.33), (0.26, 0.28, 0.27), (0.4, 0.42, 0.4)], scale=0.04)
    p = []
    p.append(body("Fuselage", [
        (20.0, 0, 3.0, 0.02, 0.02), (18.5, 0, 3.0, 1.0, 1.0), (15.0, 0, 3.0, 1.6, 1.6), (0, 0, 3.0, 1.75, 1.75), (-14.0, 0, 3.2, 1.3, 1.4), (-19.0, 0, 3.6, 0.4, 0.4),
    ], paint))
    p.append(C.loft("Canopy", [(18.0, 0, 3.9, 0.02, 0.02), (17.0, 0, 4.1, 0.8, 0.4), (15.4, 0, 4.2, 0.9, 0.4), (14.6, 0, 4.0, 0.6, 0.2)], M["glass"], n=14))
    p += wing("Wing", [(1.5, 4.0), (17.0, -6.0), (17.0, -8.2), (1.5, -6.0)], 2.6, 0.5, paint, dihedral=2)
    p += wing("Stab", [(0.3, -15.0), (6.5, -19.0), (6.5, -20.6), (0.3, -19.4)], 8.4, 0.2, paint)
    p += fin("Fin", [(-12.0, 0), (-17.5, 5.2), (-19.8, 5.2), (-18.6, 0)], 0, 3.6, 0.3, paint)
    for sx in (-1, 1):
        for x, y in ((5.5, -0.5), (10.0, -3.6)):
            p.append(C.cylinder(f"Pod{sx}{x}", (sx * x, y, 1.6), 0.75, 4.2, paint, axis="Y", segs=18))
            p.append(C.cylinder(f"PodIn{sx}{x}", (sx * x, y + 2.11, 1.6), 0.6, 0.05, M["black"], axis="Y", segs=18))
            p += nozzle(f"PodN{sx}{x}", y - 2.4, sx * x, 1.6, 0.55, 0.7, M)
        p += star(f"Mark{sx}", sx * 11.0, -6.0, 2.92, 1.1, M["red"])
    return p, dict(length=40.0, span=34.0)


# ---------------------------------------------------------------- the bosses

def stealth_bomber(M):
    """A huge flying wing with a saw-tooth trailing edge: the boss over the hills."""
    paint = camo("WingPaint", [(0.2, 0.21, 0.23), (0.17, 0.18, 0.2), (0.24, 0.25, 0.27)], scale=0.03, metal=0.2)
    p = []
    pts = [(0.0, 11.0), (26.0, -4.0), (26.0, -5.0), (19.0, -9.0), (13.0, -5.5), (7.0, -9.5), (0.0, -5.5)]
    p += wing("Wing", pts, 2.0, 1.4, paint)
    p.append(body("Hump", [(10.0, 0, 2.6, 0.02, 0.02), (7.0, 0, 2.8, 2.6, 0.9), (0.0, 0, 2.8, 4.2, 1.2), (-4.0, 0, 2.6, 3.8, 0.8)], paint, power=2.4))
    p.append(C.loft("Canopy", [(8.4, 0, 3.4, 0.02, 0.02), (7.6, 0, 3.6, 1.2, 0.3), (6.6, 0, 3.6, 1.3, 0.3), (6.0, 0, 3.4, 0.8, 0.1)], M["glass"], n=14))
    for sx in (-1, 1):
        for k, x in enumerate((3.2, 5.6)):
            p.append(C.box(f"Intake{sx}{k}", (sx * x, 3.8, 3.15), (1.8, 0.8, 0.4), M["black"], bevel=0.2))
            p.append(C.box(f"Exhaust{sx}{k}", (sx * x, -4.4, 2.9), (1.8, 1.2, 0.25), M["burnt"], bevel=0.1))
        p.append(C.box(f"Turret{sx}", (sx * 13.0, -1.0, 2.8), (1.2, 1.2, 0.6), M["steel"], bevel=0.3))
    return p, dict(length=20.0, span=52.0)


def gunship_plane(M):
    """A four-engined transport turned flying fortress: high wing, guns along its left side."""
    paint = camo("FortPaint", [(0.33, 0.36, 0.3), (0.27, 0.3, 0.25), (0.4, 0.42, 0.36)], scale=0.04)
    p = []
    p.append(body("Fuselage", [
        (15.0, 0, 3.0, 0.02, 0.02), (14.0, 0, 3.0, 1.4, 1.4), (11.0, 0, 3.0, 2.2, 2.0), (0, 0, 3.0, 2.4, 2.2), (-8.0, 0, 3.4, 2.0, 1.8), (-14.0, 0, 4.4, 0.6, 0.5),
    ], paint))
    p.append(C.loft("Canopy", [(13.6, 0, 4.0, 0.02, 0.02), (13.0, 0, 4.3, 1.2, 0.5), (11.8, 0, 4.6, 1.4, 0.5), (11.2, 0, 4.4, 1.0, 0.3)], M["glass"], n=14))
    p += wing("Wing", [(2.0, 3.4), (20.0, 2.2), (20.0, -0.6), (2.0, -1.4)], 5.0, 0.5, paint)
    p += wing("Stab", [(0.4, -10.8), (8.0, -12.6), (8.0, -14.2), (0.4, -14.4)], 4.8, 0.3, paint)
    p += fin("Fin", [(-9.0, 0), (-13.0, 6.0), (-15.0, 6.0), (-14.4, 0)], 0, 4.6, 0.4, paint)
    for sx in (-1, 1):
        for x in (6.0, 12.0):
            p.append(C.cylinder(f"Eng{sx}{x}", (sx * x, 3.8, 4.6), 0.75, 5.0, paint, axis="Y", segs=16))
            p.append(C.cylinder(f"Spin{sx}{x}", (sx * x, 6.4, 4.6), 0.35, 0.5, M["steel"], axis="Y", segs=12, radius2=0.05))
        p += star(f"Mark{sx}", sx * 15.0, 0.7, 5.28, 1.2, M["red"])
    for k, y in enumerate((5.0, 1.0, -3.0)):
        p.append(C.cylinder(f"Gun{k}", (-2.9, y, 2.6), 0.25, 2.4, M["steel"], axis="X", segs=10))
    return p, dict(length=30.0, span=40.0)


def destroyer(M):
    """A guided-missile destroyer, bow first: deckhouses, radar mast, missile cells and gun turrets."""
    hull = C.mat("Hull", (0.42, 0.45, 0.48), rough=0.6)
    p = []
    p.append(body("Hull", [
        (68.0, 0, 3.0, 0.02, 2.0), (60.0, 0, 3.0, 3.2, 2.6, 0.9), (40.0, 0, 3.0, 8.0, 3.0, 0.9), (0.0, 0, 3.0, 9.6, 3.0, 0.9),
        (-50.0, 0, 3.0, 9.0, 3.0, 0.9), (-66.0, 0, 3.0, 8.4, 2.8, 0.9),
    ], hull, power=2.2))
    p.append(C.loft("DeckTop", [(66.0, 0, 5.2, 0.02, 0.2), (58.0, 0, 5.4, 2.8, 0.2), (40.0, 0, 5.6, 7.4, 0.2), (0.0, 0, 5.7, 8.9, 0.2), (-50.0, 0, 5.7, 8.3, 0.2), (-65.0, 0, 5.6, 7.8, 0.2)], M["deck"], n=20, power=2.0))
    p.append(C.box("Bridge", (0, 14.0, 9.0), (13.0, 14.0, 7.0), hull, bevel=0.6))
    p.append(C.box("BridgeWin", (0, 21.1, 11.0), (11.0, 0.3, 1.2), M["glass"]))
    p.append(C.box("Mast", (0, 8.0, 14.0), (4.0, 4.0, 10.0), M["steel"], bevel=0.4))
    p.append(C.box("Funnel", (0, -10.0, 9.0), (8.0, 10.0, 6.0), hull, bevel=0.8))
    p.append(C.box("FunnelTop", (0, -10.0, 12.2), (6.0, 7.0, 0.4), M["black"]))
    p.append(C.box("AftHouse", (0, -30.0, 8.0), (11.0, 14.0, 5.0), hull, bevel=0.6))
    p.append(C.box("HeliDeck", (0, -55.0, 5.8), (14.0, 18.0, 0.2), M["steel"]))
    p.append(C.cylinder("HeliMark", (0, -55.0, 5.95), 5.0, 0.05, M["yellow"], axis="Z", segs=32))
    p.append(C.cylinder("HeliMarkIn", (0, -55.0, 5.98), 4.4, 0.05, M["steel"], axis="Z", segs=32))
    for k in range(8):
        p.append(C.box(f"Cells{k}", ((k % 4 - 1.5) * 2.4, 34.0 + (k // 4) * 2.6, 5.9), (2.0, 2.2, 0.2), M["dark"]))
    for y in (46.0, -42.0):
        p.append(C.cylinder(f"Turret{y}", (0, y, 6.8), 3.2, 2.4, hull, axis="Z", segs=24))
        for sx in (-1, 1):
            p.append(C.cylinder(f"Barrel{y}{sx}", (sx * 0.9, y + (6.0 if y > 0 else -6.0), 7.2), 0.35, 8.0, M["steel"], axis="Y", segs=10))
    for sx in (-1, 1):
        p.append(C.cylinder(f"Ciws{sx}", (sx * 6.0, 4.0, 8.0), 1.2, 2.0, M["white"], axis="Z", segs=16))
        p.append(C.box(f"Boat{sx}", (sx * 7.0, -18.0, 7.0), (2.2, 6.0, 1.6), M["red"], bevel=0.6))
    return p, dict(length=136.0, span=24.0)


def tiltrotor(M):
    """A heavy tilt-rotor gunship: a stub wing with a big rotor at each tip, guns under its nose."""
    paint = camo("TiltPaint", [(0.3, 0.33, 0.28), (0.24, 0.27, 0.23), (0.36, 0.38, 0.33)], scale=0.05)
    p = []
    p.append(body("Fuselage", [
        (9.5, 0, 2.4, 0.02, 0.02), (8.6, 0, 2.4, 1.0, 1.0), (5.0, 0, 2.6, 1.7, 1.6), (-2.0, 0, 2.6, 1.8, 1.6), (-7.0, 0, 3.0, 0.8, 0.7), (-9.5, 0, 3.4, 0.3, 0.3),
    ], paint))
    p.append(C.loft("Canopy", [(9.0, 0, 3.0, 0.02, 0.02), (8.0, 0, 3.4, 1.2, 0.6), (6.4, 0, 3.8, 1.4, 0.6), (5.6, 0, 3.7, 1.0, 0.4)], M["glass"], n=14))
    p += wing("Wing", [(1.6, 1.6), (7.0, 1.6), (7.0, -1.0), (1.6, -1.0)], 4.2, 0.4, paint)
    p += wing("Stab", [(0.3, -7.2), (3.6, -7.6), (3.6, -8.8), (0.3, -8.8)], 3.4, 0.2, paint)
    for sx in (-1, 1):
        p.append(C.cylinder(f"Nacelle{sx}", (sx * 7.4, 0.3, 4.2), 0.9, 5.0, paint, axis="Y", segs=16))
        p.append(C.cylinder(f"Hub{sx}", (sx * 7.4, 3.0, 4.2), 0.6, 0.8, M["steel"], axis="Y", segs=12, radius2=0.2))
        p += fin(f"Fin{sx}", [(-6.6, 0), (-8.4, 2.6), (-9.2, 2.6), (-8.8, 0)], 3.6, 3.4, 0.2, paint, cant=0) if sx > 0 else []
        p += star(f"Mark{sx}", sx * 5.0, 0.3, 4.62, 0.8, M["red"])
    p.append(C.cylinder("Chin", (0, 7.4, 1.0), 0.6, 0.8, M["steel"], axis="Z", segs=12))
    p.append(C.cylinder("ChinGun", (0, 8.6, 1.0), 0.15, 2.2, M["dark"], axis="Y", segs=8))
    return p, dict(length=19.4, span=19.0)


# ---------------------------------------------------------------- the ground

OLIVE = [(0.27, 0.3, 0.17), (0.21, 0.24, 0.13), (0.33, 0.33, 0.21)]


def tank(M, turret):
    """A main battle tank: the hull with its tracks, or (turret=True) just the turret and gun."""
    paint = camo("TankPaint", OLIVE, scale=0.25)
    p = []
    if not turret:
        p.append(C.box("Hull", (0, 0, 1.0), (3.4, 7.6, 1.1), paint, bevel=0.25))
        p.append(C.box("Glacis", (0, 3.5, 1.2), (3.2, 1.2, 0.5), paint, bevel=0.2, rot=(math.radians(-15), 0, 0)))
        for sx in (-1, 1):
            p.append(C.box(f"Track{sx}", (sx * 1.85, 0, 0.55), (0.75, 7.9, 1.1), M["rubber"], bevel=0.2))
            p.append(C.box(f"Skirt{sx}", (sx * 1.85, 0.2, 1.0), (0.8, 6.8, 0.6), paint, bevel=0.1))
            for k in range(6):
                p.append(C.box(f"Link{sx}{k}", (sx * 1.85, -3.6 + k * 1.44, 1.12), (0.7, 0.12, 0.05), M["dark"]))
        p.append(C.box("Deck", (0, -3.0, 1.6), (2.2, 1.0, 0.08), M["steel"]))
    else:
        p.append(C.loft("Turret", [(2.6, 0, 2.1, 0.8, 0.45, 0.5), (1.6, 0, 2.1, 1.65, 0.5, 0.5), (-1.4, 0, 2.1, 1.75, 0.5, 0.5), (-2.4, 0, 2.1, 1.5, 0.45)], paint, n=16, power=4))
        p.append(C.cylinder("Gun", (0, 5.6, 2.15), 0.14, 6.0, M["steel"], axis="Y", segs=10))
        p.append(C.cylinder("Mantlet", (0, 2.8, 2.15), 0.35, 0.8, paint, axis="Y", segs=12))
        p.append(C.cylinder("Hatch", (0.6, -0.6, 2.62), 0.38, 0.12, M["dark"], axis="Z", segs=14))
        p.append(C.box("Sight", (-0.7, 0.6, 2.7), (0.5, 0.6, 0.3), M["dark"]))
        p.append(C.box("Basket", (0, -2.6, 2.2), (2.4, 0.8, 0.4), M["dark"], bevel=0.1))
    return p, dict(length=18.0 if turret else 8.2, span=4.2)


def flak(M, turret):
    """A tracked anti-aircraft gun: the hull, or the turret with its radar dish and twin cannons."""
    paint = camo("FlakPaint", [(0.45, 0.4, 0.28), (0.37, 0.33, 0.22), (0.5, 0.46, 0.33)], scale=0.25)
    p = []
    if not turret:
        p.append(C.box("Hull", (0, 0, 1.0), (3.2, 6.8, 1.0), paint, bevel=0.25))
        for sx in (-1, 1):
            p.append(C.box(f"Track{sx}", (sx * 1.75, 0, 0.55), (0.7, 7.0, 1.0), M["rubber"], bevel=0.2))
            for k in range(5):
                p.append(C.box(f"Link{sx}{k}", (sx * 1.75, -3.0 + k * 1.5, 1.07), (0.65, 0.12, 0.05), M["dark"]))
    else:
        p.append(C.box("Turret", (0, 0, 2.0), (2.6, 2.8, 1.0), paint, bevel=0.3))
        p.append(C.cylinder("Dish", (0, -1.6, 3.0), 0.95, 0.12, M["steel"], axis="Y", segs=20))
        p.append(C.cylinder("Radar", (0, 0.9, 2.7), 0.55, 0.4, M["white"], axis="Z", segs=16))
        for sx in (-1, 1):
            p.append(C.box(f"GunBox{sx}", (sx * 1.6, 0.4, 2.0), (0.6, 1.8, 0.8), M["dark"], bevel=0.1))
            p.append(C.cylinder(f"Gun{sx}", (sx * 1.6, 3.6, 2.0), 0.1, 4.6, M["steel"], axis="Y", segs=8))
    return p, dict(length=12.4 if turret else 7.2, span=4.4 if turret else 4.2)


def sam(M, turret):
    """A wheeled missile launcher: the truck, or the launcher with its four missile boxes."""
    paint = camo("SamPaint", [(0.3, 0.33, 0.22), (0.24, 0.27, 0.17), (0.36, 0.38, 0.27)], scale=0.25)
    p = []
    if not turret:
        p.append(C.box("Cab", (0, 3.6, 1.5), (2.6, 1.8, 1.6), paint, bevel=0.25))
        p.append(C.box("Windscreen", (0, 4.52, 1.8), (2.2, 0.05, 0.6), M["glass"]))
        p.append(C.box("Bed", (0, -1.0, 1.2), (2.7, 7.4, 0.5), paint, bevel=0.15))
        for sx in (-1, 1):
            for y in (3.4, 0.6, -1.6, -3.8):
                p.append(C.cylinder(f"Wheel{sx}{y}", (sx * 1.35, y, 0.6), 0.6, 0.5, M["rubber"], axis="X", segs=14))
    else:
        p.append(C.box("Mount", (0, 0, 2.0), (2.2, 2.0, 0.6), paint, bevel=0.2))
        for k, sx in enumerate((-1.5, -0.5, 0.5, 1.5)):
            p.append(C.box(f"Tube{k}", (sx * 0.75, 0.6, 2.6), (0.65, 6.0, 0.65), paint, bevel=0.1))
            p.append(C.cylinder(f"Cap{k}", (sx * 0.75, 3.62, 2.6), 0.25, 0.05, M["red"], axis="Y", segs=10))
    return p, dict(length=8.0 if turret else 9.2, span=3.4 if turret else 3.0)


def boat(M, turret):
    """A fast patrol boat: the hull and wheelhouse, or its gun turret."""
    hull = C.mat("BoatHull", (0.46, 0.5, 0.53), rough=0.55)
    p = []
    if not turret:
        p.append(body("Hull", [(12.0, 0, 1.0, 0.02, 0.6), (9.0, 0, 1.0, 1.6, 0.9, 0.9), (2.0, 0, 1.0, 2.6, 1.0, 0.9), (-10.0, 0, 1.0, 2.5, 1.0, 0.9)], hull))
        p.append(C.box("Deck", (0, -1.0, 2.05), (4.4, 18.0, 0.1), M["deck"]))
        p.append(C.box("House", (0, -1.0, 3.0), (3.2, 5.0, 2.0), hull, bevel=0.3))
        p.append(C.box("HouseWin", (0, 1.52, 3.4), (2.8, 0.05, 0.6), M["glass"]))
        p.append(C.box("Mast", (0, -2.5, 4.8), (0.4, 0.4, 2.0), M["steel"]))
        p.append(C.box("Stripe", (0, 6.0, 2.12), (3.4, 0.6, 0.05), M["red"]))
    else:
        p.append(C.cylinder("Turret", (0, 0, 2.6), 1.1, 1.0, hull, axis="Z", segs=18))
        p.append(C.cylinder("Gun", (0, 2.6, 2.8), 0.14, 3.6, M["steel"], axis="Y", segs=8))
    return p, dict(length=24.0 if not turret else 9.6, span=5.4 if not turret else 2.4)


MODELS = {
    # name: (builder, kind) — kind "plane" gets five banks, "boss" and "ground" one frame
    "falcon": (falcon, "plane"),
    "arrow": (arrow, "plane"),
    "hornet": (hornet, "plane"),
    "scout": (scout, "plane"),
    "fighter": (fighter, "plane"),
    "bomber": (bomber, "plane"),
    "boss_wing": (stealth_bomber, "boss"),
    "boss_fortress": (gunship_plane, "boss"),
    "boss_ship": (destroyer, "boss"),
    "boss_tilt": (tiltrotor, "boss"),
    "tank": (lambda M: tank(M, False), "ground"),
    "tank_top": (lambda M: tank(M, True), "ground"),
    "flak": (lambda M: flak(M, False), "ground"),
    "flak_top": (lambda M: flak(M, True), "ground"),
    "sam": (lambda M: sam(M, False), "ground"),
    "sam_top": (lambda M: sam(M, True), "ground"),
    "boat": (lambda M: boat(M, False), "ground"),
    "boat_top": (lambda M: boat(M, True), "ground"),
}

# The largest side of each kind's picture, in pixels.
PIXELS = {"plane": 288, "boss": 640, "ground": 160}


# ---------------------------------------------------------------- rendering

def setup(size_x, size_y, extent_x, extent_y):
    sc = bpy.context.scene
    sc.render.engine = "CYCLES"
    sc.cycles.device = "CPU"
    sc.cycles.samples = 48
    try:
        sc.cycles.use_denoising = True
    except Exception:
        pass
    sc.render.film_transparent = True
    sc.render.resolution_x = size_x
    sc.render.resolution_y = size_y
    sc.render.resolution_percentage = 100
    sc.view_settings.view_transform = "Standard"
    sc.view_settings.look = "None"
    cam = bpy.data.cameras.new("Cam")
    cam.type = "ORTHO"
    cam.ortho_scale = max(extent_x, extent_y)
    co = bpy.data.objects.new("Cam", cam)
    co.location = (0, 0, 120)
    sc.collection.objects.link(co)
    sc.camera = co
    sun = bpy.data.lights.new("Sun", "SUN")
    sun.energy = 2.4
    sun.angle = math.radians(8)
    so = bpy.data.objects.new("Sun", sun)
    # From the upper left and a little in front, as the game's shadows fall down and to the right.
    so.rotation_euler = (math.radians(28), math.radians(-22), 0)
    sc.collection.objects.link(so)
    world = bpy.data.worlds.new("World")
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.55, 0.6, 0.68, 1)
    world.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.55
    sc.world = world


def render(name):
    builder, kind = MODELS[name]
    C.reset()
    M = palette()
    parts, size = builder(M)
    root = bpy.data.objects.new("Root", None)
    bpy.context.scene.collection.objects.link(root)
    for ob in parts:
        ob.parent = root
    # The frame: a little room round the model, wide enough for its span when banked.
    ex, ey = size["span"] * 1.06, size["length"] * 1.06
    px = PIXELS[kind]
    if ex >= ey:
        sx, sy = px, max(8, round(px * ey / ex))
    else:
        sx, sy = max(8, round(px * ex / ey)), px
    setup(sx, sy, ex, ey)
    banks = BANKS if kind == "plane" else [0]
    written = []
    for i, bank in enumerate(banks):
        root.rotation_euler = (0, math.radians(bank), 0)
        os.makedirs(TMP, exist_ok=True)
        png = os.path.join(TMP, f"{name}_{i}.png")
        bpy.context.scene.render.filepath = png
        bpy.ops.render.render(write_still=True)
        written.append(png)
    return written, (sx, sy)


def to_webp(pngs, name, banks):
    from PIL import Image
    for i, png in enumerate(pngs):
        out = os.path.join(OUT, f"sky3d_{name}" + (f"_{i}" if banks else "") + ".webp")
        Image.open(png).save(out, "WEBP", quality=88, method=6)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB")


def main(names):
    for n in names:
        pngs, size = render(n)
        to_webp(pngs, n, MODELS[n][1] == "plane")
        print(n, size)


if __name__ == "__main__":
    main([a for a in sys.argv[1:] if not a.startswith("-")] or list(MODELS))
