"""Models and draws all of Chess's artwork from scratch: the piece sets and the home banner.

Pieces are turned on a lathe from the profiles below; the knight is a hand-drawn head cut out and rounded.
Nothing comes from another game. Needs Blender's Python module (pip install bpy) and Pillow. From the
repository's root:

    python art/chess/render_chess.py               (everything)
    python art/chess/render_chess.py classic flat  (only these sets; "banner" for the banner)

writes app/src/main/res/drawable-nodpi/chess_<set>_<w|b><p|n|b|r|q|k>.webp chess_grain.webp and banner_chess.webp.
"""
import math
import os
import sys
import tempfile

import bpy
from mathutils import Vector
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/res/drawable-nodpi")
SIZE = 220
# The solid sets are seen from above, on a picture one square wide and TALL squares high. The middle of the foot
# stands PIVOT squares under the top edge (ChessArt.kt knows both numbers), so tall pieces reach over the next square.
TALL, PIVOT, ABOVE = 1.45, 1.13, math.radians(38)

# Outline of each piece, (radius, height), from the foot up. One unit is about one square.
FOOT = [(0, 0), (.37, 0), (.385, .025), (.385, .07), (.36, .095), (.33, .105), (.335, .13), (.32, .17), (.27, .205)]
PROFILE = {
    "p": [(r * .86, h) for r, h in FOOT] + [(.17, .24), (.125, .32), (.105, .42), (.105, .47), (.20, .50), (.205, .525), (.13, .545), (.12, .56)],
    "r": FOOT + [(.225, .25), (.19, .34), (.175, .50), (.18, .60), (.25, .63), (.26, .66), (.235, .68), (.27, .72), (.275, .86), (.205, .86), (.205, .79), (0, .79)],
    "n": FOOT + [(.25, .235), (0, .235)],
    "b": FOOT + [(.20, .25), (.145, .36), (.115, .52), (.11, .58), (.215, .61), (.22, .635), (.14, .655), (.135, .675), (.19, .72), (.205, .79), (.185, .87), (.13, .95), (.06, 1.005), (0, 1.01)],
    "q": FOOT + [(.215, .25), (.155, .38), (.12, .56), (.115, .66), (.235, .69), (.24, .72), (.15, .74), (.145, .76), (.18, .85), (.245, 1.0), (.25, 1.02), (.21, 1.02), (.17, .97), (.10, 1.03), (0, 1.05)],
    "k": FOOT + [(.225, .25), (.165, .39), (.13, .58), (.125, .70), (.245, .73), (.25, .76), (.16, .78), (.155, .80), (.185, .90), (.225, 1.02), (.215, 1.05), (.12, 1.09), (.05, 1.11), (0, 1.11)],
}
BALL = {"p": (.66, .165), "b": (1.045, .05), "q": (1.09, .06)}

# The knight's head seen from the side, looking left.
KNIGHT = [(.24, .20), (-.20, .20), (-.215, .27), (-.17, .36), (-.09, .45), (-.05, .52), (-.11, .53), (-.19, .50), (-.25, .47),
          (-.30, .485), (-.345, .54), (-.335, .60), (-.27, .69), (-.22, .77), (-.185, .85), (-.13, .90), (-.115, 1.0), (-.045, .925),
          (.03, .92), (.12, .87), (.20, .77), (.25, .64), (.27, .48), (.265, .32)]

SETS = {
    # (white, black): colour, darker grain or None, roughness, metallic, sheen of varnish
    "classic": (((.88, .66, .36), (.74, .50, .24), .30, 0, .6), ((.022, .019, .018), (.010, .009, .009), .24, 0, .7)),
    "marble": (((.86, .85, .82), (.60, .60, .62), .18, 0, .8), ((.035, .065, .060), (.11, .19, .17), .18, 0, .8)),
    "silver": (((.80, .72, .58), None, .27, .55, .5), ((.060, .090, .190), None, .24, .45, .6)),
    "royal": (((.95, .60, .16), None, .24, 1, 0), ((.26, .30, .42), None, .26, 1, 0)),
}


def clear():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = "CYCLES"
    s.cycles.device = "CPU"
    s.cycles.samples = 32
    s.cycles.use_denoising = True
    s.render.film_transparent = True
    s.view_settings.view_transform = "Standard"
    s.world = bpy.data.worlds.new("w")
    s.world.use_nodes = True
    s.world.node_tree.nodes["Background"].inputs[0].default_value = (.75, .82, 1, 1)
    s.world.node_tree.nodes["Background"].inputs[1].default_value = .55
    return s


def material(spec):
    colour, grain, rough, metal, coat = spec
    m = bpy.data.materials.new("piece")
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = n["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*colour, 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    b.inputs["Coat Weight"].default_value = coat
    b.inputs["Coat Roughness"].default_value = .12
    if grain:
        pos, tex, mix = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeTexNoise"), n.new("ShaderNodeValToRGB")
        stretch = n.new("ShaderNodeMapping")
        stretch.inputs["Scale"].default_value = (7, 7, 1.1) if coat < .75 else (2.2, 2.2, 2.2)
        tex.inputs["Detail"].default_value = 6
        tex.inputs["Distortion"].default_value = .6 if coat < .75 else 2.2
        mix.color_ramp.elements[0].position, mix.color_ramp.elements[1].position = .38, .62
        mix.color_ramp.elements[0].color, mix.color_ramp.elements[1].color = (*grain, 1), (*colour, 1)
        l.new(pos.outputs["Object"], stretch.inputs[0]); l.new(stretch.outputs[0], tex.inputs["Vector"])
        l.new(tex.outputs[0], mix.inputs[0]); l.new(mix.outputs[0], b.inputs["Base Color"])
    return m


def add(mesh, mat, smooth=True):
    o = bpy.data.objects.new("o", mesh)
    bpy.context.collection.objects.link(o)
    mesh.materials.append(mat)
    for p in mesh.polygons:
        p.use_smooth = smooth
    return o


def rounded(points, times=2):
    """Softens the corners of an open outline, keeping its ends."""
    for _ in range(times):
        out = [points[0]]
        for a, b in zip(points, points[1:]):
            out += [(a[0] * .8 + b[0] * .2, a[1] * .8 + b[1] * .2), (a[0] * .2 + b[0] * .8, a[1] * .2 + b[1] * .8)]
        points = out + [points[-1]]
    return points


def lathe(profile, mat, around=72):
    pts = rounded(profile)
    v = [(r * math.cos(a * 2 * math.pi / around), r * math.sin(a * 2 * math.pi / around), h) for r, h in pts for a in range(around)]
    f = [(i * around + a, i * around + (a + 1) % around, (i + 1) * around + (a + 1) % around, (i + 1) * around + a) for i in range(len(pts) - 1) for a in range(around)]
    m = bpy.data.meshes.new("lathe")
    m.from_pydata(v, [], f)
    m.update()
    return add(m, mat)


def box(centre, size, mat, bevel=.02):
    bpy.ops.mesh.primitive_cube_add(size=1, location=centre)
    o = bpy.context.object
    o.scale = size
    bpy.ops.object.transform_apply(location=False, rotation=False)
    o.data.materials.append(mat)
    b = o.modifiers.new("b", "BEVEL"); b.width = bevel; b.segments = 3
    return o


def piece(kind, mat, at=(0, 0), turn=0.0):
    before = set(bpy.data.objects)
    lathe(PROFILE[kind], mat)
    if kind in BALL:
        h, r = BALL[kind]
        bpy.ops.mesh.primitive_uv_sphere_add(radius=r, location=(0, 0, h), segments=48, ring_count=32)
        bpy.ops.object.shade_smooth()
        bpy.context.object.data.materials.append(mat)
    if kind == "r":
        # The gaps in the battlements.
        cut = []
        for i in range(3):
            bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, .86), rotation=(0, 0, math.pi * i / 3 + .3))
            bpy.context.object.scale = (.9, .085, .13)
            cut.append(bpy.context.object)
        tower = next(o for o in set(bpy.data.objects) - before if o not in cut)
        for c in cut:
            m = tower.modifiers.new("c", "BOOLEAN"); m.object = c; m.operation = "DIFFERENCE"; m.solver = "EXACT"
        bpy.context.view_layer.objects.active = tower
        for m in list(tower.modifiers):
            bpy.ops.object.modifier_apply(modifier=m.name)
        for c in cut:
            bpy.data.objects.remove(c)
    if kind == "b":
        # The slanting cut in the mitre.
        bpy.ops.mesh.primitive_cube_add(size=1, location=(-.13, -.12, .90), rotation=(0, .75, .75))
        c = bpy.context.object; c.scale = (.30, .5, .032)
        body = next(o for o in set(bpy.data.objects) - before if o.type == "MESH" and len(o.data.vertices) > 3000)
        m = body.modifiers.new("c", "BOOLEAN"); m.object = c; m.solver = "EXACT"
        bpy.context.view_layer.objects.active = body
        bpy.ops.object.modifier_apply(modifier="c")
        bpy.data.objects.remove(c)
    if kind == "q":
        for i in range(9):
            a = i * 2 * math.pi / 9
            bpy.ops.mesh.primitive_uv_sphere_add(radius=.042, location=(.225 * math.cos(a), .225 * math.sin(a), 1.035), segments=20, ring_count=14)
            bpy.ops.object.shade_smooth()
            bpy.context.object.data.materials.append(mat)
    if kind == "k":
        box((0, 0, 1.22), (.075, .075, .25), mat)
        box((0, 0, 1.245), (.21, .066, .075), mat)
    if kind == "n":
        c = bpy.data.curves.new("head", "CURVE")
        c.dimensions = "2D"; c.fill_mode = "BOTH"; c.extrude = .075; c.bevel_depth = .055; c.bevel_resolution = 5; c.offset = -.05
        s = c.splines.new("POLY")
        ring = KNIGHT
        for _ in range(2):
            ring = [p for a, b in zip(ring, ring[1:] + ring[:1]) for p in ((a[0] * .78 + b[0] * .22, a[1] * .78 + b[1] * .22), (a[0] * .22 + b[0] * .78, a[1] * .22 + b[1] * .78))]
        s.points.add(len(ring) - 1)
        for p, (x, y) in zip(s.points, ring):
            p.co = (x, y, 0, 1)
        s.use_cyclic_u = True
        o = bpy.data.objects.new("head", c)
        bpy.context.collection.objects.link(o)
        c.materials.append(mat)
        o.rotation_euler = (math.pi / 2, 0, 0)
        # An eye, a nostril, and the locks of the mane.
        dark = bpy.data.materials.new("dark"); dark.use_nodes = True
        dark.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (.01, .008, .006, 1)
        for x, z, r in ((-.165, .76, .026), (-.30, .555, .016)):
            bpy.ops.mesh.primitive_uv_sphere_add(radius=r, location=(x, -.125, z), segments=20, ring_count=14)
            bpy.context.object.data.materials.append(dark)
        for i in range(5):
            bpy.ops.mesh.primitive_cylinder_add(radius=.011, depth=.13, location=(.135 + .018 * i, -.13, .80 - .105 * i), rotation=(0, 1.15 - .1 * i, 0))
            bpy.context.object.data.materials.append(dark)
    made = set(bpy.data.objects) - before
    holder = bpy.data.objects.new("piece", None)
    bpy.context.collection.objects.link(holder)
    for o in made:
        o.parent = holder
    holder.location = (*at, 0)
    holder.rotation_euler = (0, 0, turn)
    return holder


def lamp(at, power, size, colour=(1, 1, 1)):
    d = bpy.data.lights.new("l", "AREA"); d.energy = power; d.size = size; d.color = colour
    o = bpy.data.objects.new("l", d); o.location = at
    o.rotation_euler = (Vector((0, 0, .5)) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o)


def camera(at, look, ortho=None, lens=50):
    d = bpy.data.cameras.new("c")
    if ortho: d.type = "ORTHO"; d.ortho_scale = ortho
    else: d.lens = lens
    o = bpy.data.objects.new("c", d); o.location = at
    o.rotation_euler = (Vector(look) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o); bpy.context.scene.camera = o


def shoot(path, w, h):
    r = bpy.context.scene.render
    r.resolution_x, r.resolution_y, r.filepath = w, h, path
    r.image_settings.file_format = "PNG"; r.image_settings.color_mode = "RGBA"
    bpy.ops.render.render(write_still=True)


def outline(im, colour, width):
    """A thin edge round the piece, so it stands out on squares of its own colour."""
    a = im.getchannel("A")
    edge = Image.new("RGBA", im.size, colour)
    edge.putalpha(a.filter(ImageFilter.MaxFilter(width * 2 + 1)).filter(ImageFilter.GaussianBlur(.8)))
    return Image.alpha_composite(edge, im)


def render_set(name):
    for side, spec in zip("wb", SETS[name]):
        for kind in PROFILE:
            clear()
            piece(kind, material(spec))
            lamp((-3.2, -1.6, 3.0), 195, 1.3, (1, .95, .86)); lamp((3.2, .6, 1.3), 60, 1.2, (.75, .86, 1))
            bpy.context.scene.world.node_tree.nodes["Background"].inputs[1].default_value = .30
            # A low light in front, so faces and collars stay readable from up here.
            lamp((.4, -4, 1.0), 16, 2)
            # The height that comes out in the middle of the picture.
            mid = (PIVOT - TALL / 2) / math.cos(ABOVE)
            camera((0, -6 * math.cos(ABOVE), mid + 6 * math.sin(ABOVE)), (0, 0, mid), ortho=TALL)
            with tempfile.TemporaryDirectory() as t:
                p = os.path.join(t, "p.png"); shoot(p, SIZE * 2, round(SIZE * 2 * TALL))
                im = Image.open(p).convert("RGBA")
            im = outline(im, (28, 14, 6, 255) if side == "w" else (214, 204, 186, 255), 2).resize((SIZE, round(SIZE * TALL)), Image.LANCZOS)
            im.save(os.path.join(OUT, f"chess_{name}_{side}{kind}.webp"), quality=90, method=6)
    print("drew", name, flush=True)


def flat():
    """The same outlines as plain shapes: the quickest to read on a small screen."""
    s = 8
    n = SIZE * s
    def place(x, y): return (n / 2 + x * n * .72, n * .93 - y * n * .66)
    for side, fill, line in (("w", (250, 248, 242, 255), (38, 40, 48, 255)), ("b", (52, 56, 68, 255), (18, 19, 24, 255))):
        for kind, profile in PROFILE.items():
            shape = Image.new("L", (n, n), 0); d = ImageDraw.Draw(shape)
            pts = [p for p in rounded(profile, 1)]
            d.polygon([place(r, h) for r, h in pts] + [place(-r, h) for r, h in reversed(pts)], fill=255)
            def ball(x, y, r): c = place(x, y); q = r * n * .69; d.ellipse([c[0] - q, c[1] - q, c[0] + q, c[1] + q], fill=255)
            if kind in BALL: ball(0, *BALL[kind])
            if kind == "q":
                d.polygon([place(*p) for p in ((-.16, .78), (-.29, 1.03), (-.15, .93), (-.13, 1.08), (0, .95), (.13, 1.08), (.15, .93), (.29, 1.03), (.16, .78))], fill=255)
                for x, y in ((-.29, 1.05), (-.13, 1.10), (.13, 1.10), (.29, 1.05)): ball(x, y, .035)
            if kind == "k":
                for a, b in (((-.04, 1.08), (.04, 1.35)), ((-.115, 1.19), (.115, 1.27))):
                    p, q = place(*a), place(*b); d.rectangle([p[0], q[1], q[0], p[1]], fill=255)
            if kind == "r":
                for x in (-.135, .135):
                    p, q = place(x - .035, .77), place(x + .035, .90); d.rectangle([p[0], q[1], q[0], p[1]], fill=0)
            if kind == "n": d.polygon([place(x * 1.05, y) for x, y in KNIGHT], fill=255)
            shape = shape.filter(ImageFilter.GaussianBlur(s * 1.1)).point(lambda v: 255 if v > 127 else 0)
            wide = shape.resize((n // 2, n // 2)).filter(ImageFilter.MaxFilter(27)).resize((n, n))
            im = Image.new("RGBA", (n, n), (0, 0, 0, 0))
            if side == "b": im.paste((232, 234, 240, 255), (0, 0), shape.resize((n // 2, n // 2)).filter(ImageFilter.MaxFilter(35)).resize((n, n)))
            im.paste(line, (0, 0), wide)
            im.paste(fill, (0, 0), shape)
            d = ImageDraw.Draw(im); ink = line if side == "w" else (214, 218, 228, 255); w = int(s * 3.6)
            def stroke(*pts): d.line([place(*p) for p in pts], fill=ink, width=w, joint="curve")
            if kind != "p": stroke((-.30, .115), (.30, .115))
            else: stroke((-.26, .115), (.26, .115))
            if kind == "b": stroke((0, .74), (0, .90)); stroke((-.075, .82), (.075, .82))
            if kind == "r": stroke((-.20, .665), (.20, .665))
            if kind in "qk": stroke((-.18, .725), (.18, .725))
            if kind == "n":
                c = place(-.16, .765); q = s * 5; d.ellipse([c[0] - q, c[1] - q, c[0] + q, c[1] + q], fill=ink)
                stroke((.03, .84), (.12, .76), (.17, .62), (.18, .46)); c = place(-.29, .56); q = s * 2.6; d.ellipse([c[0] - q, c[1] - q, c[0] + q, c[1] + q], fill=ink)
            im.resize((SIZE, SIZE), Image.LANCZOS).save(os.path.join(OUT, f"chess_flat_{side}{kind}.webp"), quality=92, method=6)
    print("drew flat", flush=True)


def banner():
    s = clear(); s.render.film_transparent = False; s.cycles.samples = 110
    s.world.node_tree.nodes["Background"].inputs[0].default_value = (.02, .05, .045, 1)
    s.world.node_tree.nodes["Background"].inputs[1].default_value = .8
    light = material(((.72, .52, .30), (.60, .40, .20), .28, 0, .5)); dark = material(((.075, .16, .13), (.045, .10, .085), .28, 0, .5))
    for x in range(-6, 7):
        for y in range(-3, 8):
            box((x + .5, y + .5, -.05), (1, 1, .1), light if (x + y) % 2 else dark, .008)
    white, black = material(SETS["classic"][0]), material(SETS["classic"][1])
    for kind, mat, at, turn in (("k", white, (-1.5, .5), .2), ("q", white, (-2.5, 1.5), 0), ("n", white, (-.5, -.5), 2.7), ("p", white, (-2.5, -.5), 0), ("p", white, (.5, 1.5), 0), ("r", white, (-4.5, 2.5), 0),
                                ("k", black, (2.5, 2.5), -.2), ("n", black, (1.5, .5), .35), ("b", black, (3.5, 1.5), -.6), ("p", black, (2.5, -.5), 0), ("r", black, (4.5, 3.5), 0), ("q", black, (.5, 4.5), 0), ("p", black, (-1.5, 3.5), 0)):
        piece(kind, mat, at, turn)
    lamp((-4, -3, 5.5), 620, 1.6, (1, .86, .62)); lamp((5, 0, 4), 330, 2, (.55, .85, 1)); lamp((0, 7, 5), 420, 2, (1, .8, .55))
    camera((.1, -6.0, 2.5), (.1, .9, .42), lens=46)
    c = s.camera.data; c.dof.use_dof = True; c.dof.focus_distance = 6.6; c.dof.aperture_fstop = 1.4
    with tempfile.TemporaryDirectory() as t:
        p = os.path.join(t, "b.png"); shoot(p, 1110, 548)
        Image.open(p).convert("RGB").resize((555, 274), Image.LANCZOS).save(os.path.join(OUT, "banner_chess.webp"), quality=88, method=6)
    print("drew banner", flush=True)


def grain():
    """Wood grain in greys, laid over the wooden boards' colours by the app."""
    import numpy as np
    rng = np.random.default_rng(5); n = 512
    def noise(rows, cols):
        g = rng.random((rows + 1, cols + 1)); y = np.linspace(0, rows, n, endpoint=False); x = np.linspace(0, cols, n, endpoint=False)
        yi, xi = y.astype(int), x.astype(int); fy, fx = (y - yi)[:, None], (x - xi)[None, :]; fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
        return (g[yi][:, xi] * (1 - fx) + g[yi][:, xi + 1] * fx) * (1 - fy) + (g[yi + 1][:, xi] * (1 - fx) + g[yi + 1][:, xi + 1] * fx) * fy
    y = np.linspace(0, 1, n)[:, None]
    rings = .5 + .5 * np.sin((y * 5 + noise(4, 2) * 1.6 + noise(12, 3) * .4) * 2 * math.pi)
    v = .80 + .20 * (.35 * rings + .45 * noise(170, 7) + .2 * noise(256, 30))
    Image.fromarray((v.clip(0, 1) * 255).astype("uint8")).convert("RGB").save(os.path.join(OUT, "chess_grain.webp"), quality=80, method=6)
    print("drew grain", flush=True)


for name in sys.argv[1:] or [*SETS, "flat", "banner", "grain"]:
    {"flat": flat, "banner": banner, "grain": grain}[name]() if name in ("flat", "banner", "grain") else render_set(name)
