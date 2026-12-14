"""
Traffic for Moto Rush: Quaternius' CC0 cars and van, resized to the game's vehicles, and a lorry
and a bus of our own. Each glb faces +Y in Blender (forward, -Z in the game), origin on the ground
at its centre. Materials: Paint (recoloured per car), CarGlass, CarHead, CarTail (brighter when
braking). Nodes BlinkL and BlinkR are the indicators, shown while a car changes lane.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

import common as C  # noqa: E402

# Source file, the game's vehicle it stands for, its length and width there, and the body colour
# material to recolour (None keeps the model's own, as for the taxi).
CARS = [
    ("cars/NormalCar2.blend", "hatch", 3.7, 1.78, "LightBlue"),
    ("cars/NormalCar1.blend", "saloon", 4.6, 1.85, "Blue"),
    ("cars/Taxi.blend", "taxi", 4.6, 1.85, None),
    ("cars/SportsCar.blend", "coupe", 4.4, 1.85, "Orange"),
    ("cars/SportsCar2.blend", "coupe2", 4.4, 1.85, "White"),
    ("cars/SUV.blend", "suv", 4.5, 2.0, "White"),
    ("transport/Ambulance.blend", "van", 5.4, 2.0, "White"),
]


def car_mats():
    return dict(
        paint=C.mat("Paint", (0.8, 0.1, 0.1), metal=0.4, rough=0.3, coat=1.0),
        glass=C.mat("CarGlass", (0.03, 0.04, 0.05), metal=0.2, rough=0.08),
        head=C.mat("CarHead", (1.0, 0.97, 0.9), emit=(1.0, 0.95, 0.85), strength=3.0),
        tail=C.mat("CarTail", (0.5, 0.02, 0.02), emit=(1.0, 0.05, 0.03), strength=1.5),
        blink=C.mat("CarBlink", (0.9, 0.45, 0.02), emit=(1.0, 0.5, 0.0), strength=6.0),
        tyre=C.mat("Rubber", (0.03, 0.03, 0.032), rough=0.9),
        black=C.mat("Black", (0.025, 0.025, 0.028), rough=0.55),
        grey=C.mat("Trim", (0.35, 0.36, 0.38), metal=0.6, rough=0.4),
        chrome=C.mat("Chrome", (0.92, 0.92, 0.94), metal=1.0, rough=0.08),
        white=C.mat("White", (0.85, 0.86, 0.87), rough=0.45),
    )


def _bounds(objs):
    lo = Vector((1e9,) * 3)
    hi = Vector((-1e9,) * 3)
    for o in objs:
        for v in o.data.vertices:
            p = o.matrix_world @ v.co
            lo = Vector(map(min, lo, p))
            hi = Vector(map(max, hi, p))
    return lo, hi


def convert(src, name, length, width, paint_name):
    C.reset()
    M = car_mats()
    path = os.path.join(C.SRC, src)
    with bpy.data.libraries.load(path, link=False) as (s, d):
        d.objects = list(s.objects)
    meshes = []
    for o in d.objects:
        if o is not None and o.type == "MESH":
            bpy.context.scene.collection.objects.link(o)
            meshes.append(o)
    bpy.context.view_layer.update()
    car = C.join("Car", meshes)
    me = car.data
    # Which end is the front: the headlights.
    names = [m.name.split(".")[0] for m in me.materials]
    lo, hi = _bounds([car])
    along = 1 if (hi.y - lo.y) >= (hi.x - lo.x) else 0
    if along == 0:
        me.transform(Matrix.Rotation(math.pi / 2, 4, "Z"))
    hl = [p for p in me.polygons if "Headlight" in names[p.material_index] or names[p.material_index] == "Lights"]
    tl = [p for p in me.polygons if "Tail" in names[p.material_index]]
    hy = sum(p.center.y for p in hl) / max(1, len(hl))
    ty = sum(p.center.y for p in tl) / max(1, len(tl)) if tl else -hy
    if hy < ty:
        me.transform(Matrix.Rotation(math.pi, 4, "Z"))
    lo, hi = _bounds([car])
    # Ignore mirrors when measuring the width: take the body below the windows.
    body_w = hi.x - lo.x
    me.transform(Matrix.Translation(-Vector(((lo.x + hi.x) / 2, (lo.y + hi.y) / 2, lo.z))))
    me.transform(Matrix.Diagonal((width / body_w, length / (hi.y - lo.y), width / body_w, 1)))
    # Materials: the body colour becomes Paint, the rest map onto the shared set.
    remap = {}
    for i, n in enumerate(names):
        if paint_name and n == paint_name:
            remap[i] = M["paint"]
        elif n == "Windows":
            remap[i] = M["glass"]
        elif n in ("Headlights",):
            remap[i] = M["head"]
        elif n in ("TailLights",):
            remap[i] = M["tail"]
        elif n == "Black" or n == "Material" or n == "Bumper":
            remap[i] = M["black"]
        elif n == "Grey":
            remap[i] = M["grey"]
        else:
            remap[i] = None
    old = [p.material_index for p in me.polygons]
    keep = [remap[i] or me.materials[i] for i in range(len(names))]
    me.materials.clear()
    order = []
    for m in keep:
        if m.name not in order:
            order.append(m.name)
            me.materials.append(m)
    me.polygons.foreach_set("material_index", [order.index(keep[i].name) for i in old])
    # The ambulance becomes a plain van: its red stripes take the paint and its roof lights go.
    if name == "van":
        for p in me.polygons:
            if me.materials[p.material_index].name.split(".")[0] in ("Red",):
                p.material_index = order.index("Paint")
        lights = [p.index for p in me.polygons if me.materials[p.material_index].name.split(".")[0] == "Lights"]
        bm = bmesh.new()
        bm.from_mesh(me)
        bm.faces.ensure_lookup_table()
        top = max(v.co.z for v in bm.verts)
        gone = [bm.faces[i] for i in lights if bm.faces[i].calc_center_median().z > top - 0.35]
        bmesh.ops.delete(bm, geom=gone, context="FACES")
        bm.to_mesh(me)
        bm.free()
        for m in (M["head"], M["tail"]):
            if m.name not in order:
                order.append(m.name)
                me.materials.append(m)
        for p in me.polygons:
            if me.materials[p.material_index].name.split(".")[0] == "Lights":
                p.material_index = order.index("CarHead") if p.center.y > 0 else order.index("CarTail")
    for p in me.polygons:
        p.use_smooth = False
    blinkers(car, length, width, M)
    return [car] + [o for o in bpy.data.objects if o.name.startswith("Blink")]


def blinkers(car, length, width, M):
    lo, hi = _bounds([car])
    z = lo.z + (hi.z - lo.z) * 0.42
    for side, sx in (("L", -1), ("R", 1)):
        parts = []
        for end in (-1, 1):
            parts.append(C.sphere(f"b{side}{end}", (sx * (width / 2 - 0.12), end * (length / 2 - 0.03), z), 0.06, M["blink"], segs=10, rings=6))
        C.join(f"Blink{side}", parts)


def box_vehicle(name, length, width, M, bus=False):
    """Our lorry and bus: bevelled boxes with windows, lamps and six wheels."""
    C.reset()
    M = car_mats()
    parts = []
    L, W = length, width
    if bus:
        parts.append(C.box("Body", (0, 0, 1.72), (W, L, 2.7), M["paint"], bevel=0.12))
        parts.append(C.box("Skirt", (0, 0, 0.45), (W - 0.04, L - 0.3, 0.3), M["black"], bevel=0.04))
        for sx in (-1, 1):
            parts.append(C.box(f"Windows{sx}", (sx * (W / 2 + 0.005), -0.4, 2.05), (0.02, L - 2.4, 0.95), M["glass"]))
            for k in range(7):
                parts.append(C.box(f"Pillar{sx}{k}", (sx * (W / 2 + 0.012), -L / 2 + 1.3 + k * (L - 2.4) / 6, 2.05), (0.02, 0.12, 0.97), M["paint"]))
            parts.append(C.box(f"Stripe{sx}", (sx * (W / 2 + 0.008), 0, 1.25), (0.02, L - 0.4, 0.12), M["white"]))
        parts.append(C.box("Windscreen", (0, L / 2 + 0.005, 1.95), (W - 0.2, 0.02, 1.4), M["glass"]))
        parts.append(C.box("RearWindow", (0, -L / 2 - 0.005, 2.3), (W - 0.4, 0.02, 0.7), M["glass"]))
        parts.append(C.box("Sign", (0, L / 2 + 0.01, 2.82), (W - 0.5, 0.02, 0.28), C.mat("BusSign", (0.9, 0.6, 0.1), emit=(1.0, 0.6, 0.1), strength=2.0)))
        parts.append(C.box("RoofUnit", (0, -1.5, 3.12), (W - 0.6, 3.0, 0.22), M["white"], bevel=0.06))
        axles = (L / 2 - 2.4, -L / 2 + 2.6)
        rh = 0.5
        head_z, tail_z = 0.75, 0.9
    else:
        cab_l = 2.2
        parts.append(C.box("Cargo", (0, -cab_l / 2 - 0.1, 2.0), (W, L - cab_l - 0.2, 2.9), C.mat("CargoBox", (0.92, 0.93, 0.94), rough=0.45), bevel=0.05))
        parts.append(C.box("Chassis", (0, 0, 0.75), (W - 0.4, L - 0.2, 0.3), M["black"]))
        parts.append(C.box("Cab", (0, L / 2 - cab_l / 2, 1.75), (W - 0.06, cab_l, 2.3), M["paint"], bevel=0.14))
        parts.append(C.box("Screen", (0, L / 2 + 0.005, 2.25), (W - 0.3, 0.02, 0.9), M["glass"]))
        for sx in (-1, 1):
            parts.append(C.box(f"Door{sx}", (sx * (W / 2 - 0.02), L / 2 - 0.9, 2.3), (0.02, 1.0, 0.7), M["glass"]))
            parts.append(C.box(f"Mirror{sx}", (sx * (W / 2 + 0.15), L / 2 - 0.3, 2.3), (0.06, 0.1, 0.35), M["black"]))
            parts.append(C.box(f"Guard{sx}", (sx * (W / 2 - 0.15), -0.6, 0.7), (0.05, 3.2, 0.2), M["grey"]))
        parts.append(C.box("Grille", (0, L / 2 + 0.005, 1.15), (W - 0.5, 0.02, 0.6), M["black"]))
        parts.append(C.box("Bumper", (0, L / 2 + 0.04, 0.6), (W, 0.12, 0.3), M["black"], bevel=0.03))
        parts.append(C.box("RearDoors", (0, -L / 2 + 0.09, 2.0), (W - 0.1, 0.02, 2.7), C.mat("CargoDoors", (0.8, 0.81, 0.83), rough=0.5)))
        axles = (L / 2 - 1.2, -L / 2 + 2.2, -L / 2 + 1.1)
        rh = 0.52
        head_z, tail_z = 0.75, 0.75
    for ay in axles:
        for sx in (-1, 1):
            parts.append(C.cylinder(f"Tyre{ay}{sx}", (sx * (W / 2 - 0.2), ay, rh), rh, 0.34, M["tyre"], axis="X", segs=20))
            parts.append(C.cylinder(f"Hub{ay}{sx}", (sx * (W / 2 - 0.02), ay, rh), rh * 0.55, 0.02, M["grey"], axis="X", segs=16))
    for sx in (-1, 1):
        parts.append(C.box(f"Head{sx}", (sx * (W / 2 - 0.3), L / 2 + 0.01, head_z), (0.32, 0.03, 0.16), M["head"], bevel=0.02))
        parts.append(C.box(f"Tail{sx}", (sx * (W / 2 - 0.2), -L / 2 - 0.01, tail_z), (0.2, 0.03, 0.3), M["tail"], bevel=0.02))
    car = C.join("Car", parts)
    blinkers(car, L, W, M)
    return [car] + [o for o in bpy.data.objects if o.name.startswith("Blink")]


def main():
    for src, name, length, width, paint in CARS:
        objs = convert(src, name, length, width, paint)
        out = os.path.join(C.ASSETS, f"car_{name}.glb")
        C.export_glb(out, objs)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB")
    for name, length, width, bus in (("lorry", 8.6, 2.45, False), ("bus", 11.0, 2.5, True)):
        objs = box_vehicle(name, length, width, None, bus)
        out = os.path.join(C.ASSETS, f"car_{name}.glb")
        C.export_glb(out, objs)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB")


if __name__ == "__main__":
    main()
