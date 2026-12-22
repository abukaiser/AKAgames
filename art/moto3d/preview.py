"""
Renders a glb with Cycles for checking by eye: preview.py model.glb out.png [view]
views: side, front34, rear34, rider (from the saddle), top
"""
import math
import os
import sys

import bpy
from mathutils import Vector


def main(path, out, view="front34", res=(int(os.environ.get("PW", 900)), int(os.environ.get("PH", 600)))):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=path)
    sc = bpy.context.scene
    sc.render.engine = "CYCLES"
    sc.cycles.samples = int(os.environ.get("PS", 48))
    sc.cycles.use_denoising = True
    sc.render.resolution_x, sc.render.resolution_y = res
    sc.render.film_transparent = False
    world = bpy.data.worlds.new("w")
    sc.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes["Background"]
    bg.inputs["Color"].default_value = (0.62, 0.72, 0.85, 1)
    bg.inputs["Strength"].default_value = 0.9
    sun = bpy.data.lights.new("sun", "SUN")
    sun.energy = 4.0
    so = bpy.data.objects.new("sun", sun)
    so.rotation_euler = (math.radians(50), 0, math.radians(35))
    sc.collection.objects.link(so)
    # A grey floor.
    bpy.ops.mesh.primitive_plane_add(size=40)
    fl = bpy.context.object
    m = bpy.data.materials.new("floor")
    m.use_nodes = True
    m.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.35, 0.36, 0.38, 1)
    fl.data.materials.append(m)
    cam = bpy.data.cameras.new("cam")
    co = bpy.data.objects.new("cam", cam)
    sc.collection.objects.link(co)
    sc.camera = co
    meshes = [o for o in sc.objects if o.type == "MESH" and o is not fl]
    lo = Vector((1e9,) * 3)
    hi = Vector((-1e9,) * 3)
    for o in meshes:
        for c in o.bound_box:
            p = o.matrix_world @ Vector(c)
            lo = Vector(map(min, lo, p))
            hi = Vector(map(max, hi, p))
    center = (lo + hi) / 2
    size = (hi - lo).length
    cam.lens = 50
    eyes = {
        "side": Vector((size * 1.6, 0, 0.2 * size)),
        "front34": Vector((size * 1.0, size * 1.2, size * 0.45)),
        "rear34": Vector((-size * 0.9, -size * 1.3, size * 0.5)),
        "top": Vector((0.01, 0, size * 2.2)),
    }
    if view == "rider":
        for o in meshes:
            if o.name.startswith(("RiderHead", "RiderBody")) or (os.environ.get("NOBODY") and o.name.startswith("Car")):
                o.hide_render = True
        eye = [o for o in sc.objects if o.name.startswith("Eye")][0]
        co.location = eye.matrix_world.translation
        target = co.location + Vector((0, 2.0, float(os.environ.get("PITCH", -0.3))))
        cam.lens = 19
    else:
        co.location = center + eyes[view]
        target = center
    d = target - co.location
    co.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
    cam.clip_start = 0.02
    sc.render.filepath = out
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    a = [x for x in sys.argv[1:]]
    main(a[0], a[1], a[2] if len(a) > 2 else "front34")
