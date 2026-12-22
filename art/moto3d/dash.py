"""
The working parts of a bike seen from the saddle: a dashboard whose numbers and bars the game
moves, and mirrors the game draws the road behind into.

Objects made here for the game, beside what joins the bike's Body:
    Rev             the rev counter's bar, its origin at its left end: the game stretches it along X
    Spd<k><d>       digit d (0-9) of the speed's k-th place (0 hundreds, 1 tens, 2 units)
    Gear<c>         the gear shown, c one of N, 1-6, D (an automatic or electric)
    Needle          on a round clock: the speed needle, pointing straight up at rest, about its Z
    MirrorL/R       empties on the mirrors' glass: X and Y span half its width and height, Z faces the rider
"""
import math
import os

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

import common as C  # noqa: E402

TMP = os.path.join(os.environ.get("TMPDIR", "/tmp"), "moto3d_dash")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_LIGHT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
GLYPHS = "0123456789ND"
BG = (7, 10, 17)

# Where things are on the screen picture, as shares of its width and height (down from the top).
REV_U = (0.06, 0.94)
REV_V = (0.13, 0.27)
SPEED_U = (0.24, 0.372, 0.504)
SPEED_V = (0.42, 0.86)
GEAR_U = 0.85
GEAR_V = (0.5, 0.86)
DIGIT_ASPECT = 0.6


def _font(size, light=False):
    from PIL import ImageFont
    return ImageFont.truetype(FONT_LIGHT if light else FONT, size)


def lcd_tint(im, lcd):
    """A backlit LCD: the bright marks of [im] go dark on a [lcd] = (back, ink) glow."""
    if lcd is None:
        return im
    back, ink = lcd
    g = im.convert("L").point(lambda v: min(255, int(v * 1.6)))
    from PIL import Image
    a = Image.new("RGB", im.size, back)
    b = Image.new("RGB", im.size, ink)
    return Image.composite(b, a, g)


def glyph_picture(lcd=None):
    """The digits and letters the dashboard shows, side by side, white on the screen's black."""
    from PIL import Image, ImageDraw
    os.makedirs(TMP, exist_ok=True)
    cw, ch = 64, 108
    im = Image.new("RGB", (cw * len(GLYPHS), ch), BG)
    d = ImageDraw.Draw(im)
    f = _font(98)
    for k, g in enumerate(GLYPHS):
        b = d.textbbox((0, 0), g, font=f)
        x = k * cw + (cw - (b[2] - b[0])) / 2 - b[0]
        y = (ch - (b[3] - b[1])) / 2 - b[1]
        d.text((x, y), g, font=f, fill=(244, 248, 255))
    path = os.path.join(TMP, "glyphs.png" if lcd is None else "glyphs_lcd.png")
    lcd_tint(im, lcd).save(path)
    return path


def screen_picture(name, revs, red, accent, lcd=None):
    """A colour screen: a rev bar across the top marked to [revs] thousand, red from [red], the speed big, the gear on the right."""
    from PIL import Image, ImageDraw
    os.makedirs(TMP, exist_ok=True)
    W, H = 512, 256
    S = 2
    im = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(im)

    def text(xy, s, font, fill, anchor="mm"):
        d.text(xy, s, font=font, fill=fill, anchor=anchor)

    u0, u1 = REV_U[0] * W * S, REV_U[1] * W * S
    v0, v1 = REV_V[0] * H * S, REV_V[1] * H * S
    d.rectangle([u0, v0, u1, v1], fill=(22, 28, 40))
    rx = u0 + (u1 - u0) * red / revs
    d.rectangle([rx, v0, u1, v1], fill=(70, 18, 22))
    for k in range(revs * 2 + 1):
        x = u0 + (u1 - u0) * k / (revs * 2)
        major = k % 2 == 0
        hot = k / 2 >= red
        col = (240, 70, 60) if hot else ((220, 228, 240) if major else (110, 120, 138))
        d.line([(x, v1 + 2 * S), (x, v1 + (9 if major else 5) * S)], fill=col, width=2 * S)
        if major and (revs <= 10 or (k // 2) % 2 == 0):
            text((x, v1 + 19 * S), str(k // 2), _font(13 * S), col)
    text((u1, v0 - 9 * S), "x1000 r/min", _font(10 * S, light=True), (130, 140, 158), anchor="rm")
    # The speed and the gear sit on plain black, where the game puts its digits.
    text((SPEED_U[2] * W * S + 40 * S, SPEED_V[1] * H * S - 6 * S), "km/h", _font(16 * S, light=True), (150, 160, 178), anchor="lm")
    gx = GEAR_U * W * S
    gw = 46 * S
    d.rounded_rectangle([gx - gw, GEAR_V[0] * H * S - 24 * S, gx + gw, GEAR_V[1] * H * S + 8 * S], radius=10 * S, outline=accent, width=3 * S)
    d.rectangle([gx - gw + 3 * S, GEAR_V[0] * H * S - 3 * S, gx + gw - 3 * S, GEAR_V[1] * H * S + 5 * S], fill=BG)
    text((gx, GEAR_V[0] * H * S - 13 * S), "GEAR", _font(11 * S), accent)
    # On the left: fuel and temperature, and a few lamps.
    for k, (lab, full) in enumerate([("F", 0.7), ("C", 0.5)]):
        x = (0.06 + k * 0.06) * W * S
        top, bot = 0.46 * H * S, 0.82 * H * S
        for q in range(6):
            y1 = bot - (bot - top) * q / 6
            y0 = y1 - (bot - top) / 6 + 3 * S
            on = q / 6 < full
            d.rectangle([x - 7 * S, y0, x + 7 * S, y1], fill=((90, 220, 130) if k == 0 else (90, 170, 255)) if on else (30, 36, 48))
        text((x, bot + 12 * S), lab, _font(11 * S), (150, 160, 178))
    for k, col in enumerate([(60, 220, 120), (40, 190, 255), (250, 190, 60)]):
        x = (0.24 + k * 0.05) * W * S
        d.ellipse([x - 5 * S, 0.34 * H * S - 5 * S, x + 5 * S, 0.34 * H * S + 5 * S], fill=col)
    path = os.path.join(TMP, f"{name}.png")
    lcd_tint(im.resize((W, H), Image.LANCZOS), lcd).save(path)
    return path


def dial_picture(name, top, step, label, face, ink, accent, red=None, window=True):
    """
    A round dial to [top] in steps of [step], numbered every other step, sweeping 270 degrees as
    the needles do, the red zone from [red], [label] in the middle and a dark window low down where
    the game puts digits.
    """
    from PIL import Image, ImageDraw
    os.makedirs(TMP, exist_ok=True)
    W, S = 512, 2
    R = W * S / 2
    im = Image.new("RGB", (W * S, W * S), (10, 10, 12))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 0, W * S, W * S], fill=face)

    def at(r, a):
        t = math.radians(a)
        return R + r * math.sin(t), R - r * math.cos(t)

    n = int(round(top / step))
    if red is not None:
        a0 = -135 + 270 * red / top
        d.arc([R * 0.1, R * 0.1, R * 1.9, R * 1.9], a0 - 90, 135 - 90, fill=(225, 40, 30), width=int(R * 0.09))
    for k in range(n * 2 + 1):
        v = top * k / (n * 2)
        a = -135 + 270 * k / (n * 2)
        major = k % 2 == 0
        hot = red is not None and v >= red
        col = (255, 70, 55) if hot else ink
        d.line([at(R * (0.76 if major else 0.83), a), at(R * 0.92, a)], fill=col, width=(7 if major else 3) * S)
        if major and (n <= 12 or (k // 2) % 2 == 0):
            d.text(at(R * 0.6, a), str(int(round(v))), font=_font(int(R * 0.15)), fill=col, anchor="mm")
    d.text((R, R - R * 0.3), label, font=_font(int(R * 0.09), light=True), fill=accent, anchor="mm")
    if window:
        wh, ww = R * 0.17, R * 0.36
        cy = R + R * 0.5
        d.rounded_rectangle([R - ww - 6 * S, cy - wh - 6 * S, R + ww + 6 * S, cy + wh + 6 * S], radius=8 * S, fill=(40, 40, 44))
        d.rectangle([R - ww, cy - wh, R + ww, cy + wh], fill=BG)
    path = os.path.join(TMP, f"{name}.png")
    im.resize((W, W), Image.LANCZOS).save(path)
    return path


def clock_picture(name, top, accent):
    """A round clock to [top] km/h with a little window at the bottom for the gear."""
    from PIL import Image, ImageDraw
    os.makedirs(TMP, exist_ok=True)
    W = 512
    S = 2
    R = W * S / 2
    im = Image.new("RGB", (W * S, W * S), (12, 12, 14))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 0, W * S, W * S], fill=(236, 230, 214))
    d.ellipse([10 * S, 10 * S, W * S - 10 * S, W * S - 10 * S], fill=(16, 16, 18))

    def at(r, a):
        t = math.radians(a)
        return R + r * math.sin(t), R - r * math.cos(t)

    n = top // 10
    for k in range(n + 1):
        a = -135 + 270 * k / n
        major = k % 2 == 0
        d.line([at(R * (0.78 if major else 0.84), a), at(R * 0.92, a)], fill=(240, 236, 226) if major else (150, 146, 138), width=(6 if major else 3) * S)
        if major:
            d.text(at(R * 0.64, a), str(k * 10), font=_font(30 * S), fill=(240, 236, 226), anchor="mm")
    d.text((R, R - R * 0.3), "km/h", font=_font(22 * S, light=True), fill=accent, anchor="mm")
    # The gear's window.
    gw, gt, gb = R * 0.16, R + R * 0.3, R + R * 0.68
    d.rounded_rectangle([R - gw - 4 * S, gt - 4 * S, R + gw + 4 * S, gb + 4 * S], radius=6 * S, fill=(60, 58, 52))
    d.rectangle([R - gw, gt, R + gw, gb], fill=BG)
    path = os.path.join(TMP, f"{name}.png")
    im.resize((W, W), Image.LANCZOS).save(path)
    return path


def screen_mat(name, path, strength):
    m = C.mat(name, (0.02, 0.02, 0.03), rough=0.2, image=path)
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    tex = next(n for n in nt.nodes if n.type == "TEX_IMAGE")
    nt.links.new(tex.outputs["Color"], b.inputs["Emission Color"])
    b.inputs["Emission Strength"].default_value = strength
    return m


def facing(center, eye):
    """Right, up and towards-the-eye directions for something at [center] turned to face [eye], kept level."""
    n = (Vector(eye) - Vector(center)).normalized()
    right = Vector((0, 0, 1)).cross(n)
    if right.length < 1e-4:
        right = Vector((1, 0, 0))
    right.normalize()
    if right.x < 0:
        right = -right
    up = n.cross(right).normalized()
    return right, up, n


def placed(ob, center, right, up, n):
    """Puts [ob], built facing -Y with X right and Z up, at [center] facing along [n]."""
    ob.matrix_world = Matrix((
        (right.x, -n.x, up.x, center[0]),
        (right.y, -n.y, up.y, center[1]),
        (right.z, -n.z, up.z, center[2]),
        (0, 0, 0, 1),
    ))
    return ob


def flat(name, x0, x1, z0, z1, material, uv=(0, 0, 1, 1)):
    """A rectangle in the XZ plane facing -Y, from x0 to x1 and z0 to z1, with texture [uv] (u0, v0, u1, v1, v down)."""
    bm = bmesh.new()
    layer = bm.loops.layers.uv.new()
    vs = [bm.verts.new((x0, 0, z0)), bm.verts.new((x1, 0, z0)), bm.verts.new((x1, 0, z1)), bm.verts.new((x0, 0, z1))]
    f = bm.faces.new(vs)
    if f.normal.y > 0:
        f.normal_flip()
    u0, v0, u1, v1 = uv
    for loop in f.loops:
        x, z = loop.vert.co.x, loop.vert.co.z
        loop[layer].uv = (u0 + (u1 - u0) * (x - x0) / (x1 - x0), 1 - (v1 + (v0 - v1) * (z - z0) / (z1 - z0)))
    return C.obj_from_bmesh(name, bm, material, smooth=False)


def _digits(prefix, chars, cx, cz, h, center, right, up, n, glyphs, out, lift=0.0015):
    """One quad per character at a place on the screen, for the game to show one at a time."""
    w = h * DIGIT_ASPECT
    for ch in chars:
        k = GLYPHS.index(ch)
        q = flat(f"{prefix}{ch}", -w / 2, w / 2, -h / 2, h / 2, glyphs, uv=(k / len(GLYPHS), 0, (k + 1) / len(GLYPHS), 1))
        p = Vector(center) + right * cx + up * cz + n * lift
        out.append(placed(q, p, right, up, n))


def tft(style, center, w, h, eye, M, revs, red, accent, lcd=None):
    """A colour screen in a case, turned to the rider; returns (parts for the body, the game's live objects)."""
    right, up, n = facing(center, eye)
    c = Vector(center)
    accent255 = tuple(int(x * 255) for x in accent)
    screen = screen_mat(f"Screen{style}", screen_picture(f"screen_{style}", revs, red, accent255, lcd), 1.4)
    glyphs = M.get("glyphs") or screen_mat("DashGlyphs", glyph_picture(lcd), 1.4)
    M["glyphs"] = glyphs
    body = []
    case = C.box("DashCase", (0, 0, 0), (w + 0.03, 0.035, h + 0.03), M["black"], bevel=0.008)
    body.append(placed(case, c - n * 0.02, right, up, n))
    # Kept apart from the body, which would lose its picture's mapping.
    screen_ob = placed(flat("DashScreen", -w / 2, w / 2, -h / 2, h / 2, screen), c, right, up, n)
    # A little hood over the top against the sun.
    hood = C.box("DashHood", (0, 0, 0), (w + 0.03, 0.05, 0.008), M["black"], bevel=0.003)
    body.append(placed(hood, c + up * (h / 2 + 0.014) + n * 0.012, right, up, n))
    live = [screen_ob]
    # The rev bar, from its left end.
    if lcd is not None:
        ink = tuple(x / 255 for x in lcd[1])
        bar = C.mat("DashRev", ink, rough=0.5)
    else:
        bar = C.mat("DashRev", accent, rough=0.3, emit=accent, strength=0.9)
    rv0, rv1 = REV_V
    rz0, rz1 = (0.5 - rv1) * h, (0.5 - rv0) * h
    rlen = (REV_U[1] - REV_U[0]) * w
    rb = flat("Rev", 0, rlen, rz0 + 0.0015, rz1 - 0.0015, bar)
    live.append(placed(rb, c + right * ((REV_U[0] - 0.5) * w) + n * 0.0015, right, up, n))
    dh = (SPEED_V[1] - SPEED_V[0]) * h
    dz = (0.5 - (SPEED_V[0] + SPEED_V[1]) / 2) * h
    for k, u in enumerate(SPEED_U):
        _digits(f"Spd{k}", "0123456789", (u - 0.5) * w, dz, dh, c, right, up, n, glyphs, live)
    gh = (GEAR_V[1] - GEAR_V[0]) * h
    gz = (0.5 - (GEAR_V[0] + GEAR_V[1]) / 2) * h
    _digits("Gear", "N123456D", (GEAR_U - 0.5) * w, gz, gh, c, right, up, n, glyphs, live)
    return body, live


def clock(style, center, r, eye, M, top, accent):
    """A round clock in a chrome cup, turned to the rider, with its needle and gear window."""
    right, up, n = facing(center, eye)
    c = Vector(center)
    accent255 = tuple(int(x * 255) for x in accent)
    face = screen_mat(f"Clock{style}", clock_picture(f"clock_{style}", top, accent255), 1.0)
    glyphs = M.get("glyphs") or screen_mat("DashGlyphs", glyph_picture(), 1.4)
    M["glyphs"] = glyphs
    body = []
    cup = C.cylinder("ClockCup", (0, 0, 0), r * 1.1, 0.06, M["chrome"], axis="Y", segs=32, radius2=r * 0.95)
    body.append(placed(cup, c - n * 0.032, right, up, n))
    disc = C.cylinder("ClockFace", (0, 0, 0), r, 0.002, face, axis="Y", segs=32)
    # Its picture, mapped flat across the disc.
    me = disc.data
    uvl = me.uv_layers.new()
    for poly in me.polygons:
        for li in poly.loop_indices:
            v = me.vertices[me.loops[li].vertex_index].co
            uvl.data[li].uv = (0.5 + v.x / (2 * r), 0.5 + v.z / (2 * r))
    live = [placed(disc, c, right, up, n)]
    needle_mat = C.mat("Needle", (1.0, 0.35, 0.1), rough=0.3, emit=(1.0, 0.35, 0.1), strength=2.0)
    nd = flat("Needle", -0.0035, 0.0035, -r * 0.12, r * 0.86, needle_mat)
    live.append(placed(nd, c + n * 0.004, right, up, n))
    body.append(placed(C.cylinder("NeedleHub", (0, 0, 0), r * 0.08, 0.01, M["black"], axis="Y", segs=16), c + n * 0.005, right, up, n))
    gh = r * 0.34
    _digits("Gear", "N123456D", 0, -r * 0.49, gh, c, right, up, n, glyphs, live)
    return body, live


def mirror(name, center, half_w, half_h, eye, look, M, stem=None, shell=None):
    """
    A mirror at [center] turned so that from [eye] it shows the road along [look], in a housing on a
    stem from [stem], with an empty [name] on its glass for the game.
    """
    c = Vector(center)
    to_eye = (Vector(eye) - c).normalized()
    n = (to_eye + Vector(look).normalized()).normalized()  # half way between, as a mirror must face
    fwd = -n
    right = fwd.cross(Vector((0, 0, 1))).normalized()
    up = right.cross(fwd).normalized()  # so that right x up faces the rider
    parts = []
    glass = flat(name + "Glass", -half_w, half_w, -half_h, half_h, M["mirror"])
    parts.append(placed(glass, c, right, up, n))
    housing = C.box(name + "Housing", (0, 0, 0), (half_w * 2 + 0.02, 0.04, half_h * 2 + 0.02), shell or M["black"], bevel=0.012)
    parts.append(placed(housing, c - n * 0.0215, right, up, n))
    if stem is not None:
        foot = Vector(stem)
        base = c - n * 0.03 - up * half_h * 0.4
        parts.append(C.smooth_tube(name + "Stem", [foot, foot.lerp(base, 0.5) + Vector((0, 0, 0.03)), base], 0.0065, M["dark"], segs=6))
    e = bpy.data.objects.new(name, None)
    # Blender's -Y (towards the rider) becomes glTF +Z, its Z becomes glTF Y.
    e.matrix_world = Matrix((
        (right.x * half_w, -n.x, up.x * half_h, c.x),
        (right.y * half_w, -n.y, up.y * half_h, c.y),
        (right.z * half_w, -n.z, up.z * half_h, c.z),
        (0, 0, 0, 1),
    ))
    bpy.context.scene.collection.objects.link(e)
    return parts, e


def _disc(name, c, r, material, right, up, n):
    """A flat round face of radius [r] at [c] facing the rider, its picture mapped across it."""
    disc = C.cylinder(name, (0, 0, 0), r, 0.002, material, axis="Y", segs=40)
    me = disc.data
    uvl = me.uv_layers.new()
    for poly in me.polygons:
        for li in poly.loop_indices:
            v = me.vertices[me.loops[li].vertex_index].co
            uvl.data[li].uv = (0.5 + v.x / (2 * r), 0.5 + v.z / (2 * r))
    return placed(disc, c, right, up, n)


def twin(style, center, w, eye, M, revs, red, top, chrome=False, cream=False):
    """
    Two round clocks side by side in a black case under a little hood, as on most big bikes: the rev
    counter on the left (needle NeedleRev, the speed in digits in its window) and the speedometer on
    the right (needle Needle, the gear in its window), with warning lamps between.
    """
    right, up, n = facing(center, eye)
    c = Vector(center)
    r = w * 0.235
    dx = w * 0.255
    glyphs = M.get("glyphs") or screen_mat("DashGlyphs", glyph_picture(), 1.4)
    M["glyphs"] = glyphs
    face = (232, 226, 208) if cream else (16, 17, 20)
    ink = (24, 22, 20) if cream else (242, 242, 238)
    accent = (190, 60, 30) if cream else (255, 140, 40)
    tacho = screen_mat(f"Tacho{style}", dial_picture(f"tacho_{style}", revs, 1, "x1000 r/min", face, ink, accent, red=red), 1.1)
    speedo = screen_mat(f"Speedo{style}", dial_picture(f"speedo_{style}", top, 20, "km/h", face, ink, accent), 1.1)
    rim = M["chrome"] if chrome else C.mat("DashAlu", (0.55, 0.56, 0.6), metal=1.0, rough=0.3)
    body = []
    # The case behind both clocks, and a hood over them.
    case = C.box("DashCase", (0, 0, 0), (w + 0.04, 0.06, 2 * r + 0.035), M["black"], bevel=0.02)
    body.append(placed(case, c - n * 0.032, right, up, n))
    hood = C.box("DashHood", (0, 0, 0), (w + 0.03, 0.07, 0.012), M["black"], bevel=0.005)
    body.append(placed(hood, c + up * (r + 0.02) + n * 0.01, right, up, n))
    live = []
    needle_mat = C.mat("Needle", (1.0, 0.32, 0.08), rough=0.3, emit=(1.0, 0.32, 0.08), strength=2.5)
    for k, (pic, name) in enumerate(((tacho, "NeedleRev"), (speedo, "Needle"))):
        sx = -1 if k == 0 else 1
        dc = c + right * (sx * dx)
        cup = C.cylinder(f"Cup{k}", (0, 0, 0), r * 1.1, 0.04, M["black"], axis="Y", segs=40)
        body.append(placed(cup, dc - n * 0.026, right, up, n))
        bezel = C.cylinder(f"Bezel{k}", (0, 0, 0), r * 1.06, 0.008, rim, axis="Y", segs=40)
        body.append(placed(bezel, dc - n * 0.0035, right, up, n))
        live.append(_disc(f"Face{style}{k}", dc + n * 0.0015, r, pic, right, up, n))
        nd = flat(name, -0.0032, 0.0032, -r * 0.14, r * 0.84, needle_mat)
        live.append(placed(nd, dc + n * 0.0045, right, up, n))
        body.append(placed(C.cylinder(f"Hub{k}", (0, 0, 0), r * 0.09, 0.01, M["black"], axis="Y", segs=16), dc + n * 0.006, right, up, n))
    # Digits in the windows: the speed in the rev counter, the gear in the speedometer.
    dh = r * 0.27
    tc = (-dx, -r * 0.5)
    for k in range(3):
        _digits(f"Spd{k}", "0123456789", tc[0] + (k - 1) * dh * DIGIT_ASPECT * 1.08, tc[1], dh, c, right, up, n, glyphs, live, lift=0.0035)
    _digits("Gear", "N123456D", dx, -r * 0.5, dh, c, right, up, n, glyphs, live, lift=0.0035)
    # Warning lamps down the middle: neutral, high beam, indicators.
    for k, col in enumerate(((0.1, 0.9, 0.3), (0.2, 0.5, 1.0), (1.0, 0.6, 0.1))):
        lamp = C.mat(f"Lamp{k}", col, emit=col, strength=0.8 if k == 0 else 0.15)
        body.append(placed(C.cylinder(f"Tell{k}", (0, 0, 0), w * 0.016, 0.004, lamp, axis="Y", segs=10), c + up * (r * 0.5 - k * r * 0.42) + n * 0.002, right, up, n))
    return body, live


def gloves(name, grip, M, sleeve, armour):
    """
    The rider's gloved hands round the grips and their forearms back towards the elbows: what you
    see of yourself over the bars.
    """
    gy, gx, gz = grip
    leather = C.mat("Glove", (0.035, 0.035, 0.04), rough=0.6)
    palm = C.mat("GlovePalm", (0.16, 0.16, 0.17), rough=0.8)
    parts = []
    for sx in (-1, 1):
        x0 = sx * (gx - 0.045)
        # The back of the hand, over the grip, and the knuckle armour on it.
        parts.append(C.sphere(f"Hand{sx}", (x0, gy - 0.028, gz + 0.03), 0.05, leather, scale=(1.0, 1.05, 0.62), segs=18, rings=10))
        parts.append(C.box(f"Knuckle{sx}", (x0, gy - 0.004, gz + 0.052), (0.085, 0.035, 0.016), armour, bevel=0.007, rot=(math.radians(-30), 0, 0)))
        # Four fingers curled round the front of the grip.
        for f in range(4):
            fx = x0 + sx * (-0.033 + f * 0.022)
            r = 0.031
            pts = []
            for a in (110, 70, 30, -10, -50, -80):
                t = math.radians(a)
                pts.append((fx, gy + r * math.cos(t) * 0.95, gz + r * math.sin(t)))
            parts.append(C.smooth_tube(f"Finger{sx}{f}", pts, 0.0105, leather, segs=8))
        # The thumb under the grip, on the inside.
        parts.append(C.smooth_tube(f"Thumb{sx}", [(x0 - sx * 0.035, gy - 0.035, gz + 0.01), (x0 - sx * 0.05, gy - 0.005, gz - 0.02), (x0 - sx * 0.035, gy + 0.02, gz - 0.025)], 0.012, palm, segs=8))
        # The gauntlet and the sleeve, back to the elbow.
        wrist = Vector((x0 + sx * 0.012, gy - 0.075, gz + 0.02))
        elbow = Vector((sx * (gx + 0.06), gy - 0.5, gz - 0.16))
        cuff = wrist.lerp(elbow, 0.22)
        parts.append(C.smooth_tube(f"Gauntlet{sx}", [wrist, wrist.lerp(cuff, 0.5), cuff], 0.042, leather, segs=14))
        parts.append(C.smooth_tube(f"Sleeve{sx}", [cuff - (cuff - wrist).normalized() * 0.02, cuff.lerp(elbow, 0.5), elbow], 0.056, sleeve, segs=14))
        parts.append(C.smooth_tube(f"Stripe{sx}", [cuff.lerp(elbow, 0.1) + Vector((sx * 0.012, 0, 0.05)), cuff.lerp(elbow, 0.9) + Vector((sx * 0.012, 0, 0.052))], 0.012, armour, segs=8))
    return C.join(name, parts)
