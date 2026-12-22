"""
Highway Dash's three player cars: a sports coupe, a muscle GT and a rally hatch, with modern bodies
modelled in modern.py, each with a driver's cockpit of our own inside.

The bodies are double-sided, so from the driver's seat their roof and pillars make the cabin; only
the glass is one-sided (PlayerGlass), so it is seen from outside but not from in.
Inside: a dashboard, a digital cluster whose two needles turn (nodes NeedleSpeed and NeedleRev,
turning about their local -Z in glTF), a steering wheel that turns (node Wheel, about its local -Z)
a centre screen and mirrors, all placed from where each body's windscreen is. An empty node, Eye, is
where the driver looks from. Empties MirrorC (the rear-view mirror), MirrorL and MirrorR (the door
mirrors) sit on each mirror's glass: their X and Y axes span half its width and height, their Z
faces the driver. The game draws the view behind into them.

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
import dash as D  # noqa: E402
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


def needle(name, center, length, material, tilt, width=0.007):
    """A needle pointing up its dial, its origin at the dial's centre so it turns about it."""
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=(width, 0.004, length), verts=bm.verts)
    bmesh.ops.translate(bm, vec=(0, -0.006, length * 0.4), verts=bm.verts)
    # Tapered towards the tip.
    for v in bm.verts:
        if v.co.z > 0:
            v.co.x *= 0.45
    ob = C.obj_from_bmesh(name, bm, material, smooth=False)
    ob.rotation_euler = (tilt, 0, 0)
    ob.location = center
    return ob


# ---------------------------------------------------------------- pictures for the screens

TMP = os.path.join(os.environ.get("TMPDIR", "/tmp"), "moto3d_player")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_LIGHT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"

# The instrument cluster: a screen CLUSTER_W by CLUSTER_H metres, its two dials GAUGE_DX either side
# of its centre, GAUGE_R across. Each dial sweeps 270 degrees, as the needles do in the game.
CLUSTER_W, CLUSTER_H = 0.46, 0.17
GAUGE_DX, GAUGE_R = 0.135, 0.07


def cluster_picture():
    """The digital cluster: a speedometer to 300 km/h, a rev counter to 8 with its red line, and between them the gear and a road."""
    from PIL import Image, ImageDraw, ImageFont
    os.makedirs(TMP, exist_ok=True)
    W, H = 1024, int(1024 * CLUSTER_H / CLUSTER_W)
    S = 2  # drawn at twice the size, then shrunk, for smooth edges
    im = Image.new("RGB", (W * S, H * S), (6, 9, 15))
    d = ImageDraw.Draw(im)
    for y in range(H * S):  # a faint glow towards the middle
        t = 1 - abs(y / (H * S) - 0.5) * 2
        c = (int(6 + 8 * t), int(9 + 12 * t), int(15 + 20 * t))
        d.line([(0, y), (W * S, y)], fill=c)

    def f(size, light=False):
        return ImageFont.truetype(FONT_LIGHT if light else FONT, size * S)

    def arc(cx, cy, r, a0, a1, width, fill):
        # Angles clockwise from straight up, in degrees, as the needles turn.
        d.arc([cx - r, cy - r, cx + r, cy + r], a0 - 90, a1 - 90, fill=fill, width=width)

    def at(cx, cy, r, a):
        t = math.radians(a)
        return cx + r * math.sin(t), cy - r * math.cos(t)

    def text(xy, s, font, fill):
        b = d.textbbox((0, 0), s, font=font)
        d.text((xy[0] - (b[2] + b[0]) / 2, xy[1] - (b[3] + b[1]) / 2), s, font=font, fill=fill)

    def gauge(cx, labels, minor, red_from, accent, unit, name):
        r = GAUGE_R / CLUSTER_W * W * S
        cy = H * S / 2 + 6 * S
        d.ellipse([cx - r * 1.04, cy - r * 1.04, cx + r * 1.04, cy + r * 1.04], fill=(10, 14, 22), outline=(40, 48, 62), width=2 * S)
        arc(cx, cy, r * 0.97, -135, 135, int(r * 0.05), (28, 36, 50))
        arc(cx, cy, r * 0.97, -135, -135 + 270 * min(red_from, 1.0), int(r * 0.05), accent)
        if red_from < 1:
            arc(cx, cy, r * 0.97, -135 + 270 * red_from, 135, int(r * 0.05), (235, 40, 40))
        n = (len(labels) - 1) * minor
        for k in range(n + 1):
            a = -135 + 270 * k / n
            major = k % minor == 0
            hot = k / n >= red_from
            col = (235, 60, 50) if hot else ((235, 240, 248) if major else (120, 132, 150))
            d.line([at(cx, cy, r * (0.78 if major else 0.85), a), at(cx, cy, r * 0.91, a)], fill=col, width=(5 if major else 3) * S)
        for k, lab in enumerate(labels):
            a = -135 + 270 * k / (len(labels) - 1)
            hot = k / (len(labels) - 1) >= red_from
            text(at(cx, cy, r * 0.62, a), lab, f(20), (240, 80, 70) if hot else (226, 232, 242))
        text((cx, cy + r * 0.42), unit, f(15, light=True), (140, 152, 170))
        text((cx, cy + r * 0.62), name, f(13, light=True), accent)
        d.ellipse([cx - r * 0.1, cy - r * 0.1, cx + r * 0.1, cy + r * 0.1], fill=(30, 36, 46))

    gx = GAUGE_DX / CLUSTER_W * W * S
    gauge(W * S / 2 - gx, [str(k) for k in range(0, 301, 50)], 5, 1.01, (40, 190, 255), "km/h", "SPEED")
    gauge(W * S / 2 + gx, [str(k) for k in range(9)], 2, 6.5 / 8, (255, 170, 40), "x1000 rpm", "REVS")
    # Between the dials: the gear, a road ahead and a few lamps.
    cx = W * S / 2
    text((cx, H * S * 0.22), "D", f(54), (240, 244, 250))
    text((cx, H * S * 0.37), "SPORT", f(14), (40, 190, 255))
    top, bot = H * S * 0.47, H * S * 0.86
    d.polygon([(cx - 12 * S, top), (cx + 12 * S, top), (cx + 58 * S, bot), (cx - 58 * S, bot)], fill=(30, 38, 52))
    for k in range(4):
        y0 = top + (bot - top) * k / 4 + 4 * S
        y1 = y0 + (bot - top) / 8
        w0, w1 = 1.5 * S + k * 0.7 * S, 1.5 * S + (k + 0.5) * 0.7 * S
        d.polygon([(cx - w0, y0), (cx + w0, y0), (cx + w1, y1), (cx - w1, y1)], fill=(220, 226, 236))
    for k, col in enumerate([(60, 220, 120), (40, 190, 255), (250, 200, 60)]):
        x = cx + (k - 1) * 28 * S
        d.ellipse([x - 5 * S, H * S * 0.92 - 5 * S, x + 5 * S, H * S * 0.92 + 5 * S], fill=col)
    path = os.path.join(TMP, "cluster.png")
    im.resize((W, H), Image.LANCZOS).save(path)
    return path


def map_picture():
    """The centre screen: a night-mode map with your route, and a strip of buttons under it."""
    from PIL import Image, ImageDraw, ImageFont
    os.makedirs(TMP, exist_ok=True)
    W, H = 512, 320
    im = Image.new("RGB", (W, H), (14, 20, 30))
    d = ImageDraw.Draw(im)
    for k in range(-4, 12):  # side streets
        d.line([(k * 60 - 40, 0), (k * 60 + 80, H)], fill=(30, 40, 56), width=5)
        d.line([(0, k * 40), (W, k * 40 - 70)], fill=(26, 34, 48), width=4)
    d.polygon([(330, 0), (512, 0), (512, 120), (400, 90)], fill=(18, 44, 40))  # a park
    d.line([(150, H), (210, 200), (250, 120), (330, 40), (380, 0)], fill=(60, 70, 88), width=22)  # the highway
    d.line([(150, H), (210, 200), (250, 120), (330, 40), (380, 0)], fill=(40, 170, 255), width=10)  # your route
    d.polygon([(210, 214), (198, 240), (210, 232), (222, 240)], fill=(255, 255, 255))  # you
    d.rectangle([0, H - 54, W, H], fill=(8, 12, 18))
    font = ImageFont.truetype(FONT, 22)
    for k, lab in enumerate(["NAV", "MEDIA", "PHONE", "CAR"]):
        x = 64 + k * 128
        b = d.textbbox((0, 0), lab, font=font)
        d.text((x - (b[2] - b[0]) / 2, H - 40), lab, font=font, fill=(40, 170, 255) if k == 0 else (170, 180, 196))
    path = os.path.join(TMP, "map.png")
    im.save(path)
    return path


def screen_mat(name, path, strength):
    """A glowing screen showing the picture at [path]."""
    m = C.mat(name, (0.02, 0.02, 0.03), rough=0.15, image=path)
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    tex = next(n for n in nt.nodes if n.type == "TEX_IMAGE")
    nt.links.new(tex.outputs["Color"], b.inputs["Emission Color"])
    b.inputs["Emission Strength"].default_value = strength
    return m


def quad(name, center, right, up, material, uv=True):
    """A flat rectangle at [center], spanning +-[right] and +-[up] (vectors), facing right x up's way round: towards the driver."""
    bm = bmesh.new()
    layer = bm.loops.layers.uv.new() if uv else None
    c = Vector(center)
    vs = [bm.verts.new(c - right - up), bm.verts.new(c + right - up), bm.verts.new(c + right + up), bm.verts.new(c - right + up)]
    face = bm.faces.new(vs)
    if face.normal.dot(right.cross(up)) < 0:
        face.normal_flip()
    if layer is not None:
        for loop in face.loops:
            p = loop.vert.co - c
            loop[layer].uv = (0.5 + p.dot(right) / right.length_squared / 2, 0.5 + p.dot(up) / up.length_squared / 2)
    return C.obj_from_bmesh(name, bm, material, smooth=False)


def leaning(tilt):
    """The right and up directions of something facing the driver, leant back by [tilt] radians."""
    return Vector((1, 0, 0)), Vector((0, math.sin(tilt), math.cos(tilt)))


def mirror(name, center, half_w, half_h, eye, look, M):
    """
    A mirror's glass at [center], turned so that from [eye] it shows the road along [look], with an
    empty [name] on it for the game: placed at the glass, its X and Y spanning half its width and
    height, its Z facing the driver. The game draws the view behind into it.
    """
    c = Vector(center)
    to_eye = (Vector(eye) - c).normalized()
    n = (to_eye + Vector(look).normalized()).normalized()  # facing half way between, as a mirror must
    fwd = -n
    right = fwd.cross(Vector((0, 0, 1))).normalized()
    up = right.cross(fwd).normalized()
    glass = quad(name + "Glass", c, right * half_w, up * half_h, M["mirror"], uv=False)
    rim = quad(name + "Rim", c + fwd * 0.004, right * (half_w + 0.012), up * (half_h + 0.012), M["dash"], uv=False)
    e = bpy.data.objects.new(name, None)
    # Blender's -Y (towards the driver) becomes glTF +Z, its Z becomes glTF Y.
    e.matrix_world = Matrix((
        (right.x * half_w, -n.x, up.x * half_h, c.x),
        (right.y * half_w, -n.y, up.y * half_h, c.y),
        (right.z * half_w, -n.z, up.z * half_h, c.z),
        (0, 0, 0, 1),
    ))
    bpy.context.scene.collection.objects.link(e)
    return [glass, rim], e


def round_wheel(center, radius, tilt, M):
    """City Missions' wheel: a round rim, three spokes and a hub, built round local Y (the column) and leant back by [tilt]."""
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


def steering_wheel(center, radius, tilt, M):
    """A flat-bottomed sports wheel: a thick rim with a marker at the top, three flat spokes and a hub, round local Y, leant back by [tilt]."""
    parts = []
    pts = []
    for k in range(40):
        a = 2 * math.pi * k / 40
        x, z = math.sin(a) * radius, math.cos(a) * radius
        z = max(z, -radius * 0.78)  # the flat bottom
        pts.append(Vector((x, 0, z)))
    parts.append(C.tube("Rim", pts + [pts[0]], 0.025, M["rim"], segs=10, cap=False))
    top = [Vector((math.sin(a) * radius, -0.001, math.cos(a) * radius)) for a in (-0.1, -0.05, 0, 0.05, 0.1)]
    parts.append(C.tube("Marker", top, 0.0262, M["marker"], segs=10))
    for a, w in ((math.pi / 2, 0.05), (-math.pi / 2, 0.05), (math.pi, 0.06)):
        tip = Vector((math.sin(a) * radius * 0.92, 0, math.cos(a) * radius * 0.92 * (0.8 if a == math.pi else 1)))
        mid = tip / 2
        length = tip.length
        spoke = C.box(f"Spoke{a:.1f}", (0, 0, 0), (length, 0.02, w), M["dash"], bevel=0.008)
        spoke.rotation_euler = (0, -math.atan2(tip.z, tip.x), 0)
        spoke.location = mid
        parts.append(spoke)
        trim = C.box(f"SpokeTrim{a:.1f}", (0, 0, 0), (length * 0.8, 0.004, 0.012), M["alloy"])
        trim.rotation_euler = spoke.rotation_euler
        trim.location = mid + Vector((0, -0.012, 0))
        parts.append(trim)
    parts.append(C.cylinder("Hub", (0, 0.01, -0.01), radius * 0.36, 0.06, M["dash"], axis="Y", segs=20))
    parts.append(C.cylinder("HubFace", (0, -0.022, -0.01), radius * 0.3, 0.008, M["hub"], axis="Y", segs=20))
    parts.append(C.cylinder("Badge", (0, -0.027, -0.01), radius * 0.1, 0.006, M["alloy"], axis="Y", segs=14))
    wheel = C.join("Wheel", parts)
    wheel.rotation_euler = (tilt, 0, 0)
    wheel.location = center
    return wheel


def pillar(car, side):
    """The windscreen's edge on [side]: its bottom and top corners (x, y, z), from the forward-facing glass."""
    me = car.data
    glass = [i for i, m in enumerate(me.materials) if "Glass" in m.name]
    pts = []
    for p in me.polygons:
        if p.material_index in glass and p.normal.y > 0.3 and p.normal.z > 0.05:
            pts += [me.vertices[v].co.copy() for v in p.vertices]
    zs = sorted(v.z for v in pts)
    lo, hi = zs[0], zs[-1]
    low = [v for v in pts if v.z < lo + (hi - lo) * 0.12]
    top = [v for v in pts if v.z > hi - (hi - lo) * 0.12]
    b = max(low, key=lambda v: side * v.x)
    t = max(top, key=lambda v: side * v.x)
    return (b.x - side * 0.02, b.y, b.z), (t.x - side * 0.04, t.y, t.z)


def face(name, center, radius, material, tilt):
    """A round dial face leaning back by [tilt], its picture mapped flat across it."""
    ob = C.cylinder(name, (0, 0, 0), radius, 0.004, material, axis="Y", segs=40, smooth=False)
    me = ob.data
    uvl = me.uv_layers.new()
    for poly in me.polygons:
        for li in poly.loop_indices:
            v = me.vertices[me.loops[li].vertex_index].co
            uvl.data[li].uv = (0.5 + v.x / (2 * radius), 0.5 + v.z / (2 * radius))
    ob.rotation_euler = (tilt, 0, 0)
    ob.location = center
    return ob


def classic_wheel(radius, M):
    """A round three-spoke wheel with a big padded centre, built round local Y facing the driver (-Y), not yet placed."""
    parts = []
    pts = [Vector((math.sin(a) * radius, 0, math.cos(a) * radius)) for a in (2 * math.pi * k / 48 for k in range(48))]
    parts.append(C.tube("Rim", pts + [pts[0]], 0.024, M["rim"], segs=12, cap=False))
    for a, w in ((math.pi / 2, 0.06), (-math.pi / 2, 0.06), (math.pi, 0.05)):
        tip = Vector((math.sin(a) * radius * 0.95, 0.01, math.cos(a) * radius * 0.95))
        mid = tip / 2
        spoke = C.box(f"Spoke{a:.1f}", (0, 0, 0), (tip.length, 0.03, w), M["dash"], bevel=0.01)
        spoke.rotation_euler = (0, -math.atan2(tip.z, tip.x), 0)
        spoke.location = mid
        parts.append(spoke)
        if a != math.pi:
            trim = C.box(f"SpokeTrim{a:.1f}", (0, 0, 0), (tip.length * 0.5, 0.004, 0.008), M["alloy"])
            trim.rotation_euler = spoke.rotation_euler
            trim.location = tip * 0.72 + Vector((0, -0.017, -0.022))
            parts.append(trim)
            # Buttons on the side spokes.
            for b in range(2):
                parts.append(C.box(f"Btn{a:.1f}{b}", tip * (0.55 + b * 0.14) + Vector((0, -0.017, 0.01)), (0.022, 0.008, 0.018), M["button"], bevel=0.004))
    # The padded centre with the horn, and a silver ring round it.
    pad = C.sphere("Pad", (0, 0.0, -0.01), radius * 0.42, M["rim"], scale=(1.0, 0.32, 0.82), segs=28, rings=12)
    parts.append(pad)
    parts.append(C.box("PadRing", (0, -radius * 0.11, -0.01), (radius * 0.5, 0.004, radius * 0.42), M["alloy"], bevel=0.03))
    parts.append(C.box("PadFace", (0, -radius * 0.125, -0.01), (radius * 0.46, 0.004, radius * 0.38), M["rim"], bevel=0.03))
    parts.append(C.cylinder("Badge", (0, -radius * 0.135, -0.005), radius * 0.075, 0.004, M["alloy"], axis="Y", segs=16))
    return parts


def hands_on_wheel(radius, M):
    """The driver's hands on the rim at ten to two, and their forearms back towards the elbows, in the wheel's own space."""
    parts = []
    for sx in (-1, 1):
        a = sx * math.radians(62)
        radial = Vector((math.sin(a), 0, math.cos(a)))
        tangent = Vector((math.cos(a), 0, -math.sin(a)))
        p = radial * radius
        # The back of the hand on the driver's side of the rim, the fingers round the far side.
        hand = C.sphere(f"Hand{sx}", (0, 0, 0), 0.05, M["skin"], scale=(0.75, 0.55, 1.0), segs=18, rings=10)
        hand.rotation_euler = (0, -a, 0)
        hand.location = p + Vector((0, -0.03, 0)) + radial * 0.008
        parts.append(hand)
        for f in range(4):
            along = (f - 1.5) * 0.021
            c = p + tangent * along
            pts = []
            for t in (200, 150, 100, 50, 0, -40):
                tt = math.radians(t)
                pts.append(c + radial * (0.034 * math.cos(tt)) + Vector((0, 0.034 * math.sin(tt) * -1 + 0.0, 0)))
            parts.append(C.smooth_tube(f"Finger{sx}{f}", pts, 0.0105, M["skin"], segs=8))
        # The thumb along the inside of the rim.
        parts.append(C.smooth_tube(f"Thumb{sx}", [p - radial * 0.02 + Vector((0, -0.035, 0)), p - radial * 0.035 + Vector((0, -0.01, 0)) - tangent * sx * 0.02, p - radial * 0.03 + Vector((0, 0.012, 0)) - tangent * sx * 0.035], 0.012, M["skin"], segs=8))
        # The forearm, down and back to the elbow, out of sight.
        wrist = p + Vector((0, -0.07, 0)) + radial * 0.005
        elbow = Vector((sx * 0.42, -0.5, -0.34))
        parts.append(C.smooth_tube(f"Wrist{sx}", [p + Vector((0, -0.035, 0)), wrist], 0.027, M["skin"], segs=12))
        parts.append(C.smooth_tube(f"Forearm{sx}", [wrist, wrist.lerp(elbow, 0.5) + Vector((0, 0, -0.01)), elbow], 0.032, M["skin"], segs=14))
        parts.append(C.smooth_tube(f"Cuff{sx}", [wrist.lerp(elbow, 0.7), elbow], 0.042, M["sleeve"], segs=14))
    return parts


def cockpit(car, length, width, screen=None):
    """
    The driver's place, as in a real car: a soft dashboard, a hooded binnacle with two big round
    dials (revs and speed) and two small ones (fuel and water) between, a centre console with air
    vents, a radio and the hazard switch, a round three-spoke wheel with your hands on it at ten to
    two, and mirrors that work: the rear-view one under the top of the windscreen and the glass of
    the door mirrors.
    """
    M = dict(
        dash=C.mat("Dash", (0.12, 0.122, 0.13), rough=0.7),
        soft=C.mat("DashSoft", (0.09, 0.09, 0.095), rough=0.85),
        trim=C.mat("DashTrim", (0.3, 0.3, 0.32), metal=0.6, rough=0.3),
        alloy=C.mat("Alloy", (0.72, 0.73, 0.76), metal=1.0, rough=0.22),
        needle=C.mat("Needle", (0.95, 0.25, 0.05), emit=(1.0, 0.3, 0.06), strength=3.0),
        rim=C.mat("WheelRim", (0.05, 0.05, 0.055), rough=0.45),
        button=C.mat("WheelButton", (0.1, 0.1, 0.11), rough=0.4),
        vent=C.mat("Vent", (0.012, 0.012, 0.014), rough=0.7),
        mirror=C.mat("MirrorGlass", (0.05, 0.06, 0.07), metal=1.0, rough=0.05),
        skin=C.mat("Skin", (0.8, 0.55, 0.4), rough=0.55, emit=(0.8, 0.55, 0.4), strength=0.12),
        sleeve=C.mat("Sleeve", (0.1, 0.12, 0.16), rough=0.85),
        hazard=C.mat("Hazard", (0.85, 0.05, 0.04), emit=(0.9, 0.06, 0.04), strength=0.6),
        radio=screen_mat("Radio", map_picture(), 0.9),
        speedo=screen_mat("Speedo", D.dial_picture("car_speedo", 300, 20, "km/h", (14, 14, 16), (240, 240, 236), (255, 150, 60), window=False), 1.1),
        tacho=screen_mat("Tacho", D.dial_picture("car_tacho", 8, 1, "x1000 r/min", (14, 14, 16), (240, 240, 236), (255, 150, 60), red=6.5, window=False), 1.1),
        small=screen_mat("Gauge", D.dial_picture("car_gauge", 4, 1, "", (14, 14, 16), (240, 240, 236), (255, 150, 60), red=3.5, window=False), 0.9),
    )
    lo, hi = MO.bounds(car)
    (yb, zb), (yt, zt) = screen or windscreen(car)
    dx = -width * 0.13
    inner = width - 0.3
    objs = []
    # Grey trims over the windscreen pillars from inside, slim so they hide little of the road.
    for side in (-1, 1):
        (bx, by, bz), (tx, ty, tz) = pillar(car, side)
        objs.append(C.smooth_tube(f"PillarTrim{side}", [Vector((bx, by + 0.02, bz - 0.02)), Vector(((bx + tx) / 2, (by + ty) / 2, (bz + tz) / 2)), Vector((tx, ty - 0.02, tz + 0.01))], 0.042, M["soft"], segs=12))
    # The dashboard: a soft top under the windscreen, the full width of the cabin, over a face with
    # a silver strip along it.
    objs.append(C.box("DashTop", (0, yb - 0.3, zb - 0.1), (inner, 0.62, 0.1), M["soft"], bevel=0.045))
    objs.append(C.box("DashFace", (0, yb - 0.6, zb - 0.2), (inner, 0.1, 0.3), M["dash"], bevel=0.03))
    objs.append(C.box("DashTrim", (0, yb - 0.652, zb - 0.12), (inner - 0.1, 0.012, 0.022), M["trim"], bevel=0.004))
    objs.append(C.box("Knee", (dx, yb - 0.66, zb - 0.36), (0.6, 0.16, 0.2), M["dash"], bevel=0.05))
    # A round vent at the far end, by the door, and another beyond the console.
    for vx in (-inner / 2 + 0.11, inner / 2 - 0.11):
        objs.append(C.cylinder(f"VentRing{vx}", (vx, yb - 0.655, zb - 0.16), 0.055, 0.03, M["alloy"], axis="Y", segs=24))
        objs.append(C.cylinder(f"Vent{vx}", (vx, yb - 0.668, zb - 0.16), 0.045, 0.012, M["vent"], axis="Y", segs=24))
        for k in range(3):
            objs.append(C.box(f"VentVane{vx}{k}", (vx, yb - 0.676, zb - 0.18 + k * 0.02), (0.08, 0.006, 0.004), M["trim"]))
    # The binnacle: a hood over the dials, in front of the driver. Set low, so the dials sit
    # under the road ahead rather than across it.
    tilt = math.radians(18)
    low = 0.09
    cc = Vector((dx, yb - 0.6, zb + 0.02 - low))
    objs.append(C.box("Binnacle", (dx, yb - 0.52, zb - low), (0.44, 0.16, 0.2), M["dash"], bevel=0.05))
    objs.append(C.loft("Hood", [(yb - 0.66, dx, zb + 0.1 - low, 0.24, 0.025), (yb - 0.56, dx, zb + 0.125 - low, 0.25, 0.03), (yb - 0.44, dx, zb + 0.1 - low, 0.23, 0.02)], M["soft"], n=16, power=2.6))
    dials = []
    for k, name, mat in ((-1, "NeedleRev", "tacho"), (1, "NeedleSpeed", "speedo")):
        c = cc + Vector((k * 0.1, 0, 0))
        objs.append(face(f"Cup{k}", c + Vector((0, 0.03, -0.007)), 0.08, M["dash"], tilt))
        objs.append(face(f"Bezel{k}", c + Vector((0, 0.006, -0.0015)), 0.077, M["alloy"], tilt))
        objs.append(face(f"Face{k}", c, 0.07, M[mat], tilt))
        dials.append(needle(name, c + Vector((0, -0.004, 0)), 0.058, M["needle"], tilt, width=0.006))
        objs.append(disc(f"Cap{k}", c + Vector((0, -0.01, 0)), 0.009, 0.008, M["trim"], tilt, segs=12))
    # Fuel and water between them, their needles fixed.
    for k, z in enumerate((0.035, -0.03)):
        c = cc + Vector((0, 0.004, z))
        objs.append(face(f"SmallBezel{k}", c + Vector((0, 0.004, 0)), 0.03, M["alloy"], tilt))
        objs.append(face(f"Small{k}", c, 0.026, M["small"], tilt))
        nd = needle(f"SmallNeedle{k}", c + Vector((0, -0.004, 0)), 0.02, M["needle"], tilt, width=0.004)
        nd.rotation_euler = (tilt, math.radians(30 - 70 * k), 0)
        objs.append(nd)
    # The centre console: vents over a radio and the hazard switch, in a silver surround.
    cx = dx + 0.5
    objs.append(C.box("Console", (cx, yb - 0.62, zb - 0.22), (0.3, 0.12, 0.36), M["dash"], bevel=0.03))
    objs.append(C.box("ConsoleTrim", (cx, yb - 0.68, zb - 0.2), (0.28, 0.01, 0.32), M["alloy"], bevel=0.02))
    objs.append(C.box("ConsoleFace", (cx, yb - 0.688, zb - 0.2), (0.24, 0.01, 0.28), M["dash"], bevel=0.015))
    for vx in (-0.075, 0.075):
        objs.append(C.box(f"CVent{vx}", (cx + vx, yb - 0.695, zb - 0.1), (0.1, 0.006, 0.06), M["vent"]))
        for k in range(4):
            objs.append(C.box(f"CVane{vx}{k}", (cx + vx, yb - 0.7, zb - 0.122 + k * 0.015), (0.09, 0.004, 0.004), M["trim"]))
    objs.append(C.box("RadioScreen", (cx, yb - 0.695, zb - 0.18), (0.13, 0.004, 0.045), M["radio"]))
    objs.append(C.box("Hazard", (cx, yb - 0.7, zb - 0.225), (0.025, 0.012, 0.018), M["hazard"], bevel=0.003))
    for k in range(6):
        objs.append(C.box(f"RBtn{k}", (cx - 0.09 + k * 0.036, yb - 0.698, zb - 0.255), (0.026, 0.008, 0.014), M["trim"], bevel=0.003))
    for kx in (-0.07, 0.07):
        objs.append(C.cylinder(f"Knob{kx}", (cx + kx, yb - 0.7, zb - 0.3), 0.02, 0.02, M["alloy"], axis="Y", segs=16))
    # The door's armrest and handle, beside you.
    side = -width / 2 + 0.12
    objs.append(C.box("DoorRest", (side, yb - 1.25, zb - 0.2), (0.1, 0.6, 0.06), M["dash"], bevel=0.02))
    objs.append(C.box("DoorHandle", (side + 0.01, yb - 0.95, zb - 0.1), (0.03, 0.12, 0.03), M["alloy"], bevel=0.01))
    # The wheel on its column, with your hands on it.
    wc = Vector((dx, yb - 0.9, zb - 0.17))
    objs.append(C.tube("Column", [wc + Vector((0, 0.03, -0.01)), Vector((dx, yb - 0.55, zb - 0.22))], 0.045, M["dash"], segs=12))
    wtilt = -0.42
    wheel = C.join("Wheel", classic_wheel(0.18, M) + hands_on_wheel(0.18, M))
    wheel.rotation_euler = (wtilt, 0, 0)
    wheel.location = wc
    eye = Vector((dx, yb - 1.3, min(zb + 0.18, hi.z - 0.16)))
    # The rear-view mirror under the top of the windscreen, and the door mirrors' glass.
    mc = Vector((0, yt - 0.1, zt - 0.11))
    objs.append(C.box("MirrorArm", (0, yt - 0.06, zt - 0.05), (0.03, 0.03, 0.08), M["dash"]))
    objs.append(C.box("Mirror", (0, mc.y + 0.025, mc.z), (0.3, 0.04, 0.085), M["dash"], bevel=0.015))
    parts, e = mirror("MirrorC", mc, 0.135, 0.034, eye, (0, -1, 0), M)
    objs += parts
    markers = [e]
    for side, (c, w, h) in MO.MIRRORS.items():
        parts, e = mirror("MirrorL" if side < 0 else "MirrorR", c + Vector((0, -0.004, 0)), w / 2 - 0.006, h / 2 - 0.006, eye, (side * 0.16, -1, 0), M)
        objs += parts
        markers.append(e)
    dash = C.join("Dash", objs)
    e = bpy.data.objects.new("Eye", None)
    e.location = eye
    bpy.context.scene.collection.objects.link(e)
    return [dash, wheel, e] + dials + markers


def open_cabin(car):
    """The body's deck under the glasshouse, which stands in for a cabin on the traffic, goes: the cockpit sits there."""
    me = car.data
    names = [m.name for m in me.materials]
    if "Interior" not in names:
        return
    k = names.index("Interior")
    bm = bmesh.new()
    bm.from_mesh(me)
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if f.material_index == k], context="FACES")
    bm.to_mesh(me)
    bm.free()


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
    open_cabin(car)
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
    wheel = round_wheel(wc, 0.19, -0.42, M)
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
