"""
Shared helpers for building Moto Rush's 3D models in Blender (run with the bpy module).

Space: Blender's, in metres. X is right, Y is forward, Z is up, the ground is Z = 0. The glTF
exporter turns that into the game's frame: X right, Y up and forward along -Z.
"""
import math
import os

import bpy
import bmesh
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "moto3d")
# The downloaded CC0 packs (see README.md); not kept in the repository.
SRC = os.environ.get("MOTO3D_SRC", os.path.join(os.path.dirname(os.path.abspath(__file__)), "src"))


def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)


# ---------------------------------------------------------------- materials

_mats = {}


def mat(name, color=(0.8, 0.8, 0.8), metal=0.0, rough=0.5, coat=0.0, emit=None, strength=1.0, alpha=1.0, image=None):
    """A Principled material, reused by name."""
    m = bpy.data.materials.get(name)
    if m is not None:
        return m
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1.0)
    b.inputs["Metallic"].default_value = metal
    b.inputs["Roughness"].default_value = rough
    if coat > 0:
        b.inputs["Coat Weight"].default_value = coat
        b.inputs["Coat Roughness"].default_value = 0.05
    if emit is not None:
        b.inputs["Emission Color"].default_value = (*emit, 1.0)
        b.inputs["Emission Strength"].default_value = strength
    if alpha < 1.0:
        b.inputs["Alpha"].default_value = alpha
        m.surface_render_method = "BLENDED"
    if image is not None:
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(image, check_existing=True)
        nt.links.new(tex.outputs["Color"], b.inputs["Base Color"])
    m.diffuse_color = (*color, alpha)
    return m


def standard_mats(paint=(0.9, 0.3, 0.05), trim=(0.12, 0.13, 0.15)):
    """The bike's palette. Paint and Trim are recoloured in the game for each bike."""
    return dict(
        paint=mat("Paint", paint, metal=0.35, rough=0.28, coat=1.0),
        trim=mat("Trim", trim, metal=0.1, rough=0.45),
        chrome=mat("Chrome", (0.92, 0.92, 0.94), metal=1.0, rough=0.08),
        alu=mat("Alloy", (0.72, 0.73, 0.75), metal=1.0, rough=0.32),
        dark=mat("DarkMetal", (0.07, 0.07, 0.08), metal=0.7, rough=0.42),
        black=mat("Black", (0.025, 0.025, 0.028), metal=0.0, rough=0.55),
        rubber=mat("Rubber", (0.03, 0.03, 0.032), metal=0.0, rough=0.9),
        seat=mat("Seat", (0.035, 0.032, 0.03), metal=0.0, rough=0.62),
        engine=mat("Engine", (0.33, 0.34, 0.36), metal=0.9, rough=0.4),
        disc=mat("Disc", (0.6, 0.6, 0.62), metal=1.0, rough=0.22),
        head=mat("HeadLamp", (1.0, 0.97, 0.9), emit=(1.0, 0.95, 0.85), strength=6.0),
        tail=mat("TailLamp", (0.6, 0.02, 0.02), emit=(1.0, 0.04, 0.02), strength=3.0),
        amber=mat("Indicator", (0.9, 0.45, 0.02), emit=(1.0, 0.5, 0.0), strength=1.5),
        glass=mat("Screen", (0.25, 0.3, 0.35), metal=0.0, rough=0.05, alpha=0.35),
        dial=mat("Dial", (0.02, 0.03, 0.05), emit=(0.15, 0.55, 0.9), strength=1.2),
    )


# ---------------------------------------------------------------- meshes

def obj_from_bmesh(name, bm, material=None, smooth=True, parent=None):
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    ob = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(ob)
    if material is not None:
        me.materials.append(material)
    if smooth:
        for p in me.polygons:
            p.use_smooth = True
    if parent is not None:
        ob.parent = parent
    return ob


def loft(name, stations, material, n=16, closed_ends=True, subdiv=1, parent=None, power=2.0):
    """
    A smooth body through cross sections. Each station is (y, x, z, half_width, half_height) or
    with a sixth value for a flat bottom (0..1). The section is a superellipse of [power].
    """
    bm = bmesh.new()
    rings = []
    for st in stations:
        y, x, z, hw, hh = st[:5]
        flat = st[5] if len(st) > 5 else 0.0
        ring = []
        for k in range(n):
            t = 2 * math.pi * k / n
            c, s = math.cos(t), math.sin(t)
            sx = math.copysign(abs(c) ** (2 / power), c)
            sz = math.copysign(abs(s) ** (2 / power), s)
            if sz < 0:
                sz *= 1.0 - flat
            ring.append(bm.verts.new((x + hw * sx, y, z + hh * sz)))
        rings.append(ring)
    for a, b in zip(rings, rings[1:]):
        for k in range(n):
            bm.faces.new((a[k], a[(k + 1) % n], b[(k + 1) % n], b[k]))
    if closed_ends:
        bm.faces.new(list(reversed(rings[0])))
        bm.faces.new(rings[-1])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    ob = obj_from_bmesh(name, bm, material, parent=parent)
    if subdiv:
        m = ob.modifiers.new("sub", "SUBSURF")
        m.levels = subdiv
        m.render_levels = subdiv
    return ob


def tube(name, points, radius, material, segs=10, parent=None, cap=True):
    """A round tube through points, with rounded bends."""
    cu = bpy.data.curves.new(name, "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = radius
    cu.bevel_resolution = max(1, segs // 4)
    cu.use_fill_caps = cap
    sp = cu.splines.new("POLY")
    sp.points.add(len(points) - 1)
    for p, q in zip(sp.points, points):
        p.co = (*q, 1.0)
    ob = bpy.data.objects.new(name, cu)
    bpy.context.scene.collection.objects.link(ob)
    ob.data.materials.append(material)
    if parent is not None:
        ob.parent = parent
    return ob


def smooth_tube(name, points, radius, material, segs=10, parent=None):
    """A tube along a smooth (NURBS) path through the points."""
    cu = bpy.data.curves.new(name, "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = radius
    cu.bevel_resolution = max(1, segs // 4)
    cu.use_fill_caps = True
    cu.resolution_u = 6
    sp = cu.splines.new("NURBS")
    sp.points.add(len(points) - 1)
    for p, q in zip(sp.points, points):
        p.co = (*q, 1.0)
    sp.use_endpoint_u = True
    sp.order_u = 3
    ob = bpy.data.objects.new(name, cu)
    bpy.context.scene.collection.objects.link(ob)
    ob.data.materials.append(material)
    if parent is not None:
        ob.parent = parent
    return ob


def box(name, center, size, material, bevel=0.0, parent=None, rot=(0, 0, 0)):
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=size, verts=bm.verts)
    ob = obj_from_bmesh(name, bm, material, smooth=False, parent=parent)
    ob.location = center
    ob.rotation_euler = rot
    if bevel > 0:
        m = ob.modifiers.new("bev", "BEVEL")
        m.width = bevel
        m.segments = 2
        m.limit_method = "ANGLE"
        ob.data.polygons.foreach_set("use_smooth", [True] * len(ob.data.polygons))
    return ob


def cylinder(name, center, radius, depth, material, axis="X", segs=24, parent=None, smooth=True, cap=True, radius2=None):
    """A cylinder (or cone, with radius2) along an axis."""
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=cap, cap_tris=False, segments=segs, radius1=radius,
                          radius2=radius if radius2 is None else radius2, depth=depth)
    if axis == "X":
        bmesh.ops.rotate(bm, verts=bm.verts, cent=(0, 0, 0), matrix=Matrix.Rotation(math.pi / 2, 3, "Y"))
    elif axis == "Y":
        bmesh.ops.rotate(bm, verts=bm.verts, cent=(0, 0, 0), matrix=Matrix.Rotation(math.pi / 2, 3, "X"))
    ob = obj_from_bmesh(name, bm, material, smooth=smooth, parent=parent)
    ob.location = center
    if smooth:
        # Flat caps, smooth sides.
        ob.data.shade_smooth_by_angle(angle=math.radians(40)) if hasattr(ob.data, "shade_smooth_by_angle") else None
    return ob


def sphere(name, center, radius, material, scale=(1, 1, 1), segs=20, rings=12, parent=None):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=segs, v_segments=rings, radius=radius)
    bmesh.ops.scale(bm, vec=scale, verts=bm.verts)
    ob = obj_from_bmesh(name, bm, material, parent=parent)
    ob.location = center
    return ob


def lathe(name, profile, material, axis_center, segs=32, parent=None, smooth=True):
    """
    Spins a profile of (radius, offset along X) round the X axis: tyres, rims and hubs. The
    result is centred on [axis_center].
    """
    bm = bmesh.new()
    rings = []
    for k in range(segs):
        t = 2 * math.pi * k / segs
        ring = [bm.verts.new((dx, r * math.cos(t), r * math.sin(t))) for r, dx in profile]
        rings.append(ring)
    for k in range(segs):
        a, b = rings[k], rings[(k + 1) % segs]
        for i in range(len(profile) - 1):
            bm.faces.new((a[i], a[i + 1], b[i + 1], b[i]))
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    ob = obj_from_bmesh(name, bm, material, smooth=smooth, parent=parent)
    ob.location = axis_center
    return ob


def join(name, objs, parent=None):
    """Applies modifiers and joins objects into one mesh, keeping their materials."""
    dg = bpy.context.evaluated_depsgraph_get()
    bm = bmesh.new()
    mats = []
    for ob in objs:
        ev = ob.evaluated_get(dg)
        me = bpy.data.meshes.new_from_object(ev)
        me.transform(ob.matrix_world)
        index = {}
        for i, m in enumerate(me.materials):
            if m.name not in [x.name for x in mats]:
                mats.append(m)
            index[i] = [x.name for x in mats].index(m.name)
        for p in me.polygons:
            p.material_index = index.get(p.material_index, 0)
        tmp = bmesh.new()
        tmp.from_mesh(me)
        nv = len(bm.verts)
        me2 = bpy.data.meshes.new("tmp")
        tmp.to_mesh(me2)
        tmp.free()
        bm.from_mesh(me2)
        bpy.data.meshes.remove(me2)
        bpy.data.meshes.remove(me)
    for ob in objs:
        bpy.data.objects.remove(ob, do_unlink=True)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    for m in mats:
        me.materials.append(m)
    ob = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(ob)
    if parent is not None:
        ob.parent = parent
    return ob


def set_origin(ob, point):
    """Moves an object's origin to a world point, leaving its mesh where it is."""
    p = Vector(point)
    ob.data.transform(Matrix.Translation(-p + ob.location))
    ob.location = p


def export_glb(path, objects=None):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if objects is not None:
        bpy.ops.object.select_all(action="DESELECT")
        for o in objects:
            o.select_set(True)
    bpy.ops.export_scene.gltf(
        filepath=path,
        export_format="GLB",
        use_selection=objects is not None,
        export_apply=True,
        export_yup=True,
        export_texcoords=True,
        export_normals=True,
        export_tangents=False,
        export_materials="EXPORT",
        export_cameras=False,
        export_lights=False,
        export_animations=False,
        export_skins=False,
        export_morph=False,
        export_extras=False,
        export_image_format="AUTO",
    )
