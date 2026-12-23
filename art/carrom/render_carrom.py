"""Draws all of Carrom's artwork from scratch: boards, coins, strikers and the home banner.

Everything is computed here (wood grain from noise, turned discs from height profiles lit by one
lamp), so there is nothing to license. Needs numpy and Pillow. From the repository's root:

    python3 art/carrom/render_carrom.py              (everything)
    python3 art/carrom/render_carrom.py rose shapla  (only the designs with these names)

writes app/src/main/res/drawable-nodpi/carrom_*.webp and banner_carrom.webp.

The measurements match CarromBoard in CarromPhysics.kt: change them together.
"""
import math
import os
import sys
import numpy as np
from PIL import Image, ImageFilter

OUT = os.path.join(os.path.dirname(__file__), "../../app/src/main/res/drawable-nodpi")

SIZE, FRAME, COIN_R, STRIKER_R = 740.0, 46.0, 21.5, 28.0
POCKET_R, POCKET_IN, BASE, REACH, CENTRE_R = 33.0, 31.0, 119.0, 206.0, 111.0
C = SIZE / 2
FULL = SIZE + 2 * FRAME


def rgb(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)])


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def noise(shape, cells, rng):
    """Smooth value noise with cells[0] by cells[1] cells."""
    h, w = shape
    g = rng.random((cells[0] + 2, cells[1] + 2))
    y = np.linspace(0, cells[0], h, endpoint=False)
    x = np.linspace(0, cells[1], w, endpoint=False)
    yi, xi = y.astype(int), x.astype(int)
    fy, fx = (y - yi)[:, None], (x - xi)[None, :]
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    a, b = g[yi][:, xi], g[yi][:, xi + 1]
    c, d = g[yi + 1][:, xi], g[yi + 1][:, xi + 1]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def wood(shape, light, dark, rng, rings=9.0, contrast=1.0, planks=0):
    """Grain running left to right."""
    h, w = shape
    y = np.linspace(0, 1, h)[:, None]
    warp = noise(shape, (5, 2), rng) * 0.5 + noise(shape, (14, 4), rng) * 0.14
    figure = 0.5 + 0.5 * np.sin((y * 1.3 + warp) * rings * 2 * math.pi)
    fine = noise(shape, (h // 3, 9), rng) * 0.6 + noise(shape, (h // 2, 26), rng) * 0.4
    pores = smooth(0.80, 0.95, noise(shape, (h // 2, 60), rng))
    cloud = noise(shape, (3, 3), rng)
    t = np.clip((0.42 * figure + 0.38 * fine + 0.30 * cloud - 0.12) * contrast, 0, 1)
    out = light * (1 - t[..., None]) + dark * t[..., None]
    out *= (1 - 0.10 * pores * contrast)[..., None]
    if planks:
        row = np.minimum((y * planks).astype(int), planks - 1)
        shade = rng.uniform(-0.035, 0.035, planks)[row]
        out *= 1 + shade[..., None]
        edge = np.abs((y * planks) % 1 - 0) * h / planks
        out *= (1 - 0.16 * np.exp(-(edge / 1.4) ** 2))[..., None]
    return out


def over(img, colour, alpha):
    return img * (1 - alpha[..., None]) + colour * alpha[..., None]


def box(x, y, cx, cy, hx, hy, r):
    """Signed distance to a rounded box."""
    qx, qy = np.abs(x - cx) - hx + r, np.abs(y - cy) - hy + r
    return np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r


BOARDS = {
    "classic": dict(light="#f1c795", dark="#d79c5f", frame_l="#8a4b22", frame_d="#4a2410", line="#3a2013", dot="#c8462a", ring="#7d1f16", metal="#d9a441", star="#c8462a", rings=7, contrast=0.8),
    "walnut": dict(light="#8d5f3e", dark="#5b3721", frame_l="#3a2418", frame_d="#1c110b", line="#f0cf98", dot="#d9a441", ring="#f0cf98", metal="#b9bec7", star="#d9a441", rings=8, contrast=0.95),
    "royal": dict(light="#efd3a4", dark="#d3a566", frame_l="#7c1530", frame_d="#3a0716", line="#571226", dot="#8e1836", ring="#d6a53e", metal="#f0c659", star="#d6a53e", rings=6, contrast=0.65),
    "ocean": dict(light="#cfe3e2", dark="#9cc3c6", frame_l="#17506b", frame_d="#0a2738", line="#14455c", dot="#e2894a", ring="#14455c", metal="#e9edf2", star="#e2894a", rings=7, contrast=0.75),
    "alpona": dict(light="#f7e8cc", dark="#e6cb9f", frame_l="#b3261f", frame_d="#6b0f10", line="#a01c1c", dot="#d8342b", ring="#a01c1c", metal="#f2c24f", star="#c4261f", rings=5, contrast=0.55, centre="lotus", studs="#fff3dc"),
    "emerald": dict(light="#cfe3bd", dark="#9dc48f", frame_l="#1f5c38", frame_d="#0b2b19", line="#184a2b", dot="#d79a2b", ring="#184a2b", metal="#e8bf55", star="#1f7a43", rings=7, contrast=0.7, centre="leaves", studs="#e8bf55"),
    "midnight": dict(light="#7488bf", dark="#50659f", frame_l="#1d2550", frame_d="#0a0e26", line="#eef2ff", dot="#f0c659", ring="#eef2ff", metal="#cfd6e6", star="#f0c659", rings=7, contrast=0.7, centre="compass", studs="#cfd6e6"),
    "rose": dict(light="#f8dcd8", dark="#e6b3b1", frame_l="#9a4263", frame_d="#4f1a31", line="#7a2748", dot="#b23a63", ring="#7a2748", metal="#f3cfa6", star="#b23a63", rings=6, contrast=0.6, centre="sun", studs="#f3cfa6"),
}


def board(name, spec, px=1080, ss=2):
    n = px * ss
    rng = np.random.default_rng(abs(hash_name(name)))
    k = FULL / n
    a = (np.arange(n) + 0.5) * k - FRAME
    x, y = np.meshgrid(a, a)
    aa = 0.8 * k * ss / 2

    # The playing surface.
    img = wood((n, n), rgb(spec["light"]), rgb(spec["dark"]), rng, spec["rings"], spec["contrast"], planks=6)
    r = np.hypot(x - C, y - C)
    img *= (1.05 - 0.17 * (r / C) ** 2)[..., None]
    line, dot, ring, star = (rgb(spec[c]) for c in ("line", "dot", "ring", "star"))

    def stroke(d, width, colour, alpha=0.92):
        nonlocal img
        img = over(img, colour, alpha * (1 - smooth(width / 2 - aa, width / 2 + aa, np.abs(d))))

    def fill(d, colour, alpha=0.95):
        nonlocal img
        img = over(img, colour, alpha * (1 - smooth(-aa, aa, d)))

    # Base lines: two lines with a circle at each end, on all four sides.
    for q in range(4):
        u, v = [(x - C, y - C), (y - C, -(x - C)), (-(x - C), -(y - C)), (-(y - C), x - C)][q]
        off = C - BASE
        inside = np.where(np.abs(u) < REACH, 0, 1e3)
        stroke(v - off - COIN_R + inside, 4.2, line)
        stroke(v - off + COIN_R + inside, 1.8, line)
        for s in (-1, 1):
            d = np.hypot(u - s * REACH, v - off)
            fill(d - COIN_R, rgb(spec["light"]) * 0.97)
            fill(d - COIN_R * 0.74, dot)
            stroke(d - COIN_R, 2.6, line)
            stroke(d - COIN_R * 0.74, 1.2, line, 0.6)

    # Diagonal arrows towards the pockets.
    for sx in (-1, 1):
        for sy in (-1, 1):
            along = ((x - C) * sx + (y - C) * sy) / math.sqrt(2)
            across = ((x - C) * sx - (y - C) * sy) / math.sqrt(2)
            a0, a1 = 172, (C - POCKET_IN) * math.sqrt(2) - 62
            stroke(across + np.where((along > a0) & (along < a1), 0, 1e3), 2.0, line)
            # A small head at the outer end and a curl at the inner one.
            head = np.abs(across) - (a1 + 13 - along) * 0.42
            fill(np.maximum(head, a1 - 7 - along), line)
            arc = np.hypot(along - (a0 + 26), across)
            stroke(arc - 26 + np.where(along < a0 + 30, 0, 1e3), 2.0, line)
            fill(np.hypot(along - (a0 + 26), across) - 4.0, dot)

    # The middle: two circles, an eight-pointed star and the Queen's place.
    stroke(r - CENTRE_R, 3.6, ring)
    stroke(r - CENTRE_R + 7, 1.4, line)
    th = np.arctan2(y - C, x - C)
    middle = spec.get("centre", "star")
    # The patterns are laid out for a circle of 98 and stretched to fit.
    kept = x, y, r
    grow = CENTRE_R / 98
    x, y, r = C + (x - C) / grow, C + (y - C) / grow, r / grow
    if middle == "lotus":
        # Three rings of rounded petals, the way they are painted on floors for festivals.
        for n_, inner_, outer_, colour, a_ in ((16, 60, 86, star, 0.30), (12, 40, 68, line, 0.26), (8, 24, 50, star, 0.55)):
            d = (r - (inner_ + (outer_ - inner_) * np.sqrt(np.abs(np.cos(th * n_ / 2))))) * 0.8
            fill(d, colour, a_)
            stroke(d, 1.5, colour, 0.85)
        for i in range(16):
            a_ = (i + 0.5) * math.pi / 8
            fill(np.hypot(x - C - 82 * math.cos(a_), y - C - 82 * math.sin(a_)) - 2.6, dot)
    elif middle == "leaves":
        for i in range(8):
            a_ = i * math.pi / 4 + math.pi / 8
            u, v = (x - C) * math.cos(a_) + (y - C) * math.sin(a_), -(x - C) * math.sin(a_) + (y - C) * math.cos(a_)
            leaf = np.abs(v) - 13 * np.sqrt(np.clip(1 - ((u - 54) / 31) ** 2, 0, 1))
            leaf = np.where(np.abs(u - 54) < 31, leaf, 1e3)
            fill(leaf, star, 0.42)
            stroke(leaf, 1.4, line, 0.85)
            stroke(np.where(np.abs(u - 52) < 26, v, 1e3), 1.2, line, 0.8)
    elif middle == "compass":
        for turn_, outer_, colour in ((math.pi / 4, 66, line), (0, 88, star)):
            for i in range(4):
                a_ = i * math.pi / 2 + turn_
                u, v = (x - C) * math.cos(a_) + (y - C) * math.sin(a_), -(x - C) * math.sin(a_) + (y - C) * math.cos(a_)
                ray = np.where(u > 0, np.abs(v) - (outer_ - u) * 0.24, 1e3)
                fill(np.maximum(ray, -v), colour, 0.75)
                fill(np.maximum(ray, v), colour * 0.55, 0.75)
    elif middle == "sun":
        for i in range(24):
            a_ = i * math.pi / 12
            u, v = (x - C) * math.cos(a_) + (y - C) * math.sin(a_), -(x - C) * math.sin(a_) + (y - C) * math.cos(a_)
            outer_ = 86 if i % 2 == 0 else 66
            fill(np.where(u > 34, np.abs(v) - (outer_ - u) * 0.12, 1e3), star if i % 2 == 0 else line, 0.6)
        stroke(r - 32, 2.0, line)
    for k8, (outer, inner, colour) in enumerate(((84, 34, star), (62, 27, line)) if middle == "star" else ()):
        f = np.abs(((th / (math.pi / 4) + (0.5 if k8 else 0)) % 1) - 0.5) * 2
        edge = inner + (outer - inner) * (f ** 1.7)
        fill((r - edge) * 0.7, colour, 0.30 if k8 == 0 else 0.22)
        stroke((r - edge) * 0.7, 1.3, colour, 0.8)
    x, y, r = kept
    fill(r - COIN_R - 1, dot, 0.9)
    stroke(r - COIN_R - 1, 2.2, line)

    # A thin varnish glow from the lamp, top left.
    glow = np.exp(-(((x - 200) / 420) ** 2 + ((y - 150) / 330) ** 2))
    img = img + 0.055 * glow[..., None]

    # The cushions' shadow on the surface.
    inner = -np.maximum(np.abs(x - C) - C, np.abs(y - C) - C)
    img *= (1 - 0.42 * np.exp(-np.clip(inner, 0, None) / 9))[..., None]
    img *= (1 - 0.28 * np.exp(-np.clip(y, 0, None) / 13) * (inner > 0))[..., None]

    # Pockets: a dark well with a net's faint weave and a metal rim.
    for px_, py_ in ((POCKET_IN, POCKET_IN), (SIZE - POCKET_IN, POCKET_IN), (POCKET_IN, SIZE - POCKET_IN), (SIZE - POCKET_IN, SIZE - POCKET_IN)):
        d = np.hypot(x - px_, y - py_)
        img *= (1 - 0.35 * np.exp(-np.clip(d - POCKET_R, 0, None) / 6))[..., None]
        net = 0.5 + 0.5 * np.maximum(np.sin((x + y) * 0.55), np.sin((x - y) * 0.55))
        well = rgb("#0b0908") + (0.05 * smooth(0.86, 1, net) * smooth(0, POCKET_R, d))[..., None]
        well = well + (0.07 * smooth(POCKET_R - 9, POCKET_R, d) * smooth(-10, 25, y - py_))[..., None]
        img = np.where((d < POCKET_R)[..., None], well, img)
        img = over(img, rgb("#1a120d"), 0.9 * (1 - smooth(1.6 - aa, 1.6 + aa, np.abs(d - POCKET_R))))

    # The frame: four mitred planks, bevelled, with metal corners.
    fl, fd = rgb(spec["frame_l"]), rgb(spec["frame_d"])
    hor = wood((n, n), fl, fd, rng, 26, 1.05)
    ver = np.transpose(wood((n, n), fl, fd, rng, 26, 1.05), (1, 0, 2))
    side = np.abs(x - C) > np.abs(y - C)
    fr = np.where(side[..., None], ver, hor)
    out = -inner  # distance outwards from the playing surface
    t = np.clip(out / FRAME, 0, 1)
    # Which way the frame's face leans decides how much lamp it catches.
    lamp = np.where(side, np.where(x < C, 1.0, -1.0), np.where(y < C, 1.0, -1.0))
    slope = -(smooth(0, 0.16, t) - 1) * -1 + smooth(0.82, 1.0, t)
    fr = fr * (1.12 + 0.34 * lamp * slope)[..., None]
    fr += (0.10 * np.exp(-((t - 0.45) / 0.18) ** 2))[..., None]
    mitre = np.abs(np.abs(x - C) - np.abs(y - C)) / math.sqrt(2)
    fr *= (1 - 0.35 * np.exp(-(mitre / 1.0) ** 2))[..., None]
    # Gold inlay.
    metal = rgb(spec["metal"])
    fr = over(fr, metal * (0.95 + 0.25 * lamp[..., None]), 0.85 * (1 - smooth(0.9 - aa, 0.9 + aa, np.abs(out - 13))))
    if "studs" in spec:
        # A row of small diamonds set into each plank.
        along = np.where(side, y - C, x - C)
        step = 46.0
        d = np.abs((along / step + 0.5) % 1 - 0.5) * step * 0.62 + np.abs(out - 27)
        d = np.where(np.abs(along) < step * 7.5, d, 1e3)
        fr = over(fr, rgb(spec["studs"]) * (0.92 + 0.12 * lamp[..., None]), 0.95 * (1 - smooth(5.5 - aa, 5.5 + aa, d)))
    img = np.where((out > 0)[..., None], fr, img)
    img = over(img, rgb("#1a0d06"), 0.85 * (1 - smooth(0.9 - aa, 0.9 + aa, np.abs(out))))

    # Corner plates, L-shaped, following the rounded outside.
    for sx in (-1, 1):
        for sy in (-1, 1):
            u, v = (x - C) * sx, (y - C) * sy
            arm = 78
            plate = np.maximum.reduce([19 - out, C + FRAME - arm - np.maximum(u, v) + 0 * u, C - 40 - np.minimum(u, v)])
            plate = np.maximum(19 - out, np.maximum(C + FRAME - arm - u, C + FRAME - arm - v))
            m = 1 - smooth(-aa, aa, plate)
            sheen = 0.72 + 0.4 * np.abs(np.sin((x * 0.9 + y) * 0.017 + 0.6)) + 0.18 * np.exp(-((plate + 3) / 2.2) ** 2)
            img = over(img, np.clip(metal * sheen[..., None], 0, 1), m)
            screw = np.hypot(u - (C + FRAME / 2 + 9), v - (C + FRAME / 2 + 9))
            img = over(img, metal * 0.45, 0.9 * (1 - smooth(4 - aa, 4 + aa, screw)))
            img = over(img, metal * 1.05, 0.9 * (1 - smooth(2.7 - aa, 2.7 + aa, np.hypot(u - (C + FRAME / 2 + 9) + 0.5 * sx, v - (C + FRAME / 2 + 9) + 0.5 * sy))))

    body = box(x, y, C, C, C + FRAME - 1, C + FRAME - 1, 30)
    img *= (1 - 0.45 * np.exp(-np.clip(-body, 0, None) / 2.4))[..., None]
    alpha = 1 - smooth(-aa, aa, body)
    return down(img, alpha, px)


def hash_name(s):
    return sum((i + 1) * 131 * ord(ch) for i, ch in enumerate(s))


def down(img, alpha, px):
    a = np.dstack([np.clip(img, 0, 1), np.clip(alpha, 0, 1)])
    f = a.shape[0] // px
    a[..., :3] *= a[..., 3:]
    a = a.reshape(px, f, a.shape[1] // f, f, 4).mean((1, 3))
    a[..., :3] = np.where(a[..., 3:] > 0, a[..., :3] / np.maximum(a[..., 3:], 1e-6), 0)
    return Image.fromarray((a * 255 + 0.5).astype(np.uint8), "RGBA")


def disc(profile, paint, px, ss=4, gloss=0.55, shine=38, lift=1.0):
    """A turned disc of radius 1: [profile] gives the height at each radius, [paint] the colour of each point."""
    n = px * ss
    a = ((np.arange(n) + 0.5) / n * 2 - 1) * 1.02
    x, y = np.meshgrid(a, a)
    r = np.hypot(x, y)
    th = np.arctan2(y, x)
    e = 0.004
    slope = (profile(r + e) - profile(np.maximum(r - e, 0))) / (2 * e) * lift
    nx, ny = -slope * np.cos(th), -slope * np.sin(th)
    nz = np.ones_like(nx)
    ln = np.sqrt(nx * nx + ny * ny + 1)
    nx, ny, nz = nx / ln, ny / ln, nz / ln
    L = np.array([-0.48, -0.62, 0.72]); L = L / np.linalg.norm(L)
    H = L + np.array([0, 0, 1.0]); H = H / np.linalg.norm(H)
    diff = np.clip(nx * L[0] + ny * L[1] + nz * L[2], 0, 1)
    spec = np.clip(nx * H[0] + ny * H[1] + nz * H[2], 0, 1) ** shine
    base = paint(x, y, r, th)
    img = base * (0.40 + 0.86 * diff)[..., None] + gloss * spec[..., None]
    img = img + (0.10 * np.clip(-ny - nx, 0, 1) * smooth(0.8, 1, r))[..., None]
    aa = 1.6 / n * 2
    return down(img, 1 - smooth(1 - aa, 1 + aa, r), px)


def coin_profile(r):
    """A rounded rim, a groove, a raised ring and a dished middle, like a turned wooden coin."""
    h = 0.17 * np.sqrt(np.clip(1 - (np.clip((r - 0.80) / 0.20, 0, 1)) ** 2, 0, 1))
    h -= 0.060 * np.exp(-((r - 0.70) / 0.045) ** 2)
    h += 0.030 * np.exp(-((r - 0.52) / 0.055) ** 2)
    h -= 0.045 * np.exp(-((r - 0.36) / 0.045) ** 2)
    h -= 0.030 * (1 - smooth(0.0, 0.30, r))
    return h


def striker_profile(r):
    h = 0.16 * np.sqrt(np.clip(1 - (np.clip((r - 0.86) / 0.14, 0, 1)) ** 2, 0, 1))
    h -= 0.035 * np.exp(-((r - 0.80) / 0.03) ** 2)
    h -= 0.018 * (1 - smooth(0.70, 0.78, r))
    return h


def coin_paint(colour, dark, seed, grain=0.10, accent=None, motif=None, mark=None):
    rng = np.random.default_rng(seed)

    def paint(x, y, r, th):
        g = noise(x.shape, (46, 7), rng) - 0.5
        base = rgb(colour) * (1 + grain * 1.6 * g[..., None])
        base = over(base, rgb(dark), 0.55 * np.exp(-((r - 0.70) / 0.035) ** 2) + 0.45 * np.exp(-((r - 0.36) / 0.032) ** 2))
        if accent:
            base = over(base, rgb(accent), 0.95 * (1 - smooth(0.045, 0.065, np.abs(r - 0.53))))
        motif_colour = rgb(mark or accent or dark)
        if motif == "flower":
            base = over(base, motif_colour, 0.9 * smooth(-0.012, 0.012, petals(r, th, 6, 0.12, 0.31)))
            base = over(base, rgb(colour), 1 - smooth(0.06, 0.08, r))
        elif motif == "star":
            f = np.abs((((th + math.pi / 2) / (2 * math.pi / 5)) % 1) - 0.5) * 2
            base = over(base, motif_colour, 0.9 * smooth(-0.012, 0.012, 0.13 + 0.19 * f - r))
        elif motif == "beads":
            u = (th / (2 * math.pi) * 14) % 1 - 0.5
            base = over(base, motif_colour, 0.9 * (1 - smooth(0.050, 0.070, np.hypot(u * 2 * math.pi / 14 * 0.53, r - 0.53))))
            base = over(base, motif_colour, 0.9 * (1 - smooth(0.13, 0.15, r)))
        elif motif == "marble":
            v = noise(x.shape, (4, 4), rng) + 0.5 * noise(x.shape, (11, 11), rng) + 0.25 * noise(x.shape, (26, 26), rng)
            for level, width, a in ((0.80, 0.030, 0.75), (1.00, 0.018, 0.6)):
                base = over(base, motif_colour, a * np.exp(-((v - level) / width) ** 2))
        return base
    return paint


COINS = {
    "classic": dict(white=("#f3dfbd", "#8d6a3e", None), black=("#35302f", "#0b0a0a", None), queen=("#d5232b", "#6b0b10", None)),
    "royal": dict(white=("#fbf6ea", "#b58a2c", "#d8a93a"), black=("#1f2740", "#06080f", "#d8a93a"), queen=("#c0163e", "#4e0418", "#f3c64e")),
    "candy": dict(white=("#ffb52e", "#a35c00", "#fff0c4"), black=("#6a3fd0", "#2a1170", "#d9c8ff"), queen=("#ff3d5e", "#8d0b25", "#ffd6dd")),
    "mint": dict(white=("#eafaf4", "#4f9f8a", "#58c9aa"), black=("#17595c", "#04282b", "#58c9aa"), queen=("#ff6a3d", "#8f2908", "#ffe1d2")),
    "lemon": dict(motif="beads", white=("#ffe25a", "#a87f00", "#fffbe0"), black=("#1f6b3a", "#06270f", "#bdf0c4"), queen=("#e02b2b", "#6d0808", "#ffe25a")),
    "sky": dict(motif="star", white=("#d9f1ff", "#5c93b8", "#2f86c4"), black=("#1b3a78", "#060f2b", "#9fd4ff"), queen=("#f0413c", "#7c0d10", "#ffe9d6")),
    "rose": dict(motif="flower", white=("#ffdbe3", "#b8627c", "#e0668a"), black=("#542458", "#1d0722", "#e9a8d8"), queen=("#e3122c", "#66000f", "#ffd9a0")),
    "stone": dict(motif="marble", white=("#f5f5f1", "#8b8f94", "#a3a8ae"), black=("#2c3036", "#08090b", "#8f98a3"), queen=("#bf1f2a", "#52060c", "#f2b8a8")),
}


def petals(r, th, n, inner, outer, sharp=1.0, phase=0.0):
    """How far inside a ring of n petals a point is (positive is inside)."""
    f = np.abs(np.cos(th * n / 2 + phase)) ** sharp
    return np.minimum((inner + (outer - inner) * f) - r, r - 0.0)


def ink(img, mask, colour, a=1.0, w=0.012):
    return over(img, rgb(colour), a * smooth(-w, w, mask))


def striker_ivory(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#f7efe0")
    b = ink(b, 0.018 - np.abs(r - 0.68), "#b4282d")
    b = ink(b, petals(r, th, 8, 0.24, 0.60), "#b4282d")
    b = ink(b, petals(r, th, 8, 0.18, 0.52), "#f7efe0")
    b = ink(b, petals(r, th, 8, 0.10, 0.40), "#b4282d")
    return ink(b, 0.10 - r, "#f0c659")


def striker_flame(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#2a1210")
    s = (th / (2 * math.pi) * 7 + r * 1.1) % 1
    b = ink(b, np.minimum(0.70 - r, (0.33 - np.abs(s - 0.5)) * r), "#ff7a1a")
    b = ink(b, np.minimum(0.62 - r, (0.18 - np.abs(s - 0.5)) * r), "#ffd24a")
    b = ink(b, 0.17 - r, "#2a1210")
    return ink(b, 0.10 - r, "#ffd24a")


def striker_ocean(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#0f4e86")
    for k in range(5):
        yy = (k - 2) * 0.26 + 0.05 * np.sin(x * 9 + k)
        b = ink(b, np.minimum(0.70 - r, 0.045 - np.abs(y - yy)), "#7fd6f2" if k % 2 else "#e9fbff")
    return ink(b, 0.02 - np.abs(r - 0.70), "#e9fbff")


def striker_leaf(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#e9f5df")
    for k in range(6):
        a = k * math.pi / 3
        u, v = x * math.cos(a) + y * math.sin(a), -x * math.sin(a) + y * math.cos(a)
        leaf = 0.13 * np.sqrt(np.clip(1 - ((u - 0.40) / 0.27) ** 2, 0, 1)) - np.abs(v)
        b = ink(b, np.where(np.abs(u - 0.40) < 0.27, leaf, -1), "#2f8f4e")
        b = ink(b, np.where(np.abs(u - 0.40) < 0.24, 0.010 - np.abs(v), -1), "#e9f5df")
    b = ink(b, 0.02 - np.abs(r - 0.71), "#2f8f4e")
    return ink(b, 0.10 - r, "#f4b740")


def striker_star(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#23205a")
    def star(R, q, phase):
        f = np.abs((((th + phase) / (2 * math.pi / 5)) % 1) - 0.5) * 2
        return (q + (R - q) * f) - r
    b = ink(b, star(0.70, 0.27, math.pi / 2), "#ffcf3f")
    b = ink(b, star(0.50, 0.19, math.pi / 2), "#ff9d1c")
    return ink(b, 0.02 - np.abs(r - 0.74), "#8f8bff")


def striker_mandala(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#0c0b12")
    g = "#f0c659"
    b = ink(b, 0.016 - np.abs(r - 0.71), g)
    b = ink(b, 0.030 - np.abs(petals(r, th, 12, 0.46, 0.67)), g)
    b = ink(b, 0.026 - np.abs(petals(r, th, 12, 0.30, 0.50, 1, math.pi / 2)), "#e0486a")
    b = ink(b, petals(r, th, 6, 0.12, 0.30), g)
    return ink(b, 0.08 - r, "#e0486a")


def striker_shapla(x, y, r, th):
    """A water lily seen from above."""
    b = np.ones(x.shape + (3,)) * rgb("#0f6e6a")
    b = ink(b, 0.018 - np.abs(r - 0.72), "#f6d56a")
    for n, inner, outer, phase, colour in ((8, 0.30, 0.67, 0, "#f29bc0"), (8, 0.26, 0.60, 0, "#fdeef5"), (8, 0.20, 0.47, math.pi / 2, "#f29bc0"), (8, 0.17, 0.41, math.pi / 2, "#ffffff")):
        b = ink(b, petals(r, th, n, inner, outer, 1.3, phase), colour)
    b = ink(b, 0.15 - r, "#f2a516")
    return ink(b, 0.09 - r, "#ffd84d")


def striker_rickshaw(x, y, r, th):
    """Bright rings of scallops, in the colours of painted rickshaws."""
    b = np.ones(x.shape + (3,)) * rgb("#0b8f5a")
    for n, inner, outer, phase, colour in ((16, 0.62, 0.74, 0, "#ffd21f"), (16, 0.54, 0.66, math.pi / 2, "#e5195f"), (12, 0.42, 0.54, 0, "#ffffff"), (12, 0.36, 0.48, math.pi / 2, "#1766c9"), (8, 0.22, 0.36, 0, "#ff7a1a")):
        b = ink(b, petals(r, th, n, inner, outer, 0.8, phase), colour)
    b = ink(b, 0.17 - r, "#ffd21f")
    return ink(b, 0.09 - r, "#e5195f")


def striker_tiger(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#f5922a")
    b = over(b, rgb("#fff0d0"), 0.75 * (1 - smooth(0.10, 0.45, r)))
    for side in (-1, 1):
        for k in range(5):
            yy = (k - 2) * 0.27 + 0.10 * np.abs(x) + 0.03 * np.sin(x * 11 + k)
            reach = np.clip((side * x - 0.14 - 0.05 * (k % 2)) / 0.5, 0, 1)
            b = ink(b, np.where(side * x > 0.14 + 0.05 * (k % 2), np.minimum(0.72 - r, 0.075 * np.sqrt(reach) - np.abs(y - yy)), -1), "#1d1210")
    return ink(b, 0.018 - np.abs(r - 0.73), "#1d1210")


def striker_wheel(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#6e1420")
    g = "#f3c95b"
    b = ink(b, 0.030 - np.abs(r - 0.68), g)
    b = ink(b, 0.012 - np.abs(r - 0.58), g)
    u = ((th / (2 * math.pi) * 16) % 1 - 0.5) * 2 * math.pi / 16 * r
    b = ink(b, np.where((r > 0.18) & (r < 0.66), 0.014 + 0.016 * np.sin(np.clip((r - 0.18) / 0.40, 0, 1) * math.pi) - np.abs(u), -1), g)
    b = ink(b, 0.20 - r, g)
    return ink(b, 0.11 - r, "#6e1420")


def striker_snow(x, y, r, th):
    b = np.ones(x.shape + (3,)) * rgb("#dff3ff")
    c = "#1f7fc0"
    a = ((th + math.pi / 6) % (math.pi / 3)) - math.pi / 6
    u, v = r * np.cos(a), np.abs(r * np.sin(a))
    b = ink(b, np.where(u < 0.66, 0.024 - v, -1), c)
    for start, length in ((0.24, 0.15), (0.40, 0.17)):
        p, q = u - start, v
        along, across = (p + q * math.sqrt(3)) / 2, np.abs(p * math.sqrt(3) - q) / 2
        b = ink(b, np.where((along > 0) & (along < length), 0.019 - across, -1), c)
    b = ink(b, 0.07 - r, c)
    return ink(b, 0.018 - np.abs(r - 0.73), c)


def striker_galaxy(x, y, r, th):
    rng = np.random.default_rng(5)
    b = np.ones(x.shape + (3,)) * rgb("#140f33")
    arm = 0.5 + 0.5 * np.cos(2 * th - 9.5 * np.sqrt(r))
    dust = 0.65 + 0.7 * (noise(x.shape, (14, 14), rng) - 0.3)
    fade = 1 - smooth(0.45, 0.74, r)
    b = over(b, rgb("#7b4dff"), np.clip(arm ** 1.5 * fade * dust, 0, 1) * 0.9)
    b = over(b, rgb("#ff8ad8"), np.clip(arm ** 5 * fade * dust, 0, 1) * 0.8)
    b = over(b, rgb("#fff3d0"), np.exp(-(r / 0.13) ** 2))
    for _ in range(46):
        q, w = 0.74 * math.sqrt(rng.random()), rng.random() * 2 * math.pi
        b = ink(b, rng.uniform(0.007, 0.017) - np.hypot(x - q * math.cos(w), y - q * math.sin(w)), "#ffffff", 0.9)
    return ink(b, 0.014 - np.abs(r - 0.76), "#9a86ff")


STRIKERS = dict(shapla=striker_shapla, rickshaw=striker_rickshaw, tiger=striker_tiger, wheel=striker_wheel, snow=striker_snow, galaxy=striker_galaxy, ivory=striker_ivory, flame=striker_flame, ocean=striker_ocean, leaf=striker_leaf, star=striker_star, mandala=striker_mandala)


def save(img, name, quality=90):
    path = os.path.join(OUT, name + ".webp")
    img.save(path, "WEBP", quality=quality, alpha_quality=95, method=6)
    print(name, img.size, os.path.getsize(path) // 1024, "KB")


def shadowed(canvas, piece, cx, cy, size, angle=0, squash=1.0):
    p = piece.resize((int(size), int(size * squash)), Image.LANCZOS)
    if angle:
        p = p.rotate(angle, Image.BICUBIC, expand=True)
    sh = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    m = Image.new("RGBA", p.size, (10, 4, 0, 255)); m.putalpha(p.getchannel("A").point(lambda v: int(v * 0.6)))
    x, y = int(cx - p.width / 2), int(cy - p.height / 2)
    sh.alpha_composite(m, (max(0, x + int(size * 0.07)), max(0, y + int(size * 0.13)))) if x > -1 and y > -1 else None
    canvas.alpha_composite(sh.filter(ImageFilter.GaussianBlur(size * 0.05)))
    if x > -1 and y > -1:
        canvas.alpha_composite(p, (x, y))


def banner(boards, coins, strikers):
    """The home screen's banner: a close look at the middle of the board, darker on the title's side."""
    w, h = 1110, 548
    img = boards["classic"].resize((1700, 1700), Image.LANCZOS)
    k = 1700 / FULL
    img = img.rotate(-9, Image.BICUBIC, center=(850, 850)).crop((250, 560, 250 + w, 560 + h))
    out = Image.new("RGBA", (w, h), (40, 20, 10, 255)); out.alpha_composite(img)
    s = 96
    cx, cy = 770, 215
    shadowed(out, coins["classic"]["queen"], cx, cy, s)
    for i in range(6):
        a = math.radians(i * 60 + 20)
        shadowed(out, coins["classic"]["white" if i % 2 else "black"], cx + math.cos(a) * s * 1.03, cy + math.sin(a) * s * 1.03, s)
    for px_, py_, c in ((985, 92, "white"), (1010, 330, "black"), (560, 90, "black"), (930, 450, "white")):
        shadowed(out, coins["classic"][c], px_, py_, s)
    shadowed(out, strikers["ivory"], 610, 420, 134)
    x = np.linspace(0, 1, w)[None, :, None]
    a = np.asarray(out).astype(float)
    a[..., :3] *= 0.42 + 0.63 * smooth(0.0, 0.62, x)
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), "RGBA").convert("RGB").resize((555, 274), Image.LANCZOS)


def main():
    only = set(sys.argv[1:])
    unknown = only - {*BOARDS, *COINS, *STRIKERS}
    if unknown:
        sys.exit("No design called " + ", ".join(sorted(unknown)))

    def wanted(things):
        return {n: t for n, t in things.items() if not only or n in only}

    boards = {n: board(n, s) for n, s in wanted(BOARDS).items()}
    for n, b in boards.items():
        save(b, "carrom_board_" + n, 86)
    coins = {}
    for n, spec in wanted(COINS).items():
        coins[n] = {}
        for i, kind in enumerate(("white", "black", "queen")):
            colour, dark, accent = spec[kind]
            motif = spec.get("motif")
            # Beads and marble have no plain ring as well: the accent is only their own colour.
            ring = None if motif in ("beads", "marble") else accent
            paint = coin_paint(colour, dark, 7 + i, accent=ring, motif=motif, mark=accent)
            coins[n][kind] = disc(coin_profile, paint, 160, gloss=0.42 if kind != "white" else 0.22)
            save(coins[n][kind], f"carrom_coin_{n}_{kind}")
    strikers = {}
    for n, p in wanted(STRIKERS).items():
        strikers[n] = disc(striker_profile, p, 224, gloss=0.35, shine=50)
        save(strikers[n], "carrom_striker_" + n)
    if not only:
        save(banner(boards, coins, strikers), "banner_carrom", 86)


if __name__ == "__main__":
    main()
