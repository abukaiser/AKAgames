"""Models and renders Egg Catcher's home banner (banner_eggcatcher.webp). Original artwork, made only from this script.

    pip install bpy==4.5.4 pillow      # Python 3.11
    python art/eggcatcher/banner.py out.png [samples]

Then scale out.png to 555x274 and save it as app/src/main/res/drawable-nodpi/banner_eggcatcher.webp.
"""
import math
import random
import sys

import bpy
from mathutils import Vector

out = sys.argv[1]
samples = int(sys.argv[2]) if len(sys.argv) > 2 else 96
random.seed(4)
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def material(name, color, rough=0.35, coat=0.4, emit=0.0, sub=0.0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*[c ** 2.2 for c in color], 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Coat Weight"].default_value = coat
    b.inputs["Coat Roughness"].default_value = 0.12
    b.inputs["Subsurface Weight"].default_value = sub
    b.inputs["Subsurface Radius"].default_value = (0.2, 0.12, 0.06)
    if emit:
        b.inputs["Emission Color"].default_value = (*[c ** 2.2 for c in color], 1)
        b.inputs["Emission Strength"].default_value = emit
    return m


SHELL = material("shell", (1.0, 0.95, 0.86), 0.28, 0.5, sub=0.15)
BROWN_EGG = material("brown egg", (0.93, 0.70, 0.50), 0.28, 0.5, sub=0.1)
GOLD_EGG = material("gold egg", (1.0, 0.78, 0.20), 0.18, 0.8)
WICKER = material("wicker", (0.95, 0.66, 0.24), 0.45, 0.35)
WICKER_DARK = material("wicker dark", (0.76, 0.43, 0.14), 0.45, 0.35)
WOOD = material("wood", (0.80, 0.47, 0.22), 0.5, 0.3)
WOOD_DARK = material("wood dark", (0.55, 0.29, 0.13), 0.55, 0.2)
ROOF = material("roof", (0.90, 0.20, 0.14), 0.3, 0.6)
FEATHER = material("feather", (1.0, 0.97, 0.92), 0.55, 0.1, sub=0.2)
COMB = material("comb", (0.93, 0.13, 0.13), 0.3, 0.6)
BEAK = material("beak", (1.0, 0.62, 0.08), 0.3, 0.6)
EYE = material("eye", (0.05, 0.04, 0.05), 0.1, 1.0)
STRAW = material("straw", (1.0, 0.82, 0.30), 0.6, 0.0)
GRASS = material("grass", (0.36, 0.72, 0.22), 0.6, 0.1)
HILL = material("hill", (0.45, 0.78, 0.35), 0.8, 0.0)
FAR = material("far hill", (0.50, 0.80, 0.56), 0.9, 0.0)
CLOUD = material("cloud", (1, 1, 1), 0.9, 0.0, emit=0.35)


def ball(at, scale, mat, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, location=at, rotation=rot)
    o = bpy.context.object
    o.scale = scale if hasattr(scale, "__len__") else (scale,) * 3
    bpy.ops.object.shade_smooth()
    o.data.materials.append(mat)
    return o


def egg(at, r, mat=SHELL, rot=(0, 0, 0)):
    o = ball(at, 1, mat, rot)
    for v in o.data.vertices:
        z = v.co.z
        taper = 1 - 0.17 * z
        v.co = Vector((v.co.x * taper * 0.79, v.co.y * taper * 0.79, z * 1.04))
    o.scale = (r, r, r)
    return o


def tube(points, r, mat, closed=False):
    c = bpy.data.curves.new("tube", "CURVE")
    c.dimensions = "3D"
    c.bevel_depth = r
    c.bevel_resolution = 5
    c.resolution_u = 8
    s = c.splines.new("NURBS")
    s.points.add(len(points) - 1)
    for p, q in zip(s.points, points):
        p.co = (*q, 1)
    s.use_cyclic_u = closed
    s.use_endpoint_u = not closed
    s.order_u = 4
    o = bpy.data.objects.new("tube", c)
    c.materials.append(mat)
    scene.collection.objects.link(o)
    return o


def box(at, size, mat, rot=(0, 0, 0), bevel=0.05):
    bpy.ops.mesh.primitive_cube_add(size=1, location=at, rotation=rot)
    o = bpy.context.object
    o.scale = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    b = o.modifiers.new("bevel", "BEVEL")
    b.width = bevel
    b.segments = 4
    bpy.ops.object.shade_smooth()
    o.data.materials.append(mat)
    return o


def basket(cx, cy, cz):
    """Woven from separate strands: rows that weave in and out of upright staves."""
    staves, rows, height = 30, 11, 1.25

    def radius(t):
        return 1.0 + 0.42 * math.sin(t * math.pi / 2)

    for k in range(staves):
        a = 2 * math.pi * k / staves
        tube([(cx + radius(t) * math.cos(a), cy + radius(t) * math.sin(a), cz + t * height) for t in (0, .25, .5, .75, 1)], 0.045, WICKER_DARK)
    for row in range(rows):
        t = (row + 0.5) / rows
        pts = []
        for k in range(staves * 4):
            a = 2 * math.pi * k / (staves * 4)
            r = radius(t) + 0.055 * math.cos(a * staves / 2 + row * math.pi)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a), cz + t * height))
        tube(pts, 0.062, WICKER, closed=True)
    # A twisted rim and handle.
    for turn in range(3):
        phase = turn * 2 * math.pi / 3
        rim = []
        for k in range(240):
            a = 2 * math.pi * k / 240
            w = a * 18 + phase
            r = 1.45 + 0.065 * math.cos(w)
            rim.append((cx + r * math.cos(a), cy + r * math.sin(a), cz + height + 0.02 + 0.065 * math.sin(w)))
        tube(rim, 0.075, WICKER_DARK if turn == 0 else WICKER, closed=True)
        hoop = []
        for k in range(121):
            a = math.pi * k / 120
            w = a * 14 + phase
            r = 1.42 + 0.06 * math.cos(w)
            hoop.append((cx + r * math.cos(a), cy + 0.06 * math.sin(w), cz + height + r * 1.12 * math.sin(a)))
        tube(hoop, 0.07, WICKER_DARK if turn == 0 else WICKER)
    ball((cx, cy, cz + 0.75), (1.25, 1.25, 0.32), STRAW)
    for _ in range(170):
        a, r = random.uniform(0, 2 * math.pi), random.uniform(0.95, 1.36)
        p = Vector((cx + r * math.cos(a), cy + r * math.sin(a), cz + height - 0.1))
        q = p + Vector((random.uniform(-.3, .3), random.uniform(-.3, .3), random.uniform(.08, .28)))
        tube([p, (p + q) / 2 + Vector((0, 0, .06)), q], 0.016, STRAW)
    for x, y, z, r, mat, rx, ry in [
        (-.72, -.42, .02, .52, SHELL, .25, -.35), (.02, -.72, .02, .54, BROWN_EGG, .3, .1), (.74, -.40, .03, .52, SHELL, .25, .4),
        (-.42, .35, .22, .54, SHELL, -.1, -.2), (.42, .35, .22, .54, GOLD_EGG, -.1, .25), (.0, -.12, .42, .55, SHELL, .1, -.08),
    ]:
        egg((cx + x, cy + y, cz + height + z), r, mat, (rx, ry, 0))


def hen(cx, cy, cz, side):
    """A white hen on her nest. [side] is 1 when she looks right, -1 when she looks left."""
    ball((cx, cy, cz + .48), (.68, .52, .52), FEATHER)
    ball((cx - side * .42, cy, cz + .74), (.36, .3, .36), FEATHER)
    ball((cx - side * .70, cy, cz + .98), (.16, .1, .33), FEATHER, (0, -side * .5, 0))
    ball((cx - side * .58, cy - .1, cz + .92), (.14, .1, .30), FEATHER, (0, -side * .8, 0))
    ball((cx + side * .40, cy, cz + .90), (.28, .28, .42), FEATHER, (0, side * .2, 0))
    ball((cx + side * .46, cy, cz + 1.22), .30, FEATHER)
    ball((cx - side * .08, cy - .46, cz + .52), (.40, .13, .27), FEATHER, (0, side * .25, 0))
    for k, (dx, dz, r) in enumerate([(.28, 1.50, .10), (.43, 1.58, .125), (.58, 1.52, .10)]):
        ball((cx + side * dx, cy, cz + dz), (r, .06, r * 1.25), COMB)
    bpy.ops.mesh.primitive_cone_add(vertices=32, radius1=.12, depth=.32, location=(cx + side * .82, cy - .08, cz + 1.19), rotation=(0, side * math.pi / 2, -side * .2))
    bpy.context.object.data.materials.append(BEAK)
    bpy.ops.object.shade_smooth()
    ball((cx + side * .68, cy - .08, cz + .98), (.07, .06, .13), COMB)
    ball((cx + side * .56, cy - .25, cz + 1.27), (.065, .05, .085), EYE)
    ball((cx + side * .585, cy - .295, cz + 1.30), .022, CLOUD)


def coop(cx, cy, cz, side):
    """A nest box open at the front, with a red roof and a ramp towards the middle. [side] is 1 on the left."""
    w = 2.2
    box((cx, cy + .75, cz + .95), (w, .12, 1.9), WOOD_DARK)
    box((cx, cy, cz - .08), (w + .3, 1.7, .16), WOOD)
    box((cx - side * w / 2, cy, cz + .95), (.12, 1.6, 1.9), WOOD)
    for k in range(5):
        box((cx + side * (w / 2 - .02), cy + .72, cz + .2 + k * .38), (.12, .2, .34), WOOD)
    for s in (-1, 1):
        o = box((cx + s * .72, cy - .05, cz + 2.28), (1.75, 2.1, .16), ROOF, (0, s * .48, 0))
        for k in range(4):
            box((cx + s * (.2 + k * .38), cy - 1.12, cz + 2.56 - k * .20), (.05, .05, .2), ROOF, (0, s * .48, 0), .02)
    box((cx - side * .1, cy + .3, cz - 2.6), (.24, .24, 5), WOOD_DARK)
    for _ in range(120):
        p = Vector((cx + random.uniform(-.95, .95), cy + random.uniform(-.75, -.4), cz + .06))
        q = p + Vector((random.uniform(-.3, .3), random.uniform(-.2, .1), random.uniform(.05, .26)))
        tube([p, (p + q) / 2 + Vector((0, 0, .05)), q], 0.02, STRAW)
    hen(cx + side * .05, cy - .2, cz + .1, side)
    # The ramp: a plank with a raised edge behind and in front.
    slope, length = .42, 2.5
    mid = Vector((cx + side * (w / 2 + .1 + length / 2 * math.cos(slope)), cy - .2, cz - .06 - length / 2 * math.sin(slope)))
    box(mid, (length, .75, .1), WOOD, (0, side * slope, 0))
    for dy in (-.38, .38):
        box(mid + Vector((0, dy, .08)), (length, .07, .2), WOOD_DARK, (0, side * slope, 0), .03)
    return lambda t: Vector((cx + side * (w / 2 + .1 + t * length * math.cos(slope)), cy - .2, cz + .40 - t * length * math.sin(slope)))


left = coop(-4.55, .6, 1.75, 1)
right = coop(4.55, .6, 1.75, -1)
egg(left(.45), .38, SHELL, (0, 1.1, 0))
egg(right(.72), .38, BROWN_EGG, (0, -1.5, 0))
basket(0, -.4, -1.35)
egg((-.95, -.5, 2.62), .42, SHELL, (.1, .55, 0))

# Meadow, hills, clouds and grass.
ball((0, 3, -9.45), (30, 14, 8), GRASS)
ball((-9, 22, -6), (13, 6, 5.6), HILL)
ball((8, 24, -7), (15, 6, 7.2), FAR)
for x, y, z, r in [(-3.4, 18, 5.9, 1.0), (-2.3, 18, 6.3, 1.35), (-1.0, 18, 5.9, 1.0), (3.2, 18, 4.9, .8), (4.1, 18, 5.2, 1.1), (5.2, 18, 4.9, .85)]:
    ball((x, y, z), (r * 1.25, r, r * .8), CLOUD)
blade = [material(f"blade{k}", c, .6, .1) for k, c in enumerate([(.30, .66, .18), (.44, .80, .26), (.24, .56, .16)])]
for _ in range(1500):
    x, y = random.uniform(-7, 7), random.uniform(-3.5, 3)
    if x * x + (y + .4) ** 2 < 1.4:
        continue
    d = 1 - (x / 30) ** 2 - ((y - 3) / 14) ** 2
    z = -9.45 + 8 * math.sqrt(d)
    h = random.uniform(.12, .34)
    lean = random.uniform(-.12, .12)
    tube([(x, y, z - .05), (x + lean * .4, y, z + h * .6), (x + lean, y, z + h)], .02, random.choice(blade))
world = bpy.data.worlds.new("sky")
scene.world = world
world.use_nodes = True
nodes, links = world.node_tree.nodes, world.node_tree.links
coord, split = nodes.new("ShaderNodeTexCoord"), nodes.new("ShaderNodeSeparateXYZ")
ramp = nodes.new("ShaderNodeValToRGB")
ramp.color_ramp.elements[0].position, ramp.color_ramp.elements[0].color = 0.0, (1.0, .84, .50, 1)
ramp.color_ramp.elements[1].position, ramp.color_ramp.elements[1].color = 0.30, (.02, .26, .85, 1)
middle = ramp.color_ramp.elements.new(.05)
middle.color = (.25, .66, 1.0, 1)
links.new(coord.outputs["Generated"], split.inputs[0])
links.new(split.outputs["Z"], ramp.inputs[0])
links.new(ramp.outputs[0], nodes["Background"].inputs[0])
nodes["Background"].inputs[1].default_value = .85


def light(kind, at, target, energy, color, size):
    data = bpy.data.lights.new(kind, kind)
    data.energy, data.color = energy, color
    if kind == "SUN":
        data.angle = size
    else:
        data.size = size
    o = bpy.data.objects.new(kind, data)
    o.location = at
    o.rotation_euler = (Vector(target) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(o)


light("SUN", (-5, -8, 9), (0, 0, 0), 2.7, (1, .92, .80), .12)
light("AREA", (6, -6, 3), (0, 0, 1), 190, (1, .80, .60), 4)
light("AREA", (0, 6, 7), (0, 0, 1), 500, (1, .86, .55), 4)

camera = bpy.data.cameras.new("camera")
camera.lens = 40
eye = bpy.data.objects.new("camera", camera)
eye.location = (0, -13.2, 2.3)
eye.rotation_euler = (Vector((0, 0, 1.25)) - eye.location).to_track_quat("-Z", "Y").to_euler()
scene.collection.objects.link(eye)
scene.camera = eye
camera.dof.use_dof = True
camera.dof.focus_distance = 13
camera.dof.aperture_fstop = 1.2

scene.render.engine = "CYCLES"
scene.cycles.samples = samples
scene.cycles.use_denoising = True
scene.cycles.max_bounces = 5
scene.view_settings.view_transform = "Standard"
scene.view_settings.look = "None"
scene.render.resolution_x, scene.render.resolution_y = 1110, 548
scene.render.filepath = out
bpy.ops.render.render(write_still=True)
