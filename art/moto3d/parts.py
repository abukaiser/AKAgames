"""Bike parts shared by every style: wheels, forks, bars, engines, exhausts and lamps."""
import math

import bpy
from mathutils import Vector

import common as C


def wheel(name, y, r, width, M, kind="cast", disc=True, rear=False):
    """A wheel with its tyre, rim, hub and brake disc, its origin on the axle."""
    z = r
    parts = []
    rim_r = r * (0.66 if kind != "scooter" else 0.6)
    tw = width / 2
    # Tyre: a rounded profile spun round the axle.
    prof = []
    for k in range(13):
        t = math.pi * k / 12
        prof.append((rim_r + (r - rim_r) * (0.35 + 0.65 * math.sin(t)), -tw * math.cos(t) * (0.92 if k in (0, 12) else 1.0)))
    prof = [(rim_r - 0.004, -tw * 0.8)] + prof + [(rim_r - 0.004, tw * 0.8)]
    parts.append(C.lathe(name + "Tyre", prof, M["rubber"], (0, y, z), segs=40))
    if kind == "knobby":
        # Blocks round the tread.
        for k in range(30):
            a = 2 * math.pi * k / 30
            for sx in (-1, 1):
                b = C.box(name + f"Knob{k}{sx}", (sx * tw * 0.45, y + math.cos(a) * r, z + math.sin(a) * r), (tw * 0.7, 0.035, 0.03), M["rubber"], rot=(-a, 0, 0))
                b.location = (sx * tw * 0.4 + (0.0 if k % 2 else sx * 0.01), y + math.cos(a) * (r - 0.006), z + math.sin(a) * (r - 0.006))
                parts.append(b)
    # Rim lip.
    lip = [(rim_r - 0.022, -tw * 0.75), (rim_r + 0.004, -tw * 0.78), (rim_r + 0.004, -tw * 0.66), (rim_r - 0.012, -tw * 0.62),
           (rim_r - 0.012, tw * 0.62), (rim_r + 0.004, tw * 0.66), (rim_r + 0.004, tw * 0.78), (rim_r - 0.022, tw * 0.75)]
    rim_mat = M["rim"]
    parts.append(C.lathe(name + "Rim", lip, rim_mat, (0, y, z), segs=40))
    hub_r = 0.055 if kind != "scooter" else 0.06
    parts.append(C.cylinder(name + "Hub", (0, y, z), hub_r, width * 0.75, M["alu"], axis="X", segs=20))
    if kind == "wire":
        for k in range(36):
            a = 2 * math.pi * k / 36
            side = 1 if k % 2 else -1
            p0 = (side * width * 0.3, y + math.cos(a) * hub_r * 0.8, z + math.sin(a) * hub_r * 0.8)
            a2 = a + (0.35 if k % 4 < 2 else -0.35)
            p1 = (side * width * 0.1, y + math.cos(a2) * (rim_r - 0.02), z + math.sin(a2) * (rim_r - 0.02))
            parts.append(C.tube(name + f"Spoke{k}", [p0, p1], 0.0022, M["chrome"], segs=4))
    else:
        n = 5 if kind == "cast" else 6
        for k in range(n):
            a = 2 * math.pi * k / n
            for da in ((-0.09, 0.09) if kind == "cast" else (0.0,)):
                p0 = (0, y + math.cos(a + da) * hub_r, z + math.sin(a + da) * hub_r)
                p1 = (0, y + math.cos(a + da * 1.6) * (rim_r - 0.015), z + math.sin(a + da * 1.6) * (rim_r - 0.015))
                parts.append(C.tube(name + f"Spoke{k}{da}", [p0, p1], 0.011 if kind == "cast" else 0.016, rim_mat, segs=6))
    if disc:
        dr = min(0.16, rim_r - 0.03) if not rear else min(0.11, rim_r - 0.04)
        side = -1 if rear else 1
        for sx in ((-1, 1) if (not rear and kind in ("cast",)) else (side,)):
            parts.append(C.cylinder(name + f"Disc{sx}", (sx * (width * 0.42), y, z), dr, 0.006, M["disc"], axis="X", segs=36))
            parts.append(C.cylinder(name + f"DiscCarrier{sx}", (sx * (width * 0.4), y, z), dr * 0.55, 0.008, M["dark"], axis="X", segs=24))
    ob = C.join(name, parts)
    C.set_origin(ob, (0, y, z))
    return ob


def caliper(name, y, z, r, x, M, rear=False):
    """A brake caliper gripping the disc, just behind or above it."""
    a = math.radians(-35 if not rear else 200)
    d = min(0.16, r * 0.66 - 0.03) if not rear else min(0.11, r * 0.66 - 0.04)
    return C.box(name, (x, y + math.cos(a) * d * 0.85, z + math.sin(a) * d * 0.85), (0.035, 0.07, 0.05), M["trim"] if not rear else M["dark"], bevel=0.008, rot=(-a, 0, 0))


def fork(name, axle, head, M, gap=0.1, r=0.023, upside_down=True, color=None):
    """Two fork legs from the axle up to the steering head, with clamps."""
    parts = []
    ay, az = axle
    hy, hz = head
    lower = M["gold"] if upside_down else M["chrome"]
    upper = M["dark"] if upside_down else M["chrome"]
    for sx in (-1, 1):
        a = Vector((sx * gap, ay, az))
        b = Vector((sx * gap, hy, hz + 0.05))
        mid = a.lerp(b, 0.5)
        parts.append(C.tube(name + f"Lower{sx}", [a, mid], r * (1.25 if upside_down else 0.9), lower if upside_down else M["chrome"], segs=10))
        parts.append(C.tube(name + f"Upper{sx}", [mid, b], r if upside_down else r * 1.2, upper if upside_down else (color or M["dark"]), segs=10))
    for t in (0.88, 1.0):
        c = Vector((0, ay, az)).lerp(Vector((0, hy, hz + 0.05)), t)
        parts.append(C.box(name + f"Clamp{t}", c, (gap * 2 + 0.06, 0.07, 0.03), M["alu"], bevel=0.008))
    parts.append(C.cylinder(name + "Axle", (0, ay, az), 0.012, gap * 2 + 0.05, M["alu"], axis="X", segs=10))
    return parts


def bars(name, clamp, grip, M, rise=0.05, mirrors=True, guards=False, mirror_mat=None):
    """Handlebars from the clamp out to the grips, with levers and mirrors."""
    parts = []
    cy, cz = clamp
    gy, gx, gz = grip
    for sx in (-1, 1):
        pts = [(0, cy, cz + 0.01), (sx * gx * 0.35, cy - 0.005, cz + rise), (sx * gx * 0.8, gy + 0.01, gz), (sx * gx, gy, gz)]
        parts.append(C.smooth_tube(name + f"Bar{sx}", pts, 0.011, M["dark"], segs=8))
        parts.append(C.tube(name + f"Grip{sx}", [(sx * (gx - 0.11), gy, gz), (sx * (gx + 0.01), gy, gz)], 0.017, M["rubber"], segs=10))
        parts.append(C.box(name + f"Switch{sx}", (sx * (gx - 0.14), gy + 0.005, gz + 0.005), (0.04, 0.045, 0.04), M["black"], bevel=0.008))
        parts.append(C.smooth_tube(name + f"Lever{sx}", [(sx * (gx - 0.13), gy + 0.03, gz), (sx * (gx - 0.06), gy + 0.06, gz - 0.01), (sx * (gx + 0.02), gy + 0.055, gz - 0.015)], 0.006, M["alu"], segs=6))
        if sx > 0:
            parts.append(C.cylinder(name + "Reservoir", (sx * (gx - 0.16), gy + 0.02, gz + 0.05), 0.022, 0.04, M["dark"], axis="Z", segs=14))
        if mirrors:
            stem_top = (sx * (gx - 0.08), gy - 0.02, gz + 0.22)
            parts.append(C.smooth_tube(name + f"MirrorStem{sx}", [(sx * (gx - 0.13), gy, gz + 0.02), (sx * (gx - 0.11), gy - 0.01, gz + 0.12), stem_top], 0.006, M["dark"], segs=6))
            m = C.sphere(name + f"Mirror{sx}", (stem_top[0] + sx * 0.03, stem_top[1], stem_top[2] + 0.02), 0.06, mirror_mat or M["black"], scale=(1.0, 0.3, 0.6), segs=16, rings=8)
            parts.append(m)
            glass = C.sphere(name + f"MirrorGlass{sx}", (stem_top[0] + sx * 0.03, stem_top[1] - 0.012, stem_top[2] + 0.02), 0.052, M["chrome"], scale=(1.0, 0.12, 0.55), segs=16, rings=8)
            parts.append(glass)
        if guards:
            parts.append(C.loft(name + f"Guard{sx}", [
                (gy + 0.02, sx * (gx - 0.1), gz + 0.02, 0.01, 0.02),
                (gy + 0.1, sx * (gx - 0.02), gz + 0.01, 0.04, 0.04),
                (gy + 0.12, sx * (gx + 0.05), gz - 0.01, 0.05, 0.045),
                (gy + 0.05, sx * (gx + 0.06), gz - 0.01, 0.03, 0.03),
            ], M["trim"], n=10))
    return parts


def round_lamp(name, y, z, r, M, shell=None, depth=0.11):
    parts = [
        C.cylinder(name + "Shell", (0, y - depth / 2, z), r, depth, shell or M["dark"], axis="Y", segs=24, radius2=r * 0.85),
        C.cylinder(name + "Lens", (0, y + 0.002, z), r * 0.88, 0.012, M["head"], axis="Y", segs=24),
        C.cylinder(name + "Ring", (0, y, z), r, 0.018, M["chrome"], axis="Y", segs=24),
    ]
    return parts


def dials(name, y, z, M, n=1, r=0.055, tilt=35, spread=0.07, housing=None):
    """Round clocks facing the rider."""
    parts = []
    for k in range(n):
        x = (k - (n - 1) / 2) * spread * 2
        c = C.cylinder(name + f"Clock{k}", (x, y, z), r, 0.05, housing or M["black"], axis="Y", segs=24)
        c.rotation_euler = (math.radians(tilt), 0, 0)
        face = C.cylinder(name + f"Face{k}", (x, y - 0.026 * math.cos(math.radians(tilt)), z + 0.026 * math.sin(math.radians(tilt))), r * 0.86, 0.004, M["dial"], axis="Y", segs=24)
        face.rotation_euler = (math.radians(tilt), 0, 0)
        ring = C.cylinder(name + f"Bezel{k}", (x, y - 0.02 * math.cos(math.radians(tilt)), z + 0.02 * math.sin(math.radians(tilt))), r, 0.012, M["chrome"], axis="Y", segs=24)
        ring.rotation_euler = (math.radians(tilt), 0, 0)
        parts += [c, face, ring]
    return parts


def tft(name, y, z, w, h, M, tilt=35):
    """A flat colour screen for the modern bikes."""
    b = C.box(name + "Case", (0, y, z), (w + 0.02, 0.03, h + 0.02), M["black"], bevel=0.006, rot=(math.radians(-tilt + 90) - math.pi / 2, 0, 0))
    s = C.box(name + "Glass", (0, y - 0.016 * math.cos(math.radians(tilt)), z + 0.016 * math.sin(math.radians(tilt))), (w, 0.004, h), M["dial"], rot=(math.radians(-tilt + 90) - math.pi / 2, 0, 0))
    return [b, s]


def engine_inline(name, y, z, M, width=0.36, length=0.42, height=0.34, tilt=25, finned=False, cyl_mat=None):
    """A four-stroke block: crankcase, a forward-leaning cylinder bank and a head cover."""
    parts = []
    parts.append(C.box(name + "Case", (0, y, z), (width * 0.85, length, height * 0.55), M["engine"], bevel=0.03))
    parts.append(C.cylinder(name + "Clutch", (width * 0.45, y - length * 0.15, z - 0.01), 0.1, 0.05, M["engine"], axis="X", segs=28))
    parts.append(C.cylinder(name + "Stator", (-width * 0.45, y + length * 0.05, z), 0.085, 0.05, M["engine"], axis="X", segs=28))
    a = math.radians(tilt)
    cb = Vector((0, y + length * 0.18, z + height * 0.25))
    up = Vector((0, math.sin(a), math.cos(a)))
    blk = C.box(name + "Block", cb + up * height * 0.35, (width, 0.2, height * 0.5), cyl_mat or M["engine"], bevel=0.02, rot=(-a, 0, 0))
    parts.append(blk)
    if finned:
        for k in range(6):
            parts.append(C.box(name + f"Fin{k}", cb + up * (height * 0.18 + k * 0.035), (width + 0.04, 0.24, 0.008), cyl_mat or M["engine"], rot=(-a, 0, 0)))
    parts.append(C.box(name + "Head", cb + up * height * 0.68, (width * 0.95, 0.22, 0.09), M["dark"], bevel=0.025, rot=(-a, 0, 0)))
    parts.append(C.box(name + "Sump", (0, y + 0.02, z - height * 0.35), (width * 0.6, length * 0.7, 0.08), M["engine"], bevel=0.02))
    return parts


def engine_vtwin(name, y, z, M, width=0.3, chrome=True):
    """A V-twin: two finned cylinders in a V over a round case."""
    parts = []
    parts.append(C.cylinder(name + "Case", (0, y, z), 0.17, width, M["engine"], axis="X", segs=32))
    for ang in (-30, 30):
        a = math.radians(ang)
        up = Vector((0, math.sin(a), math.cos(a)))
        base = Vector((0, y, z + 0.05))
        for k in range(7):
            r = 0.085 - k * 0.001
            c = C.cylinder(name + f"Fin{ang}{k}", base + up * (0.12 + k * 0.03), r + 0.02, 0.012, M["chrome"] if chrome and k == 6 else M["engine"], axis="Z", segs=20)
            c.rotation_euler = (-a, 0, 0)
            parts.append(c)
        cyl = C.cylinder(name + f"Cyl{ang}", base + up * 0.2, 0.07, 0.24, M["engine"], axis="Z", segs=20)
        cyl.rotation_euler = (-a, 0, 0)
        parts.append(cyl)
        head = C.box(name + f"Head{ang}", base + up * 0.35, (0.16, 0.15, 0.08), M["chrome"] if chrome else M["dark"], bevel=0.02, rot=(-a, 0, 0))
        parts.append(head)
    parts.append(C.cylinder(name + "Cover", (width * 0.52, y - 0.12, z - 0.02), 0.12, 0.04, M["chrome"] if chrome else M["engine"], axis="X", segs=28))
    parts.append(C.loft(name + "AirFilter", [(y - 0.02, 0.2, z + 0.22, 0.001, 0.07), (y - 0.02, 0.25, z + 0.22, 0.09, 0.09), (y - 0.02, 0.27, z + 0.22, 0.08, 0.08)], M["chrome"] if chrome else M["engine"], n=20, subdiv=0))
    return parts


def exhaust(name, points, can_from, can_to, r, M, can_r=0.06, mat=None, can_mat=None):
    """Header pipes along [points], then a silencer from [can_from] to [can_to]."""
    parts = [C.smooth_tube(name + "Pipe", points, r, mat or M["chrome"], segs=10)]
    a = Vector(can_from)
    b = Vector(can_to)
    d = (b - a)
    st = []
    for t, k in ((0.0, 0.55), (0.08, 0.95), (0.5, 1.0), (0.9, 0.95), (1.0, 0.7)):
        p = a + d * t
        st.append((p.y, p.x, p.z, can_r * k, can_r * k))
    can = C.loft(name + "Can", st, can_mat or M["alu"], n=20)
    # The loft runs along Y; tilt it to follow the can's slope.
    parts.append(can)
    parts.append(C.cylinder(name + "Tip", (b.x, b.y - 0.005, b.z), can_r * 0.45, 0.03, M["dark"], axis="Y", segs=16))
    return parts


def swingarm(name, pivot, axle, M, width=0.18, mat=None, single=False):
    parts = []
    py_, pz = pivot
    ay, az = axle
    for sx in ((1,) if single else (-1, 1)):
        parts.append(C.loft(name + f"Arm{sx}", [
            (py_, sx * width * 0.7, pz, 0.025, 0.04),
            ((py_ + ay) / 2, sx * width, (pz + az) / 2, 0.025, 0.045),
            (ay + 0.03, sx * width, az, 0.02, 0.03),
        ], mat or M["alu"], n=10, power=3.0))
    parts.append(C.cylinder(name + "Pivot", (0, py_, pz), 0.025, width * 2.2, M["alu"], axis="X", segs=12))
    parts.append(C.cylinder(name + "Axle", (0, ay, az), 0.014, width * 2 + 0.03, M["alu"], axis="X", segs=10))
    return parts


def chain(name, front, rear, M, x=-0.1):
    """The drive chain on the left, round a sprocket at each end."""
    fy, fz, fr = front
    ry, rz, rr = rear
    parts = [
        C.cylinder(name + "Sprocket", (x, ry, rz), rr, 0.006, M["alu"], axis="X", segs=32),
        C.cylinder(name + "FrontSprocket", (x, fy, fz), fr, 0.01, M["dark"], axis="X", segs=16),
        C.tube(name + "Top", [(x, fy, fz + fr), (x, ry, rz + rr)], 0.007, M["dark"], segs=6),
        C.tube(name + "Bottom", [(x, fy, fz - fr), (x, ry, rz - rr)], 0.007, M["dark"], segs=6),
    ]
    return parts


def shock(name, top, bottom, M, spring=None):
    parts = [C.tube(name + "Body", [top, bottom], 0.018, M["dark"], segs=10)]
    t = Vector(top)
    b = Vector(bottom)
    n = 9
    pts = []
    for k in range(n * 8 + 1):
        u = k / (n * 8)
        a = 2 * math.pi * n * u
        p = b.lerp(t, 0.15 + 0.7 * u)
        pts.append((p.x + 0.032 * math.cos(a), p.y + 0.032 * math.sin(a) * 0.4, p.z + 0.032 * math.sin(a) * 0.9))
    parts.append(C.tube(name + "Spring", pts, 0.006, spring or M["trim"], segs=4))
    return parts


def pegs(name, peg, M, hanger=True):
    py_, px_, pz = peg
    parts = []
    for sx in (-1, 1):
        parts.append(C.tube(name + f"Peg{sx}", [(sx * (px_ - 0.04), py_, pz), (sx * (px_ + 0.07), py_, pz)], 0.014, M["alu"], segs=8))
        if hanger:
            parts.append(C.box(name + f"Hanger{sx}", (sx * (px_ - 0.05), py_ - 0.03, pz + 0.06), (0.012, 0.12, 0.16), M["alu"], bevel=0.005, rot=(math.radians(25), 0, 0)))
    return parts


def tail_lamp(name, y, z, M, w=0.12, h=0.035, tilt=-10):
    return [C.box(name, (0, y, z), (w, 0.03, h), M["tail"], bevel=0.008, rot=(math.radians(tilt), 0, 0))]


def plate(name, y, z, M):
    parts = [
        C.box(name + "Bracket", (0, y + 0.06, z + 0.08), (0.03, 0.18, 0.02), M["black"], rot=(math.radians(40), 0, 0)),
        C.box(name + "Plate", (0, y, z), (0.17, 0.006, 0.12), C.mat("Plate", (0.85, 0.85, 0.8), rough=0.4), bevel=0.004),
    ]
    for sx in (-1, 1):
        parts.append(C.box(name + f"Ind{sx}", (sx * 0.12, y + 0.04, z + 0.06), (0.04, 0.025, 0.025), M["amber"], bevel=0.006))
    return parts


def radiator(name, y, z, M, w=0.36, h=0.26, tilt=12):
    return [
        C.box(name, (0, y, z), (w, 0.04, h), M["black"], bevel=0.006, rot=(math.radians(-tilt), 0, 0)),
        C.box(name + "Core", (0, y + 0.021, z), (w * 0.92, 0.004, h * 0.9), C.mat("RadCore", (0.12, 0.12, 0.13), metal=0.6, rough=0.6), rot=(math.radians(-tilt), 0, 0)),
    ]
