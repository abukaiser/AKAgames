"""
The rider: Quaternius' CC0 "Animated Men" character in riding gear, posed on a bike with
inverse kinematics and baked into a still mesh, with a helmet of our own.
"""
import math
import os

import bmesh
import bpy
from mathutils import Matrix, Vector

import common as C

HEIGHT = 1.76


def _append_character():
    path = os.path.join(C.SRC, "men", "Smooth_Male_LongSleeve.blend")
    with bpy.data.libraries.load(path, link=False) as (src, dst):
        dst.objects = [n for n in src.objects if n in ("BaseHuman", "HumanArmature")]
    for o in dst.objects:
        bpy.context.scene.collection.objects.link(o)
    arm = bpy.data.objects["HumanArmature"]
    body = bpy.data.objects["BaseHuman"]
    arm.animation_data_clear()
    for pb in arm.pose.bones:
        pb.location = (0, 0, 0)
        pb.rotation_mode = "XYZ"
        pb.rotation_euler = (0, 0, 0)
        pb.rotation_quaternion = (1, 0, 0, 0)
        pb.scale = (1, 1, 1)
    return arm, body


def _world_head(arm, name):
    return arm.matrix_world @ arm.pose.bones[name].head


def _place_bone(arm, name, world_point):
    """Moves a pose bone (with no posed parent) so its head is at a world point."""
    pb = arm.pose.bones[name]
    local = arm.matrix_world.inverted() @ Vector(world_point)
    m = pb.bone.matrix_local.copy()
    m.translation = local
    pb.matrix = m


def _rotate_world(arm, name, axis, angle):
    """Turns a pose bone about a world axis through its head; its children follow."""
    pb = arm.pose.bones[name]
    bpy.context.view_layer.update()
    m = pb.matrix.copy()
    a = (arm.matrix_world.to_3x3().inverted() @ axis).normalized()
    r = Matrix.Rotation(angle, 4, a)
    pivot = m.translation.copy()
    pb.matrix = Matrix.Translation(pivot) @ r @ Matrix.Translation(-pivot) @ m
    bpy.context.view_layer.update()


def _empty(name, point):
    e = bpy.data.objects.new(name, None)
    e.location = point
    bpy.context.scene.collection.objects.link(e)
    return e


def build(spec, mats):
    """
    Poses the rider for a bike. [spec]: hip (y, z), lean (degrees forward), grip (y, x, z) for
    the right hand, peg (y, x, z) for the right foot, knee (outwards), elbow (outwards), head
    (degrees of extra tilt). Returns (body, head) mesh objects, still in bike space.
    """
    arm, body = _append_character()
    zmax = max((body.matrix_world @ Vector(c)).z for c in body.bound_box)
    s = HEIGHT / zmax
    arm.scale = (s, s, s)
    arm.rotation_euler = (0, 0, math.pi)  # face +Y, forward on the bike
    bpy.context.view_layer.update()

    # Seat the pelvis on the saddle.
    pelvis = (_world_head(arm, "UpperLeg.L") + _world_head(arm, "UpperLeg.R")) / 2
    hy, hz = spec["hip"]
    arm.location = Vector((0, hy, hz)) - pelvis
    bpy.context.view_layer.update()

    lean = math.radians(spec["lean"])
    pbs = arm.pose.bones
    tilt = math.radians(spec.get("head", 0))
    # Lean the back forward about the bike's cross axis, then lift the head to look ahead.
    for name, a in (("Hips", lean * 0.3), ("Abdomen", lean * 0.35), ("Torso", lean * 0.35), ("Neck", -lean * 0.45 - tilt * 0.5), ("Head", -lean * 0.4 - tilt * 0.5)):
        _rotate_world(arm, name, Vector((1, 0, 0)), -a)

    # Hands to the grips and feet to the pegs, by IK.
    gy, gx, gz = spec["grip"]
    py_, px_, pz = spec["peg"]
    knee = spec.get("knee", 0.3)
    elbow = spec.get("elbow", 0.45)
    for side, sx in (("L", -1.0), ("R", 1.0)):
        # The character's left is the bike's left (-X) once turned round.
        hand = _empty(f"grip.{side}", (sx * gx, gy, gz))
        pole = _empty(f"elbow.{side}", (sx * (gx + elbow), gy - 0.45, gz - 0.35))
        c = pbs[f"LowerArm.{side}"].constraints.new("IK")
        c.target = hand
        c.pole_target = pole
        c.pole_angle = math.radians(-90 if side == "L" else -90)
        c.chain_count = 2
        _place_bone(arm, f"Foot.{side}", (sx * px_, py_ - 0.05, pz))
        _place_bone(arm, f"PoleTarget.{side}", (sx * (px_ + knee), py_ + 1.2, pz + 0.55))
    bpy.context.view_layer.update()
    # The hands close round the grips.
    for side in ("L", "R"):
        pbs[f"Fingers.{side}"].rotation_euler.x = math.radians(70)
        pbs[f"MiddleHand.{side}"].rotation_euler.x = math.radians(25)
    bpy.context.view_layer.update()

    # Bake the pose into a still mesh.
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(body.evaluated_get(dg))
    me.transform(body.matrix_world)
    me.name = "RiderBody"
    rider = bpy.data.objects.new("RiderBody", me)
    bpy.context.scene.collection.objects.link(rider)
    head_c = arm.matrix_world @ ((pbs["Head"].head + pbs["Head"].tail) / 2)
    head_dir = (arm.matrix_world.to_3x3() @ (pbs["Head"].tail - pbs["Head"].head)).normalized()
    neck_base = arm.matrix_world @ pbs["Neck"].head
    _dress(rider, body)
    arms = _split_arms(rider, body)
    for o in list(bpy.data.objects):
        if o.name in ("BaseHuman", "HumanArmature") or o.name.startswith(("grip.", "elbow.")):
            bpy.data.objects.remove(o, do_unlink=True)
    head = _helmet(head_c, head_dir, mats)
    _split_head(rider, neck_base, head_dir)
    return rider, head, arms


def _dress(rider, src):
    """Riding gear: a jacket in the bike's trim colour, dark trousers, boots and gloves."""
    me = rider.data
    names = [m.name for m in me.materials]
    jacket = C.mat("Trim", (0.12, 0.13, 0.15))
    trousers = C.mat("RiderTrousers", (0.035, 0.038, 0.045), rough=0.7)
    boots = C.mat("RiderBoots", (0.02, 0.02, 0.02), rough=0.45)
    gloves = C.mat("RiderGloves", (0.025, 0.025, 0.028), rough=0.5)
    skin = C.mat("RiderSkin", (0.55, 0.36, 0.25), rough=0.6)
    eyes = C.mat("RiderEyes", (0.02, 0.02, 0.02), rough=0.3)
    hair = C.mat("RiderHair", (0.04, 0.03, 0.025), rough=0.8)
    remap = {"Shirt": jacket, "Pants": trousers, "Socks": boots, "Shoes": boots, "Skin": gloves, "Eyes": eyes, "Hair": hair}
    new = [remap.get(n, skin) for n in names]
    old_idx = [p.material_index for p in me.polygons]
    me.materials.clear()
    for m in new:
        if m.name not in [x.name for x in me.materials]:
            me.materials.append(m)
    order = [x.name for x in me.materials]
    idx = [order.index(new[i].name) for i in old_idx]
    # Hands get gloves: faces whose vertices hang mostly off the hand bones.
    hand_groups = {g.index for g in src.vertex_groups if g.name.split(".")[0] in ("Palm", "MiddleHand", "Fingers", "Thumb", "ThumbEnd", "Thumb1", "Thumb2")}
    if gloves.name not in order:
        me.materials.append(gloves)
        order.append(gloves.name)
    sv = src.data.vertices
    for p in me.polygons:
        w = 0.0
        for v in p.vertices:
            w += sum(g.weight for g in sv[v].groups if g.group in hand_groups)
        if w / len(p.vertices) > 0.5:
            idx[p.index] = order.index(gloves.name)
    me.polygons.foreach_set("material_index", idx)
    for p in me.polygons:
        p.use_smooth = True


def _split_arms(rider, src):
    """Moves the forearms and gloved hands into their own object, shown alone in the first-person view."""
    groups = {g.index for g in src.vertex_groups if g.name.split(".")[0] in (
        "Palm", "MiddleHand", "Fingers", "Thumb", "ThumbEnd", "Thumb1", "Thumb2")}
    sv = src.data.vertices
    keep = set()
    for v in sv:
        tot = sum(g.weight for g in v.groups) or 1.0
        if sum(g.weight for g in v.groups if g.group in groups) / tot > 0.3:
            keep.add(v.index)
    me = rider.data.copy()
    me.name = "RiderArms"
    arms = bpy.data.objects.new("RiderArms", me)
    bpy.context.scene.collection.objects.link(arms)
    for ob, inside in ((arms, True), (rider, False)):
        bm = bmesh.new()
        bm.from_mesh(ob.data)
        bm.verts.ensure_lookup_table()
        gone = [f for f in bm.faces if (sum(1 for v in f.verts if v.index in keep) * 2 > len(f.verts)) != inside]
        bmesh.ops.delete(bm, geom=gone, context="FACES")
        bm.to_mesh(ob.data)
        bm.free()
        ob.data.validate()
    return arms


def _helmet(center, up, mats):
    """A full-face helmet in the bike's paint, with a dark visor and a trim stripe."""
    forward = Vector((0, 1, 0))
    side = forward.cross(up).normalized()
    fwd = up.cross(side).normalized()
    rot = Matrix((side, fwd, up)).transposed().to_4x4()
    parts = []
    shell = C.sphere("HelmetShell", (0, -0.005, 0.0), 0.152, mats["paint"], scale=(0.95, 1.1, 1.02), segs=36, rings=22)
    visor_mat = C.mat("Visor", (0.02, 0.025, 0.03), metal=0.6, rough=0.06)
    shell.data.materials.append(visor_mat)
    shell.data.materials.append(mats["trim"])
    for p in shell.data.polygons:
        n = p.normal
        if n.y > 0.42 and -0.24 < n.z < 0.44 and abs(n.x) < 0.86:
            p.material_index = 1
        elif abs(n.x) < 0.13 and n.z > 0.0 and n.y < 0.6:
            p.material_index = 2
    parts.append(shell)
    chin = C.sphere("Chin", (0, 0.055, -0.08), 0.098, mats["paint"], scale=(1.1, 1.0, 0.78), segs=24, rings=12)
    parts.append(chin)
    neck = C.cylinder("HelmetRim", (0, -0.015, -0.14), 0.12, 0.05, mats["black"], axis="Z", segs=20)
    parts.append(neck)
    head = C.join("RiderHead", parts)
    head.data.transform(rot)
    head.data.transform(Matrix.Translation(center + up * 0.025))
    for p in head.data.polygons:
        p.use_smooth = True
    return head


def _split_head(rider, neck_base, up):
    """Removes the head and hair under the helmet: everything above the base of the neck."""
    bm = bmesh.new()
    bm.from_mesh(rider.data)
    names = [m.name for m in rider.data.materials]
    gone = [f for f in bm.faces if (f.calc_center_median() - neck_base).dot(up) > 0.015
            or names[f.material_index] in ("RiderHair", "RiderEyes")]
    bmesh.ops.delete(bm, geom=gone, context="FACES")
    bm.to_mesh(rider.data)
    bm.free()
    rider.data.validate()
