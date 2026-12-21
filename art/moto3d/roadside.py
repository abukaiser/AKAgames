"""
Highway Dash's own roadside, placed by Highway Run on top of the scenery Moto Rush shares: wind
turbines whose rotor turns (node Rotor, about its local Z in glTF), billboards, post-and-rail
fences, hay bales, a barn and silo, highway signs and LED street lights. All modelled here.

    python roadside.py            # everything
    python roadside.py billboards # or one group: turbine billboards fence hay barn signs lamps
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
import bmesh  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402
from PIL import Image, ImageDraw, ImageFont  # noqa: E402

import common as C  # noqa: E402

TMP = os.path.join(os.environ.get("TMPDIR", "/tmp"), "moto3d_roadside")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def out(name, objs):
    path = os.path.join(C.ASSETS, f"{name}.glb")
    C.export_glb(path, objs)
    print("wrote", path, os.path.getsize(path) // 1024, "KiB")


def font(size):
    try:
        return ImageFont.truetype(FONT, size)
    except OSError:
        return ImageFont.load_default(size)


def image_mat(name, path, rough=0.5, emit=0.0):
    """A material showing an image, optionally glowing with it (lit signs)."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    b.inputs["Roughness"].default_value = rough
    t = nt.nodes.new("ShaderNodeTexImage")
    t.image = bpy.data.images.load(path)
    nt.links.new(t.outputs["Color"], b.inputs["Base Color"])
    if emit > 0:
        nt.links.new(t.outputs["Color"], b.inputs["Emission Color"])
        b.inputs["Emission Strength"].default_value = emit
    return m


def panel(name, center, w, h, material, facing=-1):
    """A flat picture [w] by [h] facing along Y ([facing] -1: towards -Y), with UVs over the whole picture."""
    bm = bmesh.new()
    uv = bm.loops.layers.uv.new()
    cx, cy, cz = center
    vs = [bm.verts.new((cx - w / 2, cy, cz - h / 2)), bm.verts.new((cx + w / 2, cy, cz - h / 2)),
          bm.verts.new((cx + w / 2, cy, cz + h / 2)), bm.verts.new((cx - w / 2, cy, cz + h / 2))]
    uvs = [(0, 0), (1, 0), (1, 1), (0, 1)]
    if facing > 0:
        vs = [vs[1], vs[0], vs[3], vs[2]]
    f = bm.faces.new(vs)
    for loop, u in zip(f.loops, uvs):
        loop[uv].uv = u
    return C.obj_from_bmesh(name, bm, material, smooth=False)


# ---------------------------------------------------------------- pictures

def gradient(w, h, top, bottom):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / (h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(a + (b - a) * t) for a, b in zip(top, bottom)))
    return im


def centred(d, w, y, text, size, fill):
    f = font(size)
    box = d.textbbox((0, 0), text, font=f)
    d.text(((w - (box[2] - box[0])) / 2 - box[0], y), text, font=f, fill=fill)


def billboard_pictures():
    os.makedirs(TMP, exist_ok=True)
    w, h = 1024, 448
    paths = []
    # 1: the game itself.
    im = gradient(w, h, (255, 94, 58), (196, 24, 64))
    d = ImageDraw.Draw(im)
    for k in range(9):
        x = 560 + k * 60
        d.polygon([(x, h), (x + 40, h), (x + 240, 0), (x + 200, 0)], fill=(255, 255, 255, 40) if k % 2 else (255, 140, 90))
    centred(d, w * 0.62, 90, "HIGHWAY", 118, (255, 255, 255))
    centred(d, w * 0.62, 210, "DASH", 150, (255, 230, 120))
    centred(d, w * 0.62, 372, "Drive fast. Stay sharp.", 40, (255, 255, 255))
    paths.append(im)
    # 2: a road-safety message.
    im = gradient(w, h, (18, 128, 76), (8, 86, 52))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([18, 18, w - 18, h - 18], 30, outline=(255, 255, 255), width=10)
    centred(d, w, 70, "KEEP YOUR", 104, (255, 255, 255))
    centred(d, w, 190, "DISTANCE", 128, (255, 255, 255))
    centred(d, w, 340, "Two seconds behind the car ahead", 40, (210, 255, 225))
    paths.append(im)
    # 3: the games collection.
    im = gradient(w, h, (40, 70, 200), (20, 20, 90))
    d = ImageDraw.Draw(im)
    for k, (x, y, r, c) in enumerate(((820, 120, 70, (255, 200, 60)), (900, 300, 50, (255, 90, 120)), (720, 330, 40, (90, 220, 255)))):
        d.ellipse([x - r, y - r, x + r, y + r], fill=c)
    centred(d, w * 0.66, 80, "AKA", 150, (255, 255, 255))
    centred(d, w * 0.66, 240, "GAMES", 110, (255, 220, 90))
    centred(d, w * 0.66, 372, "Play anywhere, offline", 40, (220, 230, 255))
    paths.append(im)
    files = []
    for k, im in enumerate(paths):
        p = os.path.join(TMP, f"billboard_{k}.png")
        im.save(p, optimize=True)
        files.append(p)
    return files


def sign_picture():
    """A green highway direction sign."""
    w, h = 768, 384
    im = Image.new("RGB", (w, h), (0, 110, 70))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([10, 10, w - 10, h - 10], 26, outline=(255, 255, 255), width=8)
    d.text((48, 50), "CITY", font=font(96), fill=(255, 255, 255))
    d.text((48, 200), "HILLS", font=font(96), fill=(255, 255, 255))
    d.text((520, 50), "12 km", font=font(72), fill=(255, 255, 255))
    d.text((520, 214), "38 km", font=font(72), fill=(255, 255, 255))
    p = os.path.join(TMP, "sign.png")
    im.save(p, optimize=True)
    return p


def limit_picture():
    w = 256
    im = Image.new("RGB", (w, w), (255, 255, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([4, 4, w - 4, w - 4], fill=(220, 30, 30))
    d.ellipse([34, 34, w - 34, w - 34], fill=(255, 255, 255))
    centred(d, w, 70, "120", 92, (20, 20, 20))
    p = os.path.join(TMP, "limit.png")
    im.save(p, optimize=True)
    return p


# ---------------------------------------------------------------- models

def turbine():
    C.reset()
    white = C.mat("TurbineWhite", (0.9, 0.91, 0.92), rough=0.4)
    grey = C.mat("TurbineGrey", (0.6, 0.62, 0.65), metal=0.3, rough=0.5)
    H = 52.0
    parts = [
        C.cylinder("Tower", (0, 0, H / 2), 1.5, H, white, axis="Z", segs=16, radius2=0.85),
        C.cylinder("Foot", (0, 0, 0.4), 2.4, 0.8, grey, axis="Z", segs=16),
        C.box("Nacelle", (0, 0.6, H + 0.9), (2.0, 6.0, 2.0), white, bevel=0.5),
    ]
    tower = C.join("Tower", parts)
    blades = [C.sphere("Hub", (0, 0, 0), 1.0, white, scale=(1, 1.4, 1), segs=12, rings=8)]
    for k in range(3):
        a = 2 * math.pi * k / 3
        b = C.loft(f"Blade{k}", [(0.6, 0, 0, 0.5, 0.18), (4.0, 0, 0, 1.2, 0.22), (14.0, 0, 0, 0.7, 0.12), (25.0, 0, 0, 0.2, 0.05)], white, n=8, subdiv=0)
        # loft runs along Y: lay the blade out radially in the X-Z plane, round the hub.
        b.data.transform(Matrix.Rotation(-math.pi / 2, 4, "X"))
        b.data.transform(Matrix.Rotation(a, 4, "Y"))
        blades.append(b)
    rotor = C.join("Rotor", blades)
    rotor.data.transform(Matrix.Translation((0, 0, 0)))
    rotor.location = (0, -2.9, H + 1.0)
    out("turbine", [tower, rotor])


def billboards():
    pics = billboard_pictures()
    for k, p in enumerate(pics):
        C.reset()
        steel = C.mat("BillSteel", (0.35, 0.37, 0.4), metal=0.8, rough=0.4)
        dark = C.mat("BillBack", (0.12, 0.13, 0.14), metal=0.5, rough=0.5)
        lamp = C.mat("BillLamp", (0.9, 0.9, 0.85), emit=(1.0, 0.95, 0.8), strength=2.0)
        pic = image_mat(f"BillPicture{k}", p, rough=0.45, emit=0.25)
        W, Hh, z = 9.0, 3.9, 6.4
        parts = [
            C.box("Frame", (0, 0.12, z), (W + 0.3, 0.2, Hh + 0.3), dark, bevel=0.04),
            panel("Picture", (0, -0.0, z), W, Hh, pic, facing=-1),
            C.box("Walk", (0, -0.5, z - Hh / 2 - 0.25), (W, 0.8, 0.06), steel),
        ]
        for x in (-W * 0.3, W * 0.3):
            parts.append(C.cylinder(f"Post{x}", (x, 0.3, z / 2), 0.28, z, steel, axis="Z", segs=12))
        for x in (-W * 0.36, 0, W * 0.36):
            parts.append(C.box(f"LampArm{x}", (x, -0.55, z + Hh / 2 + 0.25), (0.06, 1.0, 0.06), steel))
            parts.append(C.box(f"Lamp{x}", (x, -1.0, z + Hh / 2 + 0.2), (0.5, 0.2, 0.1), lamp))
        out(f"billboard_{k}", [C.join("Billboard", parts)])


def fence():
    C.reset()
    wood = C.mat("FenceWood", (0.42, 0.3, 0.19), rough=0.85)
    parts = []
    L = 20.0
    for k in range(9):
        y = -L / 2 + k * L / 8
        parts.append(C.box(f"Post{k}", (0, y, 0.6), (0.14, 0.14, 1.2), wood))
    for z in (0.5, 0.95):
        parts.append(C.box(f"Rail{z}", (0, 0, z), (0.06, L, 0.14), wood))
    out("fence", [C.join("Fence", parts)])


def hay():
    C.reset()
    straw = C.mat("Straw", (0.78, 0.62, 0.3), rough=0.95)
    end = C.mat("StrawEnd", (0.7, 0.55, 0.26), rough=1.0)
    parts = []
    for k, (x, y, rot) in enumerate(((0, 0, 0.2), (2.2, 0.6, 1.4), (0.9, 2.6, 0.7))):
        c = C.cylinder(f"Bale{k}", (0, 0, 0), 0.75, 1.3, straw, axis="X", segs=18)
        c.rotation_euler = (0, 0, rot)
        c.location = (x, y, 0.75)
        parts.append(c)
    out("hay", [C.join("Hay", parts)])


def barn():
    C.reset()
    red = C.mat("BarnRed", (0.55, 0.08, 0.06), rough=0.75)
    white = C.mat("BarnTrim", (0.92, 0.9, 0.86), rough=0.6)
    roof = C.mat("BarnRoof", (0.22, 0.23, 0.25), metal=0.5, rough=0.5)
    silo_m = C.mat("Silo", (0.7, 0.72, 0.74), metal=0.7, rough=0.35)
    W, L, Hw = 9.0, 14.0, 4.5
    bm = bmesh.new()
    prof = [(-W / 2, 0), (W / 2, 0), (W / 2, Hw), (W * 0.32, Hw + 2.0), (0, Hw + 3.4), (-W * 0.32, Hw + 2.0), (-W / 2, Hw)]
    front = [bm.verts.new((x, -L / 2, z)) for x, z in prof]
    back = [bm.verts.new((x, L / 2, z)) for x, z in prof]
    bm.faces.new(front[::-1])
    bm.faces.new(back)
    n = len(prof)
    for i in range(n):
        bm.faces.new((front[i], front[(i + 1) % n], back[(i + 1) % n], back[i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    body = C.obj_from_bmesh("Barn", bm, red, smooth=False)
    parts = [body]
    # The roof: four sloping sheets a little proud of the walls.
    for side in (-1, 1):
        for (x0, z0), (x1, z1) in (((W / 2 + 0.3, Hw - 0.2), (W * 0.32, Hw + 2.0)), ((W * 0.32, Hw + 2.0), (0, Hw + 3.45))):
            mx, mz = side * (x0 + x1) / 2, (z0 + z1) / 2
            ln = math.hypot(x1 - x0, z1 - z0)
            b = C.box(f"Roof{side}{x0}", (mx, 0, mz + 0.08), (ln + 0.1, L + 0.6, 0.12), roof)
            b.rotation_euler = (0, side * math.atan2(z1 - z0, x0 - x1), 0)
            parts.append(b)
    for y in (-L / 2 - 0.02, L / 2 + 0.02):
        parts.append(C.box(f"Door{y}", (0, y, 1.9), (3.6, 0.06, 3.8), red))
        for a in (0.73, -0.73):
            b = C.box(f"Brace{y}{a}", (0, y + (0.03 if y > 0 else -0.03), 1.9), (4.8, 0.05, 0.16), white)
            b.rotation_euler = (0, a, 0)
            parts.append(b)
        parts.append(C.box(f"DoorFrame{y}", (0, y, 3.85), (3.9, 0.07, 0.16), white))
        parts.append(C.box(f"Loft{y}", (0, y, Hw + 1.3), (1.3, 0.07, 1.2), white))
    parts.append(C.cylinder("Silo", (W / 2 + 3.0, 3.0, 5.5), 2.0, 11.0, silo_m, axis="Z", segs=20))
    parts.append(C.sphere("SiloTop", (W / 2 + 3.0, 3.0, 11.0), 2.0, silo_m, scale=(1, 1, 0.6), segs=20, rings=8))
    out("barn", [C.join("Barn", parts)])


def signs():
    os.makedirs(TMP, exist_ok=True)
    C.reset()
    steel = C.mat("SignSteel", (0.55, 0.57, 0.6), metal=0.8, rough=0.35)
    face = image_mat("SignFace", sign_picture(), rough=0.35, emit=0.08)
    W, Hh, z = 4.6, 2.3, 4.0
    parts = [
        C.box("Back", (0, 0.06, z), (W + 0.1, 0.08, Hh + 0.1), steel),
        panel("Face", (0, -0.0, z), W, Hh, face, facing=-1),
    ]
    for x in (-W * 0.35, W * 0.35):
        parts.append(C.cylinder(f"Post{x}", (x, 0.2, z / 2), 0.1, z + Hh / 2, steel, axis="Z", segs=10))
    out("roadsign", [C.join("Sign", parts)])
    C.reset()
    steel = C.mat("SignSteel", (0.55, 0.57, 0.6), metal=0.8, rough=0.35)
    disc = image_mat("LimitFace", limit_picture(), rough=0.35, emit=0.08)
    parts = [
        C.cylinder("Post", (0, 0.05, 1.3), 0.05, 2.6, steel, axis="Z", segs=8),
        C.cylinder("Back", (0, 0.03, 2.5), 0.42, 0.03, steel, axis="Y", segs=24),
        panel("Face", (0, 0.0, 2.5), 0.8, 0.8, disc, facing=-1),
    ]
    out("limit", [C.join("Limit", parts)])


def lamps():
    """A modern highway light: a slim tapered mast and an LED head reaching over the road (towards -X)."""
    C.reset()
    grey = C.mat("MastGrey", (0.5, 0.52, 0.55), metal=0.8, rough=0.35)
    glow = C.mat("LampGlow", (1, 0.97, 0.9), emit=(1.0, 0.95, 0.85), strength=10.0)
    parts = [
        C.cylinder("Base", (0, 0, 0.3), 0.2, 0.6, grey, axis="Z", segs=12),
        C.cylinder("Mast", (0, 0, 5.0), 0.12, 10.0, grey, axis="Z", segs=12, radius2=0.07),
        C.smooth_tube("Arm", [(0, 0, 9.8), (-0.3, 0, 10.2), (-1.8, 0, 10.35)], 0.06, grey, segs=8),
        C.box("Head", (-2.1, 0, 10.32), (0.9, 0.3, 0.1), grey, bevel=0.03),
        C.box("Led", (-2.1, 0, 10.26), (0.8, 0.24, 0.02), glow),
    ]
    out("hlamp", [C.join("HLamp", parts)])


GROUPS = dict(turbine=turbine, billboards=billboards, fence=fence, hay=hay, barn=barn, signs=signs, lamps=lamps)


def main():
    for name in sys.argv[1:] or GROUPS:
        GROUPS[name]()


if __name__ == "__main__":
    main()
