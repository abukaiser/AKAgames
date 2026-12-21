"""
Highway Dash's three player cars: a sports coupe, a muscle GT and a rally hatch, with modern bodies
modelled in modern.py, each with a driver's cockpit of our own inside.

The bodies are double-sided, so from the driver's seat their roof and pillars make the cabin; only
the glass is one-sided (PlayerGlass), so it is seen from outside but not from in.
Inside: a dashboard, a binnacle with two dials whose needles turn (nodes NeedleSpeed and NeedleRev,
turning about their local -Z in glTF), a steering wheel that turns (node Wheel, about its local -Z)
and a rear-view mirror, all placed from where each body's windscreen is. An empty node, Eye, is
where the driver looks from.

Same conventions as the traffic: +Y forward in Blender, origin on the ground at the centre.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

import common as C  # noqa: E402
import modern as MO  # noqa: E402

# Game car, its body style in modern.py, and its paint.
PLAYERS = [
    ("coupe", "sport", (0.58, 0.01, 0.03)),
    ("muscle", "muscle", (0.015, 0.02, 0.03)),
    ("rally", "rally", (0.02, 0.07, 0.7)),
]


def windscreen(car):
    """The windscreen's bottom and top edges, (y, z) each, from the forward-facing glass."""
    me = car.data
    glass = [i for i, m in enumerate(me.materials) if "Glass" in m.name]
    pts = []
    for p in me.polygons:
        if p.material_index in glass and p.normal.y > 0.3 and p.normal.z > 0.05:
            pts += [me.vertices[v].co for v in p.vertices]
    if not pts:
        raise RuntimeError("no windscreen found")
    bottom = min(pts, key=lambda v: v.z)
    top = max(pts, key=lambda v: v.z)
    return (bottom.y, bottom.z), (top.y, top.z)


def disc(name, center, radius, depth, material, tilt, segs=24):
    """A dial face: a thin cylinder facing the driver (-Y), leaning back by [tilt]."""
    ob = C.cylinder(name, (0, 0, 0), radius, depth, material, axis="Y", segs=segs, smooth=False)
    ob.rotation_euler = (tilt, 0, 0)
    ob.location = center
    return ob


def needle(name, center, length, material, tilt):
    """A needle pointing up its dial, its origin at the dial's centre so it turns about it."""
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=(0.007, 0.004, length), verts=bm.verts)
    bmesh.ops.translate(bm, vec=(0, -0.006, length * 0.4), verts=bm.verts)
    ob = C.obj_from_bmesh(name, bm, material, smooth=False)
    ob.rotation_euler = (tilt, 0, 0)
    ob.location = center
    return ob


def steering_wheel(center, radius, tilt, M):
    """A rim, three spokes and a hub, built round local Y (the column) and leant back by [tilt]."""
    parts = []
    bm = bmesh.new()
    bmesh.ops.create_circle(bm, cap_ends=False, segments=28, radius=radius)
    bmesh.ops.rotate(bm, verts=bm.verts, cent=(0, 0, 0), matrix=Matrix.Rotation(math.pi / 2, 3, "X"))
    pts = [v.co.copy() for v in bm.verts]
    bm.free()
    parts.append(C.tube("Rim", pts + [pts[0]], 0.021, M["rim"], segs=8, cap=False))
    for a in (0.0, 2.2, -2.2):
        tip = Vector((math.sin(a) * radius * 0.95, 0, -math.cos(a) * radius * 0.95))
        parts.append(C.tube(f"Spoke{a}", [Vector((0, 0, 0)), tip], 0.013, M["dash"], segs=6))
    parts.append(C.cylinder("Hub", (0, 0.01, 0), radius * 0.32, 0.05, M["dash"], axis="Y", segs=16))
    parts.append(C.cylinder("Badge", (0, -0.018, 0), radius * 0.12, 0.01, M["chrome"], axis="Y", segs=12))
    wheel = C.join("Wheel", parts)
    wheel.rotation_euler = (tilt, 0, 0)
    wheel.location = center
    return wheel


def cockpit(car, length, width, screen=None):
    M = dict(
        dash=C.mat("Dash", (0.035, 0.036, 0.04), rough=0.75),
        trim=C.mat("DashTrim", (0.12, 0.12, 0.13), metal=0.5, rough=0.35),
        face=C.mat("DialFace", (0.85, 0.86, 0.84), emit=(0.85, 0.9, 1.0), strength=0.6),
        needle=C.mat("Needle", (0.9, 0.12, 0.05), emit=(1.0, 0.15, 0.05), strength=2.5),
        rim=C.mat("WheelRim", (0.03, 0.03, 0.032), rough=0.6),
        chrome=C.mat("Chrome", (0.92, 0.92, 0.94), metal=1.0, rough=0.08),
        mirror=C.mat("MirrorGlass", (0.75, 0.8, 0.86), metal=1.0, rough=0.05),
    )
    lo, hi = MO.bounds(car)
    (yb, zb), (yt, zt) = screen or windscreen(car)
    dx = -width * 0.2
    inner = width - 0.3
    objs = []
    # The dashboard: a slab under the windscreen, the full width of the cabin.
    objs.append(C.box("DashTop", (0, yb - 0.3, zb - 0.06), (inner, 0.62, 0.1), M["dash"], bevel=0.03))
    objs.append(C.box("DashFace", (0, yb - 0.6, zb - 0.22), (inner, 0.06, 0.32), M["dash"]))
    objs.append(C.box("DashTrim", (0, yb - 0.62, zb - 0.13), (inner - 0.1, 0.02, 0.03), M["trim"]))
    # The binnacle over the dials, in front of the driver.
    tilt = math.radians(18)
    lift = 0.03 if screen else 0.0
    objs.append(C.box("Binnacle", (dx, yb - 0.5, zb + 0.03 + lift), (0.46, 0.2, 0.13), M["dash"], bevel=0.03))
    objs.append(C.box("Hood", (dx, yb - 0.53, zb + 0.105 + lift), (0.48, 0.16, 0.02), M["dash"], bevel=0.008))
    dials = []
    for k, name in ((-1, "NeedleSpeed"), (1, "NeedleRev")):
        c = Vector((dx + k * 0.105, yb - 0.6, zb + lift))
        objs.append(disc(f"Ring{k}", c + Vector((0, 0.004, 0)), 0.078, 0.012, M["trim"], tilt))
        objs.append(disc(f"Face{k}", c, 0.07, 0.008, M["face"], tilt))
        dials.append(needle(name, c + Vector((0, -0.006, 0)), 0.058, M["needle"], tilt))
    # The steering wheel, on a column from the dash.
    wc = Vector((dx, yb - 0.8, zb - 0.17))
    objs.append(C.tube("Column", [wc + Vector((0, 0.02, 0)), Vector((dx, yb - 0.55, zb - 0.3))], 0.035, M["dash"], segs=10))
    wheel = steering_wheel(wc, 0.19, -0.42, M)
    # The rear-view mirror under the top of the windscreen.
    objs.append(C.box("MirrorArm", (0, yt - 0.06, zt - 0.05), (0.03, 0.03, 0.08), M["dash"]))
    objs.append(C.box("Mirror", (0, yt - 0.09, zt - 0.1), (0.21, 0.04, 0.06), M["dash"], bevel=0.015))
    objs.append(C.box("MirrorFace", (0, yt - 0.112, zt - 0.1), (0.185, 0.005, 0.045), M["mirror"]))
    dash = C.join("Dash", objs)
    eye = bpy.data.objects.new("Eye", None)
    # As in a real car: the wheel half a metre ahead, the dials seen through its top.
    ez = min(zb + 0.33, hi.z - 0.12) if screen else min(zb + 0.27, hi.z - 0.12)
    eye.location = (dx, yb - 1.25, ez)
    bpy.context.scene.collection.objects.link(eye)
    return [dash, wheel, eye] + dials


def one_sided_glass(car):
    """From inside, the driver sees through the glass: it is drawn only from outside."""
    glass = C.mat("PlayerGlass", (0.03, 0.04, 0.05), metal=0.2, rough=0.08)
    glass.use_backface_culling = True
    me = car.data
    for i, m in enumerate(me.materials):
        if m.name.startswith("CarGlass"):
            me.materials[i] = glass


def rally_kit(car, length, width):
    """The rally car's kit: a roof spoiler, twin white stripes, side bands and a pair of spot lamps."""
    st = MO.STYLES["rally"]
    surf = MO.Surface(car)
    black = C.mat("GlossBlack", (0.008, 0.008, 0.01), metal=0.4, rough=0.1)
    white = C.mat("White", (0.88, 0.89, 0.9), rough=0.35, coat=0.6)
    lamp = C.mat("CarHead", (1.0, 0.98, 0.94), emit=(1.0, 0.97, 0.92), strength=3.0)
    roof, rear = st["roof"], st["roof_r"] * length
    parts = [
        C.box("Spoiler", (0, rear - 0.12, roof - 0.01), (width * 0.72, 0.34, 0.035), black, bevel=0.01),
    ]
    for k in (-1, 1):
        parts.append(C.box(f"SpoilerFin{k}", (k * width * 0.35, rear - 0.12, roof - 0.05), (0.03, 0.34, 0.1), black))
        # Twin stripes over the bonnet and the roof.
        x0, x1 = k * 0.09, k * 0.24
        lo, hi = min(x0, x1), max(x0, x1)
        parts.append(surf.patch(f"StripeB{k}", "z", 1, (lo, hi), (st["ws"] * length + 0.05, length / 2 - 0.12), white, out=0.006, nu=2, nv=10, depth=0.6))
        parts.append(surf.patch(f"StripeR{k}", "z", 1, (lo, hi), (rear + 0.05, st["roof_f"] * length - 0.05), white, out=0.006, nu=2, nv=6, depth=0.2))
        # A band along each side.
        parts.append(surf.patch(f"Band{k}", "x", k, (-length * 0.3, length * 0.26), (0.5, 0.58), white, out=0.006, nu=10, nv=1))
        # Spot lamps on the bumper.
        h = surf.hit((k * 0.3, 20, st["head_z"] - 0.16), (0, -1, 0))
        if h:
            y = h[0].y
            parts.append(C.cylinder(f"Pod{k}", (k * 0.3, y + 0.04, st["head_z"] - 0.16), 0.085, 0.08, black, axis="Y", segs=16))
            parts.append(C.cylinder(f"PodLamp{k}", (k * 0.3, y + 0.085, st["head_z"] - 0.16), 0.07, 0.01, lamp, axis="Y", segs=16))
    return C.join("RallyKit", parts)


def build(name, style, paint):
    objs, screen = MO.car(style)
    car = objs[0]
    length, width = MO.STYLES[style]["L"], MO.STYLES[style]["W"]
    bpy.data.materials["Paint"].node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (*paint, 1)
    one_sided_glass(car)
    extra = [rally_kit(car, length, width)] if name == "rally" else []
    return objs + extra + cockpit(car, length, width, screen)


def city_cockpit():
    """
    City Missions' cockpit, the same in every car: the dashboard, dials and steering wheel of the
    player cars above, built round the driver's eye at the origin (the car's centre line 0.37 m to
    the right), for the game to place at the eye of whichever car you drive.
    """
    M = dict(
        dash=C.mat("Dash", (0.035, 0.036, 0.04), rough=0.75),
        trim=C.mat("DashTrim", (0.12, 0.12, 0.13), metal=0.5, rough=0.35),
        face=C.mat("DialFace", (0.85, 0.86, 0.84), emit=(0.85, 0.9, 1.0), strength=0.6),
        needle=C.mat("Needle", (0.9, 0.12, 0.05), emit=(1.0, 0.15, 0.05), strength=2.5),
        rim=C.mat("WheelRim", (0.03, 0.03, 0.032), rough=0.6),
        chrome=C.mat("Chrome", (0.92, 0.92, 0.94), metal=1.0, rough=0.08),
    )
    # As if the windscreen began 1.25 m ahead of the eye and 0.27 m below it, as in the player cars.
    yb, zb = 1.25, -0.27
    cx = 0.37
    inner = 1.5
    tilt = math.radians(18)
    objs = [
        # A shallower dashboard than the player cars', so it stays inside shorter bonnets.
        C.box("DashTop", (cx, 0.78, zb - 0.06), (inner, 0.36, 0.1), M["dash"], bevel=0.03),
        C.box("DashFace", (cx, yb - 0.6, zb - 0.22), (inner, 0.06, 0.32), M["dash"]),
        C.box("DashTrim", (cx, yb - 0.62, zb - 0.13), (inner - 0.1, 0.02, 0.03), M["trim"]),
        C.box("Binnacle", (0, yb - 0.5, zb + 0.03), (0.46, 0.2, 0.13), M["dash"], bevel=0.03),
        C.box("Hood", (0, yb - 0.53, zb + 0.105), (0.48, 0.16, 0.02), M["dash"], bevel=0.008),
    ]
    dials = []
    for k, name in ((-1, "NeedleSpeed"), (1, "NeedleRev")):
        c = Vector((k * 0.105, yb - 0.6, zb + 0.0))
        objs.append(disc(f"Ring{k}", c + Vector((0, 0.004, 0)), 0.078, 0.012, M["trim"], tilt))
        objs.append(disc(f"Face{k}", c, 0.07, 0.008, M["face"], tilt))
        dials.append(needle(name, c + Vector((0, -0.006, 0)), 0.058, M["needle"], tilt))
    wc = Vector((0, yb - 0.8, zb - 0.17))
    objs.append(C.tube("Column", [wc + Vector((0, 0.02, 0)), Vector((0, yb - 0.55, zb - 0.3))], 0.035, M["dash"], segs=10))
    wheel = steering_wheel(wc, 0.19, -0.42, M)
    dash = C.join("Dash", objs)
    return [dash, wheel] + dials


def main():
    if sys.argv[1:] == ["cockpit"]:
        out = os.path.join(C.ASSETS, "cockpit_city.glb")
        C.export_glb(out, city_cockpit())
        print("wrote", out, os.path.getsize(out) // 1024, "KiB")
        return
    only = sys.argv[1:] if len(sys.argv) > 1 else None
    for name, style, paint in PLAYERS:
        if only and name not in only:
            continue
        objs = build(name, style, paint)
        out = os.path.join(C.ASSETS, f"player_{name}.glb")
        C.export_glb(out, objs)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB")


if __name__ == "__main__":
    main()
