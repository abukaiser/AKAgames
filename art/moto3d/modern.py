"""
Modern traffic and player-car bodies for Highway Dash (Highway Run and City Missions), modelled
here from scratch in Blender: smooth bodies lofted through cross-sections, a glasshouse with a
roof and pillars, wheel arches cut into the body, multi-spoke alloy wheels with brake discs, LED
light bars, tinted glass, mirrors, grilles and number plates.

The game relies on: +Y forward in Blender, origin on the ground at the centre, the
materials Paint (recoloured per car), CarGlass, CarHead and CarTail, and the indicator nodes BlinkL
and BlinkR. Run with the bpy module:

    python modern.py              # every traffic vehicle, written as car_*.glb
    python modern.py hatch suv    # or only some
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402
from mathutils.bvhtree import BVHTree  # noqa: E402

import common as C  # noqa: E402


def mats():
    return dict(
        paint=C.mat("Paint", (0.8, 0.1, 0.1), metal=0.55, rough=0.2, coat=1.0),
        glass=C.mat("CarGlass", (0.012, 0.016, 0.022), metal=0.7, rough=0.03),
        head=C.mat("CarHead", (1.0, 0.98, 0.94), emit=(1.0, 0.97, 0.92), strength=3.0),
        tail=C.mat("CarTail", (0.5, 0.02, 0.02), emit=(1.0, 0.05, 0.03), strength=1.5),
        blink=C.mat("CarBlink", (0.9, 0.45, 0.02), emit=(1.0, 0.5, 0.0), strength=6.0),
        tyre=C.mat("Rubber", (0.022, 0.022, 0.024), rough=0.85),
        black=C.mat("Black", (0.02, 0.02, 0.022), rough=0.55),
        gloss=C.mat("GlossBlack", (0.008, 0.008, 0.01), metal=0.4, rough=0.1),
        alloy=C.mat("Alloy", (0.78, 0.79, 0.81), metal=1.0, rough=0.22),
        dark_alloy=C.mat("DarkAlloy", (0.06, 0.065, 0.07), metal=0.9, rough=0.3),
        chrome=C.mat("Chrome", (0.92, 0.92, 0.94), metal=1.0, rough=0.08),
        disc=C.mat("Disc", (0.42, 0.42, 0.44), metal=1.0, rough=0.35),
        caliper=C.mat("Caliper", (0.78, 0.06, 0.04), rough=0.3, coat=0.5),
        liner=C.mat("ArchLiner", (0.012, 0.012, 0.013), rough=0.9),
        interior=C.mat("Interior", (0.035, 0.035, 0.04), rough=0.8),
        plate=C.mat("Plate", (0.85, 0.86, 0.84), rough=0.4),
        white=C.mat("White", (0.88, 0.89, 0.9), rough=0.35, coat=0.6),
    )


# ---------------------------------------------------------------- shapes

def curve(points, f):
    """Linear interpolation through (f, value) control points."""
    if f <= points[0][0]:
        return points[0][1]
    for (a, va), (b, vb) in zip(points, points[1:]):
        if f <= b:
            t = (f - a) / (b - a) if b > a else 0
            return va + (vb - va) * t
    return points[-1][1]


def section_loft(name, stations, material, n=28, power=4.0, subdiv=1):
    """
    A closed body through rounded-trapezoid cross sections: each station is
    (y, z_bottom, z_top, half_width_bottom, half_width_top). The ends are closed with a fan, so
    the subdivision rounds them off cleanly.
    """
    bm = bmesh.new()
    rings = []
    for y, zb, zt, hwb, hwt in stations:
        zc, hh = (zb + zt) / 2, max(1e-3, (zt - zb) / 2)
        ring = []
        for k in range(n):
            t = 2 * math.pi * (k + 0.5) / n
            c, s = math.cos(t), math.sin(t)
            sx = math.copysign(abs(c) ** (2 / power), c)
            sz = math.copysign(abs(s) ** (2 / power), s)
            hw = hwb + (hwt - hwb) * (sz + 1) / 2
            ring.append(bm.verts.new((hw * sx, y, zc + hh * sz)))
        rings.append(ring)
    for a, b in zip(rings, rings[1:]):
        for k in range(n):
            bm.faces.new((a[k], a[(k + 1) % n], b[(k + 1) % n], b[k]))
    for ring, (y, zb, zt, _, _) in ((rings[0], stations[0]), (rings[-1], stations[-1])):
        c = bm.verts.new((0, y, (zb + zt) / 2))
        for k in range(n):
            bm.faces.new((ring[k], ring[(k + 1) % n], c))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    ob = C.obj_from_bmesh(name, bm, material)
    if subdiv:
        m = ob.modifiers.new("sub", "SUBSURF")
        m.levels = subdiv
        m.render_levels = subdiv
    return apply(ob)


def apply(ob):
    """Applies an object's modifiers to its mesh."""
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(ob.evaluated_get(dg))
    old = ob.data
    ob.modifiers.clear()
    ob.data = me
    bpy.data.meshes.remove(old)
    return ob


def smooth(ob, angle=38):
    me = ob.data
    me.shade_smooth()
    if hasattr(me, "set_sharp_from_angle"):
        me.set_sharp_from_angle(angle=math.radians(angle))


def bounds(ob):
    vs = [ob.matrix_world @ v.co for v in ob.data.vertices]
    lo = Vector((min(v.x for v in vs), min(v.y for v in vs), min(v.z for v in vs)))
    hi = Vector((max(v.x for v in vs), max(v.y for v in vs), max(v.z for v in vs)))
    return lo, hi


def fit(ob, length, width):
    """Scales a body to exactly [length] by [width], centred, keeping its heights."""
    lo, hi = bounds(ob)
    ob.data.transform(Matrix.Translation((-(lo.x + hi.x) / 2, -(lo.y + hi.y) / 2, 0)))
    ob.data.transform(Matrix.Diagonal((width / (hi.x - lo.x), length / (hi.y - lo.y), 1, 1)))


def cut_arches(body, axles, r, width, liner):
    """Cuts a round wheel arch over each axle, lined in black."""
    for k, y in enumerate(axles):
        cut = C.cylinder(f"Arch{k}", (0, y, r), r, width + 0.6, liner, axis="X", segs=40, smooth=False)
        mod = body.modifiers.new(f"arch{k}", "BOOLEAN")
        mod.operation = "DIFFERENCE"
        mod.object = cut
        mod.solver = "EXACT"
        mod.material_mode = "TRANSFER"
        apply(body)
        bpy.data.objects.remove(cut, do_unlink=True)


class Surface:
    """Casts rays onto a body to lay lamps, glass and trim on its surface."""

    def __init__(self, ob):
        dg = bpy.context.evaluated_depsgraph_get()
        self.tree = BVHTree.FromObject(ob, dg)

    def hit(self, origin, direction):
        loc, normal, _, _ = self.tree.ray_cast(Vector(origin), Vector(direction).normalized(), 100.0)
        return (loc, normal) if loc is not None else None

    def patch(self, name, axis, sign, us, vs, material, out=0.008, nu=8, nv=3, parent=None, depth=0.3):
        """
        A thin skin over the body, seen along [axis] ('x', 'y' or 'z') from the [sign] side: [us]
        and [vs] are the ranges across it (y and z for 'x'; x and z for 'y'; x and y for 'z').
        """
        bm = bmesh.new()
        grid = []
        d = {"x": (-sign, 0, 0), "y": (0, -sign, 0), "z": (0, 0, -sign)}[axis]
        ax = "xyz".index(axis)
        hits = {}
        for i in range(nu + 1):
            u = us[0] + (us[1] - us[0]) * i / nu
            for j in range(nv + 1):
                v = vs[0] + (vs[1] - vs[0]) * j / nv
                o = {"x": (sign * 20, u, v), "y": (u, sign * 20, v), "z": (u, v, sign * 20)}[axis]
                hits[(i, j)] = self.hit(o, d)
        # Rays that slip past a corner and land far along the side are dropped.
        near = max((h[0][ax] * sign for h in hits.values() if h), default=0)
        for i in range(nu + 1):
            row = []
            for j in range(nv + 1):
                h = hits[(i, j)]
                ok = h and near - h[0][ax] * sign < depth
                row.append(bm.verts.new(h[0] + h[1] * out) if ok else None)
            grid.append(row)
        for i in range(nu):
            for j in range(nv):
                q = (grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])
                if None in q:
                    continue
                f = bm.faces.new(q)
                f.normal_update()
                if f.normal.dot(Vector(d)) > 0:
                    f.normal_flip()
        ob = C.obj_from_bmesh(name, bm, material, parent=parent)
        return ob


def tyre_and_rim(name, center, r, tw, side, M, spokes=5, sport=False):
    """
    A tyre with a rounded sidewall, an alloy rim with [spokes] twin spokes, a brake disc and a calliper.
    Returns the parts that turn, and those that stay with the car (the calliper).
    """
    parts = []
    s = side
    h = tw / 2
    prof = [(0.70 * r, -h * 0.9), (0.86 * r, -h), (0.97 * r, -h * 0.82), (r, -h * 0.45), (r, h * 0.45),
            (0.97 * r, h * 0.82), (0.86 * r, h), (0.70 * r, h * 0.9)]
    prof = [(rr, dx * s) for rr, dx in prof]
    if s < 0:
        prof.reverse()
    parts.append(C.lathe(f"{name}Tyre", prof + [prof[0]], M["tyre"], center, segs=24))
    out = Vector((s * h * 0.72, 0, 0))
    c = Vector(center)
    # The rim's lip and the dark barrel behind the spokes.
    lip = [(0.70 * r, s * h * 0.84), (0.66 * r, s * h * 0.8), (0.64 * r, s * h * 0.6)]
    if s < 0:
        lip.reverse()
    parts.append(C.lathe(f"{name}Lip", lip, M["alloy"], center, segs=24))
    parts.append(C.cylinder(f"{name}Barrel", c + Vector((s * h * 0.05, 0, 0)), 0.645 * r, tw * 0.75, M["dark_alloy"], axis="X", segs=20, cap=False))
    # Brake disc and calliper, seen through the spokes.
    parts.append(C.cylinder(f"{name}Disc", c + Vector((s * h * 0.35, 0, 0)), 0.5 * r, 0.03, M["disc"], axis="X", segs=24))
    cal = C.box(f"{name}Cal", c + Vector((s * h * 0.45, -0.32 * r, 0.3 * r)), (0.06, 0.16 * r * 2, 0.22 * r), M["caliper" if sport else "dark_alloy"])
    cal.rotation_euler = (math.radians(-45), 0, 0)
    # Twin spokes from the hub to the lip, slightly dished.
    twin = spokes <= 6
    for k in range(spokes):
        a = 2 * math.pi * k / spokes
        for off in ((-0.11, 0.11) if twin else (0.0,)):
            b = a + off
            mid = c + out + Vector((-s * 0.01, math.sin(b) * 0.41 * r, math.cos(b) * 0.41 * r))
            sp = C.box(f"{name}Spoke{k}{off}", mid, (0.035, 0.085 * r if twin else 0.11 * r, 0.52 * r), M["alloy"])
            sp.rotation_euler = (-b, 0, 0)
            parts.append(sp)
    parts.append(C.cylinder(f"{name}Hub", c + out + Vector((s * 0.012, 0, 0)), 0.19 * r, 0.04, M["alloy"], axis="X", segs=16))
    parts.append(C.cylinder(f"{name}Cap", c + out + Vector((s * 0.034, 0, 0)), 0.1 * r, 0.01, M["gloss"], axis="X", segs=12))
    return parts, [cal]


def axle_wheels(axles, x, r, tw, M, spokes=5, sport=False):
    """
    The wheels, [x] out from the middle on each side of every axle in [axles]. Each axle's pair is one
    object, Axle0 (the front) and so on, with its origin on the axle, so the game can roll it round.
    Returns those, and the parts that stay with the car.
    """
    pairs, fixed = [], []
    for k, y in enumerate(axles):
        turning = []
        for side in (-1, 1):
            t, f = tyre_and_rim(f"W{k}{side}", (side * x, y, r), r, tw, side, M, spokes, sport)
            turning += t
            fixed += f
        pair = C.join(f"Axle{k}", turning)
        C.set_origin(pair, (0, y, r))
        pairs.append(pair)
    return pairs, fixed


# ---------------------------------------------------------------- cars

# Each style: length, width, the body's side profile (top and bottom) and plan, the glasshouse,
# wheels and trim. Fractions are of the length from the back (-0.5) to the front (0.5); heights in m.
STYLES = {
    "hatch": dict(
        L=3.7, W=1.78, top=[(-0.5, 0.8), (-0.488, 0.94), (-0.46, 0.98), (0.15, 0.94), (0.38, 0.8), (0.47, 0.71), (0.5, 0.56)],
        bot=[(-0.5, 0.4), (-0.48, 0.26), (-0.44, 0.19), (0.43, 0.19), (0.485, 0.26), (0.5, 0.36)],
        plan=[(-0.5, 0.86), (-0.47, 0.97), (-0.38, 1.0), (0.36, 1.0), (0.46, 0.95), (0.5, 0.82)],
        ws=0.15, roof_f=-0.05, roof_r=-0.38, rear=-0.475, roof=1.46, belt=0.95, rear_z=0.96, inset=0.1, tumble=0.72,
        axles=(0.32, -0.32), r=0.31, tw=0.2, spokes=5, roof_mat="paint", head_z=0.66, tail_z=0.85, tail_bar=False,
    ),
    "saloon": dict(
        L=4.6, W=1.85, top=[(-0.5, 0.82), (-0.49, 0.95), (-0.45, 0.98), (-0.3, 0.97), (0.12, 0.9), (0.36, 0.8), (0.47, 0.72), (0.5, 0.58)],
        bot=[(-0.5, 0.44), (-0.48, 0.28), (-0.44, 0.19), (0.43, 0.19), (0.485, 0.25), (0.5, 0.36)],
        plan=[(-0.5, 0.84), (-0.47, 0.97), (-0.38, 1.0), (0.36, 1.0), (0.46, 0.95), (0.5, 0.8)],
        ws=0.13, roof_f=-0.06, roof_r=-0.24, rear=-0.36, roof=1.45, belt=0.92, rear_z=0.98, inset=0.1, tumble=0.76,
        axles=(0.3, -0.31), r=0.32, tw=0.21, spokes=5, roof_mat="paint", head_z=0.68, tail_z=0.88, tail_bar=True, chrome=True,
    ),
    "coupe": dict(
        L=4.4, W=1.85, top=[(-0.5, 0.74), (-0.49, 0.86), (-0.45, 0.9), (-0.3, 0.88), (0.1, 0.86), (0.36, 0.79), (0.47, 0.68), (0.5, 0.54)],
        bot=[(-0.5, 0.36), (-0.48, 0.24), (-0.44, 0.15), (0.43, 0.15), (0.485, 0.2), (0.5, 0.3)],
        plan=[(-0.5, 0.84), (-0.47, 0.97), (-0.36, 1.0), (-0.1, 0.97), (0.3, 1.0), (0.46, 0.95), (0.5, 0.8)],
        ws=0.08, roof_f=-0.12, roof_r=-0.2, rear=-0.44, roof=1.24, belt=0.84, rear_z=0.9, inset=0.12, tumble=0.72,
        axles=(0.31, -0.31), r=0.32, tw=0.24, spokes=10, roof_mat="gloss", head_z=0.64, tail_z=0.8, tail_bar=True, sport=True, spoiler=True,
    ),
    "coupe2": dict(
        L=4.4, W=1.85, top=[(-0.5, 0.78), (-0.49, 0.9), (-0.45, 0.93), (-0.3, 0.92), (0.1, 0.89), (0.38, 0.81), (0.47, 0.72), (0.5, 0.57)],
        bot=[(-0.5, 0.4), (-0.48, 0.26), (-0.44, 0.17), (0.43, 0.17), (0.485, 0.22), (0.5, 0.32)],
        plan=[(-0.5, 0.86), (-0.47, 0.98), (-0.36, 1.0), (0.36, 1.0), (0.46, 0.95), (0.5, 0.82)],
        ws=0.06, roof_f=-0.12, roof_r=-0.26, rear=-0.4, roof=1.3, belt=0.88, rear_z=0.93, inset=0.12, tumble=0.74,
        axles=(0.31, -0.31), r=0.33, tw=0.24, spokes=5, roof_mat="paint", head_z=0.66, tail_z=0.84, tail_bar=True, sport=True,
    ),
    "suv": dict(
        L=4.5, W=2.0, top=[(-0.5, 0.92), (-0.488, 1.06), (-0.46, 1.1), (0.14, 1.06), (0.36, 0.98), (0.47, 0.92), (0.5, 0.78)],
        bot=[(-0.5, 0.52), (-0.48, 0.36), (-0.44, 0.26), (0.43, 0.26), (0.485, 0.34), (0.5, 0.46)],
        plan=[(-0.5, 0.88), (-0.47, 0.98), (-0.38, 1.0), (0.36, 1.0), (0.46, 0.96), (0.5, 0.84)],
        ws=0.15, roof_f=0.0, roof_r=-0.42, rear=-0.48, roof=1.72, belt=1.07, rear_z=1.08, inset=0.11, tumble=0.82,
        axles=(0.31, -0.31), r=0.37, tw=0.25, spokes=5, roof_mat="gloss", head_z=0.86, tail_z=1.0, tail_bar=True,
        clad=0.5, rails=True,
    ),
}
STYLES["taxi"] = dict(STYLES["saloon"], taxi=True)
STYLES["muscle"] = dict(STYLES["coupe2"], L=4.7, W=1.92, roof_mat="gloss", scoop=True, spokes=10, roof=1.37, belt=0.86, player=True)
# The player's coupe sits a touch higher in the roof, so the driver sees over the bonnet.
STYLES["sport"] = dict(STYLES["coupe"], roof=1.34, belt=0.82, player=True)
STYLES["rally"] = dict(STYLES["hatch"], L=3.95, W=1.8, sport=True, spokes=10, r=0.32, tw=0.22, roof=1.5, player=True)


# The last car's door mirrors, by side (-1 left, 1 right): the centre of the back of each, and its width and height.
MIRRORS = {}


def car(name, s=None):
    """Builds car [name]; returns its objects and where its windscreen is (for a cockpit). See also MIRRORS."""
    C.reset()
    MIRRORS.clear()
    M = mats()
    s = s or STYLES[name]
    L, W = s["L"], s["W"]
    hw = W / 2
    paint = M["paint"]
    if s.get("taxi"):
        paint = C.mat("TaxiYellow", (0.98, 0.72, 0.04), metal=0.3, rough=0.25, coat=1.0)

    # The body.
    fs = sorted(set([-0.5, -0.497, -0.49, -0.48, -0.46, -0.43, 0.43, 0.46, 0.48, 0.49, 0.497, 0.5] +
                    [round(-0.4 + 0.08 * k, 3) for k in range(11)] + [f for f, _ in s["top"]]))
    stations = []
    for f in fs:
        zt, zb, k = curve(s["top"], f), curve(s["bot"], f), curve(s["plan"], f)
        stations.append((f * L, zb, zt, hw * k * 0.97, hw * k * 0.9))
    body = section_loft("Body", stations, paint, n=28, power=4.2)
    fit(body, L, W)
    axles = [a * L for a in s["axles"]]
    r, tw = s["r"], s["tw"]
    cut_arches(body, axles, r + 0.06, W, M["liner"])
    me = body.data
    mi = {m.name: i for i, m in enumerate(me.materials)}
    for m in (M["black"], M["interior"]):
        if m.name not in mi:
            me.materials.append(m)
            mi[m.name] = len(me.materials) - 1
    ws, rear = s["ws"] * L, s["rear"] * L
    for p in me.polygons:
        c = p.center
        if p.material_index != mi[paint.name]:
            continue
        # The lower edge in black: bumpers' lower lips and, on the SUV, chunky cladding.
        if c.z < s.get("clad", 0.0) or c.z < s["bot"][2][1] + 0.08:
            p.material_index = mi["Black"]
        # Under the glasshouse: the cabin floor and sills seen from the driver's seat.
        elif rear < c.y < ws and p.normal.z > 0.6 and abs(c.x) < hw - s["inset"] - 0.02:
            p.material_index = mi["Interior"]
    smooth(body)

    # The glasshouse: glass all round under a roof.
    belt, roof = s["belt"], s["roof"]
    cab = []
    yf, yrf, yrr, yr = ws, s["roof_f"] * L, s["roof_r"] * L, rear
    n = 7
    for i in range(n + 1):
        y = yf + (yrf - yf) * i / n
        u = i / n
        cab.append((y, belt + (roof - belt) * (1 - (1 - u) ** 1.7)))
    for i in range(1, n):
        y = yrf + (yrr - yrf) * i / n
        cab.append((y, roof + 0.015 * math.sin(math.pi * i / n)))
    for i in range(n + 1):
        u = i / n
        y = yrr + (yr - yrr) * u
        cab.append((y, roof - (roof - s["rear_z"]) * u ** 1.5))
    cab.sort(key=lambda t: t[0])
    cst = []
    for y, zt in cab:
        k = curve(s["plan"], y / L)
        hwb = hw * k * 0.97 - s["inset"]
        cst.append((y, belt - 0.12, max(zt, belt + 0.01), hwb, hwb * s["tumble"]))
    cabin = section_loft("Cabin", cst, M["glass"], n=20, power=3.2)
    cme = cabin.data
    roof_m = M["paint"] if s["roof_mat"] == "paint" else M["gloss"]
    if s.get("taxi"):
        roof_m = paint
    cme.materials.append(roof_m)
    for p in cme.polygons:
        if p.normal.z > 0.75 and yrr - 0.08 < p.center.y < yrf + 0.08:
            p.material_index = 1
    smooth(cabin, 50)
    if s.get("player"):
        headliner(cabin, yrf, yrr)

    parts = [body, cabin]
    surf = Surface(body)
    csurf = Surface(cabin)
    # Pillars and the roof's edge: a black line over the glasshouse (A pillar, roof rail, C pillar).
    line = []
    t = math.radians(48)
    sx, sz = math.cos(t) ** (2 / 3.2), math.sin(t) ** (2 / 3.2)
    for y, zb, zt, hwb, hwt in cst:
        if zt < belt + 0.05:
            continue
        zc, hh = (zb + zt) / 2, (zt - zb) / 2
        p = Vector(((hwb + (hwt - hwb) * (sz + 1) / 2) * sx, y, zc + hh * sz))
        d = Vector((sx, 0, sz)).normalized()
        h = csurf.hit(p + d * 0.4, -d)
        if h:
            line.append(h[0] + h[1] * 0.01)
    for side in (-1, 1):
        if len(line) > 3:
            pts = [Vector((side * abs(p.x), p.y, p.z)) for p in line]
            rail = C.smooth_tube(f"Rail{side}", pts, 0.018 if s.get("player") else 0.028, M["gloss"])
            rail.data.resolution_u = 2
            rail.data.bevel_resolution = 1
            parts.append(rail)
        # The B pillar.
        yb = (yrf + yrr) / 2 + (0.05 * L if name in ("hatch", "rally", "suv") else 0)
        parts.append(csurf.patch(f"BPillar{side}", "x", side, (yb - 0.05, yb + 0.05), (belt + 0.02, roof - 0.04), M["gloss"], out=0.01, nu=1, nv=6))
        if s.get("chrome"):
            parts.append(csurf.patch(f"Belt{side}", "x", side, (yr + 0.15, yf - 0.1), (belt + 0.02, belt + 0.045), M["chrome"], out=0.01, nu=10, nv=1))
        # Mirrors on the doors, by the foot of the windscreen: bigger on your own car, whose mirrors
        # you look into (the cockpit puts their glass on; see MIRRORS).
        k = 1.5 if s.get("player") else 1.0
        mx = side * (hw + 0.06 * k)
        my = yf - 0.12
        mz = curve(s["top"], my / L) + 0.07
        parts.append(C.box(f"MirrorArm{side}", (side * (hw - 0.07), my + 0.02, mz - 0.04), (0.22 + 0.06 * (k - 1), 0.06, 0.04), M["gloss"]))
        parts.append(C.box(f"Mirror{side}", (mx, my, mz), (0.12 * k, 0.09, 0.11 * k), paint, bevel=0.035))
        parts.append(C.box(f"MirrorBack{side}", (mx, my - 0.05, mz), (0.1 * k, 0.02, 0.09 * k), M["gloss"], bevel=0.01))
        MIRRORS[side] = (Vector((mx, my - 0.06, mz)), 0.1 * k, 0.09 * k)
        # Door handles.
        for hy in ((yf - 0.35, (yrf + yrr) / 2 - 0.25) if name not in ("coupe", "coupe2", "muscle") else (yf - 0.6,)):
            parts.append(surf.patch(f"Handle{side}{hy}", "x", side, (hy - 0.09, hy + 0.09), (belt - 0.1, belt - 0.07), M["chrome" if s.get("chrome") else "gloss"], out=0.01, nu=2, nv=1))
        # Side skirts.
        parts.append(surf.patch(f"Skirt{side}", "x", side, (axles[1] + r + 0.12, axles[0] - r - 0.12), (s["bot"][2][1] + 0.02, s["bot"][2][1] + 0.12), M["gloss"], out=0.006, nu=8, nv=1))

    hz, tz = s["head_z"], s["tail_z"]
    # Headlamps: a black housing with an LED strip and a lamp inside, on each side.
    for side in (-1, 1):
        x0, x1 = side * hw * 0.5, side * hw * 0.9
        lo, hi = min(x0, x1), max(x0, x1)
        parts.append(surf.patch(f"HeadBox{side}", "y", 1, (lo, hi), (hz - 0.06, hz + 0.045), M["gloss"], out=0.005, nu=8, nv=2))
        parts.append(surf.patch(f"HeadLed{side}", "y", 1, (lo + 0.02, hi - 0.01), (hz + 0.018, hz + 0.036), M["head"], out=0.011, nu=8, nv=1))
        xl0, xl1 = side * hw * 0.58, side * hw * 0.74
        parts.append(surf.patch(f"HeadLamp{side}", "y", 1, (min(xl0, xl1), max(xl0, xl1)), (hz - 0.045, hz + 0.0), M["head"], out=0.011, nu=3, nv=1))
    # Grille and lower intake.
    parts.append(surf.patch("Grille", "y", 1, (-hw * 0.46, hw * 0.46), (hz - 0.05, hz + 0.03), M["gloss"], out=0.005, nu=8, nv=2))
    bz = s["bot"][-2][1]
    parts.append(surf.patch("Intake", "y", 1, (-hw * 0.62, hw * 0.62), (bz + 0.05, bz + 0.2), M["gloss"], out=0.005, nu=10, nv=2))
    parts.append(surf.patch("PlateF", "y", 1, (-0.26, 0.26), (bz + 0.22, bz + 0.33), M["plate"], out=0.011, nu=4, nv=1))
    # Tail lamps: a light bar across the back, or a lamp at each corner.
    if s["tail_bar"]:
        parts.append(surf.patch("TailBox", "y", -1, (-hw * 0.92, hw * 0.92), (tz - 0.05, tz + 0.04), M["gloss"], out=0.005, nu=14, nv=2))
        parts.append(surf.patch("TailBar", "y", -1, (-hw * 0.9, hw * 0.9), (tz - 0.012, tz + 0.012), M["tail"], out=0.011, nu=14, nv=1))
    for side in (-1, 1):
        x0, x1 = side * hw * 0.56, side * hw * 0.95
        parts.append(surf.patch(f"Tail{side}", "y", -1, (min(x0, x1), max(x0, x1)), (tz - 0.06, tz + 0.04), M["tail"], out=0.012, nu=6, nv=2))
    rz = s["bot"][1][1]
    parts.append(surf.patch("PlateR", "y", -1, (-0.26, 0.26), (tz - 0.25, tz - 0.14), M["plate"], out=0.011, nu=4, nv=1))
    parts.append(surf.patch("Diffuser", "y", -1, (-hw * 0.7, hw * 0.7), (rz - 0.05, rz + 0.08), M["gloss"], out=0.005, nu=8, nv=1))
    if s.get("sport"):
        for side in (-1, 1):
            h = surf.hit((side * hw * 0.42, -20, rz + 0.06), (0, 1, 0))
            if h:
                parts.append(C.cylinder(f"Exhaust{side}", (side * hw * 0.42, h[0].y - 0.02, rz + 0.06), 0.045, 0.1, M["chrome"], axis="Y", segs=14))
                parts.append(C.cylinder(f"ExhaustIn{side}", (side * hw * 0.42, h[0].y - 0.071, rz + 0.06), 0.034, 0.002, M["gloss"], axis="Y", segs=14))
    if s.get("spoiler"):
        parts.append(C.box("Spoiler", (0, -L / 2 + 0.22, curve(s["top"], -0.45) + 0.14), (W * 0.8, 0.26, 0.03), M["gloss"], bevel=0.012))
        for side in (-1, 1):
            parts.append(C.box(f"SpoilerLeg{side}", (side * W * 0.3, -L / 2 + 0.24, curve(s["top"], -0.45) + 0.06), (0.03, 0.12, 0.14), M["gloss"]))
    if s.get("scoop"):
        sy = (ws + axles[0]) / 2
        parts.append(C.box("Scoop", (0, sy, curve(s["top"], sy / L) + 0.02), (0.5, 0.6, 0.07), paint, bevel=0.03))
        parts.append(C.box("ScoopMouth", (0, sy + 0.3, curve(s["top"], sy / L) + 0.03), (0.42, 0.01, 0.04), M["gloss"]))
    if s.get("rails"):
        for side in (-1, 1):
            x = side * (hw - s["inset"]) * s["tumble"] * 0.8
            parts.append(C.tube(f"RoofRail{side}", [Vector((x, yrf - 0.1, roof - 0.03)), Vector((x, yrf - 0.18, roof + 0.03)),
                                                    Vector((x, yrr + 0.25, roof + 0.03)), Vector((x, yrr + 0.15, roof - 0.03))], 0.022, M["alloy"], segs=6))
    if s.get("taxi"):
        sign = C.mat("TaxiSign", (0.95, 0.9, 0.7), emit=(1.0, 0.85, 0.4), strength=2.0)
        parts.append(C.box("TaxiSign", (0, (yrf + yrr) / 2, roof + 0.1), (0.62, 0.2, 0.15), sign, bevel=0.03))
        parts.append(C.box("TaxiBase", (0, (yrf + yrr) / 2, roof + 0.02), (0.66, 0.24, 0.04), M["gloss"], bevel=0.01))
        for side in (-1, 1):
            parts.append(surf.patch(f"Check{side}", "x", side, (axles[1] + 0.5, axles[0] - 0.5), (belt - 0.25, belt - 0.19), M["gloss"], out=0.008, nu=8, nv=1))

    # Wheels.
    wheels, fixed = axle_wheels(axles, hw - tw / 2 - 0.03, r, tw, M, s["spokes"], s.get("sport", False))
    parts += fixed

    blink = indicators(surf, L, W, hz, tz, M)
    whole = C.join("Car", parts)
    screen = ((yf, belt + 0.05), (yrf, roof - 0.03))
    return [whole] + wheels + blink, screen


def headliner(cabin, yf, yr):
    """Inside the player's roof, a light lining (seen only from inside), so the cockpit is not a dark cave."""
    lining = C.mat("Headliner", (0.13, 0.13, 0.135), rough=0.95)
    lining.use_backface_culling = True
    me = cabin.data
    bm = bmesh.new()
    bm.from_mesh(me)
    bm.faces.ensure_lookup_table()
    roof_i = 1
    keep = [f for f in bm.faces if f.material_index == roof_i]
    dup = bmesh.ops.duplicate(bm, geom=keep)
    faces = [g for g in dup["geom"] if isinstance(g, bmesh.types.BMFace)]
    verts = {v for f in faces for v in f.verts}
    for v in verts:
        v.co -= v.normal * 0.02
    bmesh.ops.reverse_faces(bm, faces=faces)
    me.materials.append(lining)
    for f in faces:
        f.material_index = len(me.materials) - 1
    bm.to_mesh(me)
    bm.free()


def indicators(surf, L, W, hz, tz, M):
    """Amber lamps at the four corners, as two nodes: BlinkL and BlinkR."""
    out = []
    hw = W / 2
    for name, side in (("BlinkL", -1), ("BlinkR", 1)):
        a, b = side * hw * 0.82, side * hw * 0.95
        f = surf.patch(f"{name}F", "y", 1, (min(a, b), max(a, b)), (hz - 0.035, hz - 0.01), M["blink"], out=0.016, nu=3, nv=1)
        r = surf.patch(f"{name}R", "y", -1, (min(a, b), max(a, b)), (tz - 0.09, tz - 0.06), M["blink"], out=0.016, nu=3, nv=1)
        out.append(C.join(name, [f, r]))
    return out


# ---------------------------------------------------------------- van, lorry and bus

def van():
    C.reset()
    M = mats()
    L, W = 5.4, 2.0
    hw = W / 2
    paint = M["paint"]
    top = [(-0.5, 2.16), (-0.497, 2.23), (-0.485, 2.26), (0.14, 2.26), (0.2, 2.18), (0.31, 1.32), (0.4, 1.12), (0.47, 1.02), (0.5, 0.86)]
    bot = [(-0.5, 0.4), (-0.493, 0.32), (-0.48, 0.28), (0.44, 0.28), (0.485, 0.34), (0.5, 0.45)]
    plan = [(-0.5, 0.97), (-0.493, 0.995), (-0.48, 1.0), (0.3, 1.0), (0.46, 0.95), (0.5, 0.84)]
    fs = sorted(set([-0.5, -0.497, -0.49, -0.48, -0.46, 0.43, 0.46, 0.48, 0.49, 0.497, 0.5] + [round(-0.44 + 0.04 * k, 3) for k in range(22)] + [f for f, _ in top]))
    st = [(f * L, curve(bot, f), curve(top, f), hw * curve(plan, f) * 0.99, hw * curve(plan, f) * 0.93) for f in fs]
    body = section_loft("Body", st, paint, n=32, power=7.0)
    fit(body, L, W)
    axles = (0.3 * L, -0.3 * L)
    r, tw = 0.36, 0.23
    cut_arches(body, axles, r + 0.07, W, M["liner"])
    me = body.data
    me.materials.append(M["black"])
    bi = len(me.materials) - 1
    for p in me.polygons:
        if p.material_index == 0 and p.center.z < 0.5:
            p.material_index = bi
    smooth(body)
    surf = Surface(body)
    parts = [body]
    parts.append(surf.patch("Windscreen", "y", 1, (-hw * 0.88, hw * 0.88), (1.36, 2.12), M["glass"], out=0.01, nu=8, nv=6))
    for side in (-1, 1):
        parts.append(surf.patch(f"CabWin{side}", "x", side, (0.13 * L, 0.29 * L), (1.3, 1.95), M["glass"], out=0.01, nu=4, nv=4))
        parts.append(surf.patch(f"SideWin{side}", "x", side, (-0.02 * L, 0.1 * L), (1.35, 1.95), M["glass"], out=0.01, nu=3, nv=4))
        parts.append(surf.patch(f"Stripe{side}", "x", side, (-0.46 * L, 0.1 * L), (1.0, 1.08), M["white"], out=0.008, nu=12, nv=1))
        parts.append(C.box(f"Mirror{side}", (side * (hw + 0.12), 0.3 * L, 1.75), (0.08, 0.12, 0.3), M["gloss"], bevel=0.03))
        x0, x1 = side * hw * 0.5, side * hw * 0.9
        parts.append(surf.patch(f"HeadBox{side}", "y", 1, (min(x0, x1), max(x0, x1)), (0.84, 0.98), M["gloss"], out=0.005, nu=6, nv=2))
        parts.append(surf.patch(f"HeadLed{side}", "y", 1, (min(x0, x1) + 0.03, max(x0, x1) - 0.02), (0.94, 0.965), M["head"], out=0.011, nu=6, nv=1))
        parts.append(surf.patch(f"Tail{side}", "y", -1, (side * hw * 0.84 if side < 0 else hw * 0.76, side * hw * 0.76 if side < 0 else hw * 0.84), (0.7, 1.4), M["tail"], out=0.011, nu=1, nv=6))
    parts.append(surf.patch("Grille", "y", 1, (-hw * 0.45, hw * 0.45), (0.62, 0.92), M["gloss"], out=0.005, nu=6, nv=2))
    parts.append(surf.patch("PlateF", "y", 1, (-0.26, 0.26), (0.48, 0.58), M["plate"], out=0.011, nu=3, nv=1))
    parts.append(surf.patch("RearWin", "y", -1, (-hw * 0.7, hw * 0.7), (1.45, 1.95), M["glass"], out=0.01, nu=6, nv=3))
    parts.append(surf.patch("RearSplit", "y", -1, (-0.015, 0.015), (0.5, 2.1), M["gloss"], out=0.014, nu=1, nv=6))
    parts.append(surf.patch("PlateR", "y", -1, (-0.26, 0.26), (0.62, 0.72), M["plate"], out=0.011, nu=3, nv=1))
    wheels, fixed = axle_wheels(axles, hw - tw / 2 - 0.04, r, tw, M, 6)
    parts += fixed
    blink = indicators(surf, L, W, 0.9, 1.2, M)
    return [C.join("Car", parts)] + wheels + blink


def lorry():
    C.reset()
    M = mats()
    L, W = 8.6, 2.45
    hw = W / 2
    cab_l = 2.3
    yc = L / 2 - cab_l / 2
    top = [(-0.5, 2.6), (-0.46, 2.95), (-0.3, 3.0), (0.12, 2.98), (0.4, 2.5), (0.5, 2.3)]
    bot = [(-0.5, 0.8), (-0.45, 0.55), (0.45, 0.55), (0.5, 0.7)]
    plan = [(-0.5, 0.97), (-0.4, 1.0), (0.4, 1.0), (0.5, 0.92)]
    fs = [-0.5, -0.49, -0.46, -0.4, -0.3, -0.15, 0.0, 0.15, 0.3, 0.4, 0.46, 0.49, 0.5]
    st = [(yc + f * cab_l, curve(bot, f), curve(top, f), hw * curve(plan, f) * 0.99, hw * curve(plan, f) * 0.94) for f in fs]
    cab = section_loft("Cab", st, M["paint"], n=32, power=6.0)
    lo, hi = bounds(cab)
    cab.data.transform(Matrix.Translation((0, L / 2 - hi.y, 0)))
    fa = L / 2 - 1.2
    r, tw = 0.52, 0.32
    cut_arches(cab, [fa], r + 0.08, W, M["liner"])
    me = cab.data
    me.materials.append(M["gloss"])
    for p in me.polygons:
        if p.material_index == 0 and p.center.z < 0.95:
            p.material_index = len(me.materials) - 1
    smooth(cab)
    surf = Surface(cab)
    parts = [cab]
    parts.append(surf.patch("Windscreen", "y", 1, (-hw * 0.9, hw * 0.9), (1.75, 2.62), M["glass"], out=0.012, nu=8, nv=4))
    parts.append(surf.patch("Visor", "y", 1, (-hw * 0.92, hw * 0.92), (2.66, 2.78), M["gloss"], out=0.02, nu=8, nv=1))
    parts.append(surf.patch("Grille", "y", 1, (-hw * 0.7, hw * 0.7), (0.95, 1.6), M["gloss"], out=0.006, nu=8, nv=4))
    for k in range(5):
        z = 1.05 + k * 0.12
        parts.append(surf.patch(f"Slat{k}", "y", 1, (-hw * 0.66, hw * 0.66), (z, z + 0.025), M["chrome"], out=0.012, nu=8, nv=1))
    parts.append(surf.patch("Bumper", "y", 1, (-hw, hw), (0.6, 0.9), M["dark_alloy"], out=0.01, nu=10, nv=2))
    for side in (-1, 1):
        x0, x1 = side * hw * 0.62, side * hw * 0.95
        parts.append(surf.patch(f"Head{side}", "y", 1, (min(x0, x1), max(x0, x1)), (0.95, 1.08), M["head"], out=0.014, nu=4, nv=1))
        parts.append(surf.patch(f"DoorWin{side}", "x", side, (L / 2 - 1.5, L / 2 - 0.6), (1.85, 2.55), M["glass"], out=0.012, nu=4, nv=3))
        parts.append(C.box(f"Mirror{side}", (side * (hw + 0.2), L / 2 - 0.4, 2.2), (0.08, 0.14, 0.5), M["gloss"], bevel=0.03))
        parts.append(C.box(f"Step{side}", (side * (hw - 0.1), L / 2 - 1.0, 0.55), (0.2, 0.5, 0.06), M["dark_alloy"]))
        parts.append(C.box(f"Guard{side}", (side * (hw - 0.12), -0.9, 0.72), (0.05, 3.0, 0.22), M["dark_alloy"], bevel=0.02))
        parts.append(C.box(f"Tank{side}", (side * (hw - 0.4), L / 2 - 2.9, 0.82), (0.5, 0.9, 0.5), M["alloy"], bevel=0.12))
    # The box, with a rounded top edge and a dark strip at its foot.
    box_l = L - cab_l - 0.25
    yb = -L / 2 + box_l / 2
    cargo = C.mat("CargoBox", (0.93, 0.94, 0.95), rough=0.35, coat=0.4)
    parts.append(C.box("Cargo", (0, yb, 2.08), (W, box_l, 2.85), cargo, bevel=0.08))
    for k in range(1, 8):
        y = -L / 2 + k * box_l / 8
        for side in (-1, 1):
            parts.append(C.box(f"Rib{k}{side}", (side * (hw + 0.006), y, 2.08), (0.02, 0.05, 2.7), C.mat("CargoRib", (0.8, 0.81, 0.83), rough=0.4)))
    for side in (-1, 1):
        parts.append(C.box(f"BoxStripe{side}", (side * (hw + 0.012), yb, 0.84), (0.02, box_l - 0.2, 0.14), M["paint"]))
    parts.append(C.box("Chassis", (0, -0.3, 0.72), (W - 0.5, L - 1.0, 0.28), M["black"]))
    parts.append(C.box("RearDoors", (0, -L / 2 - 0.005, 2.08), (W - 0.12, 0.02, 2.7), C.mat("CargoDoors", (0.82, 0.83, 0.85), rough=0.45)))
    parts.append(C.box("RearSplit", (0, -L / 2 - 0.018, 2.08), (0.03, 0.01, 2.7), M["black"]))
    parts.append(C.box("RearBar", (0, -L / 2 + 0.05, 0.6), (W - 0.2, 0.1, 0.12), M["dark_alloy"]))
    for side in (-1, 1):
        parts.append(C.box(f"Tail{side}", (side * (hw - 0.3), -L / 2 - 0.02, 0.76), (0.34, 0.03, 0.12), M["tail"], bevel=0.015))
        for h in (0.4, 0.8):
            parts.append(C.box(f"Lock{side}{h}", (side * 0.15, -L / 2 - 0.02, 0.6 + h * 2), (0.02, 0.02, 0.5), M["chrome"]))
    wheels, fixed = axle_wheels((fa, -L / 2 + 2.2, -L / 2 + 1.1), hw - tw / 2 - 0.05, r, tw, M, 8)
    parts += fixed
    car = C.join("Car", parts)
    blink = []
    for name, side in (("BlinkL", -1), ("BlinkR", 1)):
        f = C.box(f"{name}F", (side * (hw - 0.12), L / 2 + 0.005, 1.0), (0.14, 0.03, 0.1), M["blink"])
        rr = C.box(f"{name}R", (side * (hw - 0.62), -L / 2 - 0.02, 0.76), (0.14, 0.03, 0.12), M["blink"])
        blink.append(C.join(name, [f, rr]))
    return [car] + wheels + blink


def bus():
    C.reset()
    M = mats()
    L, W = 11.0, 2.5
    hw = W / 2
    top = [(-0.5, 2.85), (-0.495, 3.05), (-0.48, 3.12), (0.48, 3.12), (0.495, 3.0), (0.5, 2.8)]
    bot = [(-0.5, 0.55), (-0.49, 0.36), (-0.47, 0.3), (0.47, 0.3), (0.49, 0.36), (0.5, 0.55)]
    plan = [(-0.5, 0.95), (-0.49, 0.99), (-0.47, 1.0), (0.47, 1.0), (0.49, 0.99), (0.5, 0.95)]
    fs = [-0.5, -0.497, -0.49, -0.48, -0.46, -0.4, -0.25, -0.1, 0.05, 0.2, 0.35, 0.46, 0.48, 0.49, 0.497, 0.5]
    st = [(f * L, curve(bot, f), curve(top, f), hw * curve(plan, f), hw * curve(plan, f) * 0.97) for f in fs]
    body = section_loft("Body", st, M["paint"], n=32, power=7.0)
    fit(body, L, W)
    axles = (L / 2 - 2.5, -L / 2 + 2.7)
    r, tw = 0.5, 0.3
    cut_arches(body, axles, r + 0.08, W, M["liner"])
    me = body.data
    me.materials.append(M["gloss"])
    for p in me.polygons:
        if p.material_index == 0 and p.center.z < 0.62:
            p.material_index = len(me.materials) - 1
    smooth(body)
    surf = Surface(body)
    parts = [body]
    parts.append(surf.patch("Windscreen", "y", 1, (-hw * 0.94, hw * 0.94), (0.95, 2.95), M["glass"], out=0.012, nu=8, nv=8))
    sign = C.mat("BusSign", (0.9, 0.6, 0.1), emit=(1.0, 0.6, 0.1), strength=2.0)
    parts.append(surf.patch("Sign", "y", 1, (-hw * 0.6, hw * 0.6), (2.68, 2.88), sign, out=0.02, nu=6, nv=1))
    parts.append(surf.patch("RearWin", "y", -1, (-hw * 0.8, hw * 0.8), (2.1, 2.8), M["glass"], out=0.012, nu=6, nv=3))
    parts.append(surf.patch("Engine", "y", -1, (-hw * 0.7, hw * 0.7), (0.75, 1.4), M["gloss"], out=0.008, nu=6, nv=3))
    for side in (-1, 1):
        parts.append(surf.patch(f"Band{side}", "x", side, (-L / 2 + 0.5, L / 2 - 0.4), (1.25, 2.75), M["glass"], out=0.012, nu=24, nv=4))
        parts.append(surf.patch(f"Stripe{side}", "x", side, (-L / 2 + 0.4, L / 2 - 0.3), (1.0, 1.12), M["white"], out=0.01, nu=24, nv=1))
        for k in range(6):
            y = -L / 2 + 1.6 + k * (L - 3.0) / 5
            parts.append(surf.patch(f"Pillar{side}{k}", "x", side, (y - 0.05, y + 0.05), (1.3, 2.7), M["gloss"], out=0.016, nu=1, nv=4))
        parts.append(C.box(f"Mirror{side}", (side * (hw + 0.1), L / 2 + 0.05, 2.5), (0.06, 0.14, 0.4), M["gloss"], bevel=0.02))
        parts.append(C.tube(f"MirrorArm{side}", [Vector((side * (hw - 0.05), L / 2 - 0.1, 2.8)), Vector((side * (hw + 0.1), L / 2 + 0.05, 2.75))], 0.025, M["gloss"], segs=6))
        x0, x1 = side * hw * 0.55, side * hw * 0.92
        parts.append(surf.patch(f"Head{side}", "y", 1, (min(x0, x1), max(x0, x1)), (0.66, 0.78), M["head"], out=0.014, nu=4, nv=1))
        parts.append(surf.patch(f"Tail{side}", "y", -1, (side * hw * 0.9 if side < 0 else hw * 0.78, side * hw * 0.78 if side < 0 else hw * 0.9), (0.6, 1.5), M["tail"], out=0.014, nu=1, nv=6))
    parts.append(surf.patch("Door", "x", 1, (L / 2 - 1.5, L / 2 - 0.4), (0.5, 2.75), M["glass"], out=0.014, nu=4, nv=8))
    parts.append(surf.patch("Door2", "x", 1, (-0.6, 0.5), (0.5, 2.75), M["glass"], out=0.014, nu=4, nv=8))
    parts.append(C.box("RoofUnit", (0, -1.5, 3.2), (W - 0.6, 3.0, 0.22), M["white"], bevel=0.08))
    wheels, fixed = axle_wheels(axles, hw - tw / 2 - 0.05, r, tw, M, 8)
    parts += fixed
    car = C.join("Car", parts)
    blink = indicators(surf, L, W, 0.83, 1.65, M)
    return [car] + wheels + blink


TRAFFIC = ["hatch", "saloon", "taxi", "coupe", "coupe2", "suv", "van", "lorry", "bus"]


def build(name):
    if name == "van":
        return van()
    if name == "lorry":
        return lorry()
    if name == "bus":
        return bus()
    return car(name)[0]


def tris(objs):
    return sum(sum(len(p.vertices) - 2 for p in o.data.polygons) for o in objs if o.type == "MESH")


def main():
    only = sys.argv[1:] or TRAFFIC
    for name in only:
        objs = build(name)
        out = os.path.join(C.ASSETS, f"car_{name}.glb")
        C.export_glb(out, objs)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB,", tris(objs), "triangles")


if __name__ == "__main__":
    main()
