"""
Builds the Moto Rush bikes, one glb per style, each with its rider. Run:
    python bikes.py [Style ...]

Every bike faces +Y in Blender (forward, -Z in the game) with its origin on the ground midway
between the wheels. Objects in the glb:
    Body        everything that doesn't move
    WheelF/R    the wheels, origins on their axles, spun about X
    RiderBody   the rider below the neck
    RiderHead   the helmet, hidden in the first-person view
Materials named Paint and Trim are recoloured for each bike in the game.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bpy  # noqa: E402
from mathutils import Vector  # noqa: E402

import common as C  # noqa: E402
import parts as P  # noqa: E402
import rider as R  # noqa: E402
import dash as D  # noqa: E402


def palette():
    M = C.standard_mats()
    M["rim"] = C.mat("Rim", (0.05, 0.05, 0.055), metal=0.6, rough=0.35)
    M["gold"] = C.mat("ForkGold", (0.85, 0.6, 0.18), metal=1.0, rough=0.25)
    M["mirror"] = C.mat("MirrorGlass", (0.05, 0.06, 0.07), metal=1.0, rough=0.05)
    M["amber"] = C.mat("Signal", (1.0, 0.55, 0.08), rough=0.25, emit=(1.0, 0.45, 0.05), strength=0.4)
    return M


# ---------------------------------------------------------------- the styles

def naked(M):
    """A streetfighter: bare frame, round lamp, wide bars, upright seat."""
    fy, ry, fr, rr = 0.69, -0.69, 0.30, 0.31
    head = (0.43, 0.97)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.1)
    b += P.round_lamp("Lamp", 0.62, 0.9, 0.085, M)
    b.append(C.box("LampBracket", (0, 0.55, 0.92), (0.2, 0.05, 0.03), M["dark"]))
    b.append(C.loft("Flyscreen", [(0.6, 0, 1.0, 0.07, 0.006), (0.55, 0, 1.08, 0.08, 0.006), (0.5, 0, 1.12, 0.06, 0.006)], M["paint"], n=10))
    # Trellis frame from the steering head back to the swingarm pivot.
    for sx in (-1, 1):
        x = sx * 0.13
        b.append(C.tube(f"Frame{sx}a", [(sx * 0.04, 0.42, 0.95), (x, 0.15, 0.88), (x, -0.12, 0.72), (x * 0.9, -0.16, 0.46)], 0.016, M["trim"], segs=8))
        b.append(C.tube(f"Frame{sx}b", [(sx * 0.04, 0.4, 0.86), (x, 0.18, 0.62), (x * 0.9, -0.16, 0.46)], 0.016, M["trim"], segs=8))
        b.append(C.tube(f"Frame{sx}c", [(x, 0.15, 0.88), (x, 0.18, 0.62)], 0.012, M["trim"], segs=6))
        b.append(C.tube(f"Frame{sx}d", [(x, -0.12, 0.72), (x, 0.18, 0.62)], 0.012, M["trim"], segs=6))
        b.append(C.tube(f"Subframe{sx}", [(x, -0.12, 0.76), (sx * 0.09, -0.62, 0.86)], 0.012, M["dark"], segs=6))
    b += P.engine_inline("Engine", 0.06, 0.44, M, width=0.34, length=0.44, height=0.36, tilt=28)
    b += P.radiator("Radiator", 0.33, 0.66, M, w=0.32, h=0.22)
    # Tank, seat and a short tail.
    b.append(C.loft("Tank", [
        (0.44, 0, 0.96, 0.05, 0.03),
        (0.38, 0, 0.98, 0.17, 0.1),
        (0.22, 0, 0.99, 0.2, 0.12),
        (0.05, 0, 0.94, 0.17, 0.11),
        (-0.06, 0, 0.88, 0.11, 0.07),
    ], M["paint"], n=18))
    b.append(C.loft("TankScoop", [(0.42, 0.16, 0.9, 0.01, 0.06), (0.3, 0.2, 0.86, 0.04, 0.09), (0.18, 0.18, 0.82, 0.02, 0.07)], M["paint"], n=10))
    b.append(C.loft("TankScoopL", [(0.42, -0.16, 0.9, 0.01, 0.06), (0.3, -0.2, 0.86, 0.04, 0.09), (0.18, -0.18, 0.82, 0.02, 0.07)], M["paint"], n=10))
    b.append(C.loft("Seat", [
        (-0.05, 0, 0.86, 0.1, 0.03, 0.6),
        (-0.15, 0, 0.84, 0.15, 0.045, 0.6),
        (-0.38, 0, 0.86, 0.13, 0.045, 0.6),
        (-0.52, 0, 0.9, 0.1, 0.04, 0.6),
        (-0.6, 0, 0.92, 0.06, 0.03, 0.6),
    ], M["seat"], n=14))
    b.append(C.loft("Tail", [
        (-0.38, 0, 0.82, 0.12, 0.05),
        (-0.6, 0, 0.88, 0.09, 0.05),
        (-0.78, 0, 0.94, 0.05, 0.03),
    ], M["paint"], n=14))
    b += P.tail_lamp("TailLamp", -0.79, 0.93, M, w=0.08)
    b += P.plate("Plate", -0.86, 0.66, M)
    b.append(C.loft("Hugger", [(-0.45, 0, 0.5, 0.06, 0.005), (-0.6, 0, 0.62, 0.08, 0.006), (-0.75, 0, 0.6, 0.07, 0.005)], M["black"], n=10))
    b.append(C.loft("FrontMud", [(0.84, 0, 0.54, 0.05, 0.005), (0.7, 0, 0.64, 0.07, 0.006), (0.55, 0, 0.6, 0.06, 0.005)], M["paint"], n=10))
    b += P.swingarm("Swing", (-0.16, 0.44), (ry, rr), M, width=0.13)
    b += P.shock("Shock", (0, -0.18, 0.72), (0, -0.36, 0.42), M)
    b += P.chain("Chain", (-0.02, 0.38, 0.045), (ry, rr, 0.1), M, x=-0.1)
    b += P.exhaust("Exhaust", [(0.08, 0.32, 0.62), (0.1, 0.35, 0.4), (0.06, 0.2, 0.22), (0.05, -0.05, 0.22), (0.12, -0.25, 0.3)],
                   (0.15, -0.28, 0.32), (0.16, -0.52, 0.4), 0.022, M, can_r=0.055, can_mat=M["dark"])
    b += P.pegs("Pegs", (-0.2, 0.2, 0.36), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.09, M))
    b.append(P.caliper("CaliperF2", fy, fr, fr, -0.09, M))
    b.append(P.caliper("CaliperR", ry, rr, rr, -0.1, M, rear=True))
    b += P.bars("Bars", (0.42, 1.0), (0.32, 0.36, 1.03), M, rise=0.06, mirrors=False)
    wheels = [P.wheel("WheelF", fy, fr, 0.12, M, "cast"), P.wheel("WheelR", ry, rr, 0.18, M, "cast", rear=True)]
    rider = dict(hip=(-0.18, 0.93), lean=40, grip=(0.32, 0.31, 1.03), peg=(-0.2, 0.2, 0.36), knee=0.25, elbow=0.4, head=8)
    return b, wheels, rider


def _tank(M, y0, y1, ztop, w=0.19, h=0.11, name="Tank"):
    """A tank from [y0] (front) back to [y1], its top at [ztop]."""
    L = y0 - y1
    return C.loft(name, [
        (y0, 0, ztop - 0.03, w * 0.3, h * 0.3),
        (y0 - L * 0.12, 0, ztop - 0.01, w * 0.85, h * 0.9),
        (y0 - L * 0.45, 0, ztop, w, h),
        (y0 - L * 0.82, 0, ztop - h * 0.4, w * 0.85, h * 0.9),
        (y1, 0, ztop - h * 0.9, w * 0.5, h * 0.5),
    ], M["paint"], n=18)


def _seat(M, y0, y1, z, w=0.14, name="Seat", rise=0.04):
    return C.loft(name, [
        (y0, 0, z, w * 0.6, 0.03, 0.6),
        (y0 - 0.08, 0, z - 0.01, w, 0.045, 0.6),
        ((y0 + y1) / 2, 0, z, w * 0.95, 0.045, 0.6),
        (y1 + 0.06, 0, z + rise, w * 0.75, 0.04, 0.6),
        (y1, 0, z + rise + 0.01, w * 0.45, 0.03, 0.6),
    ], M["seat"], n=14)


def _fender(name, y, r, M, mat, a0=-20, a1=140, w=0.07, gap=0.035):
    """A mudguard hugging the top of a wheel, from angle a0 to a1 (degrees, 0 is forward)."""
    st = []
    for k in range(9):
        a = math.radians(a0 + (a1 - a0) * k / 8)
        st.append((y + math.cos(a) * (r + gap), 0, r + math.sin(a) * (r + gap), w, 0.006))
    # loft wants stations along Y; a fender bends back over itself, so build it from short pieces.
    parts = []
    for i in range(len(st) - 1):
        a, b = st[i], st[i + 1]
        mid = ((a[0] + b[0]) / 2, (a[2] + b[2]) / 2)
        ang = math.atan2(b[2] - a[2], b[0] - a[0])
        ln = math.hypot(b[2] - a[2], b[0] - a[0]) + 0.004
        bx = C.box(name + str(i), (0, mid[0], mid[1]), (w * 2, ln, 0.012), mat, rot=(ang, 0, 0))
        parts.append(bx)
    return parts


def sport(M):
    fy, ry, fr, rr = 0.7, -0.7, 0.3, 0.31
    head = (0.44, 0.93)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.1)
    # The fairing: a narrow, sharp shark nose over the wheel, slim side panels with vents, winglets
    # and a belly pan, the engine showing between.
    b.append(C.loft("Fairing", [
        (0.985, 0, 0.79, 0.015, 0.015),
        (0.94, 0, 0.8, 0.08, 0.055, 0.35),
        (0.85, 0, 0.815, 0.14, 0.1, 0.35),
        (0.73, 0, 0.82, 0.175, 0.14, 0.35),
        (0.6, 0, 0.8, 0.185, 0.16, 0.35),
        (0.5, 0, 0.78, 0.17, 0.16, 0.35),
    ], M["paint"], n=20, power=3.2))
    b.append(C.box("Intake", (0, 0.965, 0.745), (0.07, 0.03, 0.03), M["black"], bevel=0.008))
    for sx in (-1, 1):
        b.append(C.loft(f"Panel{sx}", [
            (0.56, sx * 0.19, 0.64, 0.02, 0.12),
            (0.44, sx * 0.205, 0.57, 0.03, 0.19),
            (0.26, sx * 0.2, 0.52, 0.03, 0.2),
            (0.1, sx * 0.175, 0.52, 0.02, 0.15),
            (0.0, sx * 0.15, 0.54, 0.01, 0.08),
        ], M["paint"], n=14, power=3.0))
        b.append(C.loft(f"PanelStripe{sx}", [(0.5, sx * 0.226, 0.66, 0.004, 0.012), (0.3, sx * 0.232, 0.62, 0.004, 0.018), (0.08, sx * 0.2, 0.6, 0.004, 0.01)], M["trim"], n=8))
        for k in range(3):
            b.append(C.box(f"Vent{sx}{k}", (sx * 0.232, 0.38 - k * 0.07, 0.5 - k * 0.012), (0.012, 0.045, 0.09), M["black"], bevel=0.004, rot=(math.radians(-18), 0, 0)))
        b.append(C.box(f"Lamp{sx}", (sx * 0.075, 0.9, 0.795), (0.075, 0.07, 0.024), M["head"], bevel=0.008, rot=(math.radians(8), 0, math.radians(sx * -24))))
        b.append(C.box(f"LampBrow{sx}", (sx * 0.08, 0.89, 0.815), (0.085, 0.075, 0.01), M["black"], bevel=0.003, rot=(math.radians(8), 0, math.radians(sx * -24))))
        b.append(C.loft(f"Winglet{sx}", [(0.66, sx * 0.19, 0.74, 0.006, 0.02), (0.58, sx * 0.25, 0.72, 0.01, 0.04), (0.5, sx * 0.24, 0.7, 0.006, 0.025)], M["trim"], n=8))
    b.append(C.loft("Belly", [(0.42, 0, 0.32, 0.06, 0.04), (0.3, 0, 0.3, 0.17, 0.08), (0.0, 0, 0.29, 0.15, 0.08), (-0.12, 0, 0.32, 0.06, 0.04)], M["trim"], n=14))
    b.append(C.loft("Screen", [(0.86, 0, 0.9, 0.1, 0.008), (0.75, 0, 0.98, 0.14, 0.01), (0.62, 0, 1.02, 0.14, 0.01)], M["glass"], n=12))
    b.append(_tank(M, 0.44, -0.06, 0.98, w=0.2, h=0.1))
    b.append(_seat(M, -0.04, -0.36, 0.83, w=0.13, rise=0.02))
    b.append(C.loft("Tail", [
        (-0.28, 0, 0.82, 0.12, 0.07, 0.3),
        (-0.45, 0, 0.88, 0.1, 0.065, 0.3),
        (-0.65, 0, 0.95, 0.065, 0.045, 0.3),
        (-0.8, 0, 0.99, 0.02, 0.02),
    ], M["paint"], n=16, power=2.8))
    b.append(C.loft("UnderTail", [(-0.4, 0, 0.78, 0.09, 0.02), (-0.6, 0, 0.86, 0.06, 0.02), (-0.76, 0, 0.9, 0.03, 0.015)], M["black"], n=10))
    b.append(C.loft("TailCowl", [(-0.38, 0, 0.93, 0.08, 0.03), (-0.5, 0, 0.95, 0.09, 0.04), (-0.62, 0, 0.98, 0.05, 0.025)], M["trim"], n=12))
    b += P.tail_lamp("TailLamp", -0.79, 0.95, M, w=0.06, h=0.02, tilt=-30)
    b += P.plate("Plate", -0.9, 0.62, M)
    b.append(C.loft("Hugger", [(-0.45, 0, 0.5, 0.07, 0.005), (-0.6, 0, 0.62, 0.09, 0.006), (-0.76, 0, 0.58, 0.07, 0.005)], M["black"], n=10))
    b += _fender("FrontMud", fy, fr, M, M["paint"], a0=15, a1=115, w=0.06)
    b += P.engine_inline("Engine", 0.06, 0.42, M, width=0.36, length=0.44, height=0.34, tilt=30)
    for sx in (-1, 1):
        b.append(C.loft(f"Spar{sx}", [(0.44, sx * 0.08, 0.9, 0.03, 0.06), (0.2, sx * 0.17, 0.76, 0.035, 0.08), (-0.08, sx * 0.15, 0.6, 0.03, 0.1)], M["alu"], n=10, power=3.0))
    b += P.swingarm("Swing", (-0.14, 0.44), (ry, rr), M, width=0.13)
    b += P.shock("Shock", (0, -0.16, 0.7), (0, -0.32, 0.42), M)
    b += P.chain("Chain", (-0.02, 0.38, 0.045), (ry, rr, 0.1), M, x=-0.1)
    b += P.exhaust("Exhaust", [(0.08, 0.32, 0.45), (0.12, 0.2, 0.25), (0.14, -0.05, 0.26), (0.15, -0.22, 0.34)],
                   (0.16, -0.26, 0.36), (0.18, -0.52, 0.48), 0.024, M, can_r=0.055, mat=M["dark"], can_mat=M["alu"])
    b += P.pegs("Pegs", (-0.3, 0.2, 0.42), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.09, M))
    b.append(P.caliper("CaliperF2", fy, fr, fr, -0.09, M))
    b.append(P.caliper("CaliperR", ry, rr, rr, -0.1, M, rear=True))
    b += P.bars("Bars", (0.45, 0.95), (0.4, 0.31, 0.92), M, rise=-0.02, mirrors=False)
    wheels = [P.wheel("WheelF", fy, fr, 0.12, M, "cast"), P.wheel("WheelR", ry, rr, 0.19, M, "cast", rear=True)]
    rider = dict(hip=(-0.18, 0.9), lean=72, grip=(0.4, 0.31, 0.92), peg=(-0.3, 0.2, 0.42), knee=0.3, elbow=0.5, head=38, eye_up=0.4)
    return b, wheels, rider


def scooter(M):
    fy, ry, fr, rr = 0.6, -0.64, 0.22, 0.22
    head = (0.46, 0.92)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.07, r=0.02, upside_down=False, color=M["paint"])
    # Leg shield and the cowl round the bars, with the lamp in it.
    b.append(C.box("Shield", (0, 0.5, 0.62), (0.4, 0.06, 0.62), M["paint"], bevel=0.05, rot=(math.radians(-14), 0, 0)))
    b.append(C.box("ShieldBack", (0, 0.45, 0.6), (0.36, 0.03, 0.56), M["trim"], bevel=0.02, rot=(math.radians(-14), 0, 0)))
    b.append(C.loft("Cowl", [(0.6, 0, 1.0, 0.08, 0.06), (0.52, 0, 1.02, 0.2, 0.09), (0.38, 0, 1.02, 0.2, 0.08), (0.3, 0, 1.0, 0.1, 0.05)], M["paint"], n=16))
    b.append(C.box("HeadLamp", (0, 0.62, 1.01), (0.16, 0.02, 0.06), M["head"], bevel=0.02))
    b.append(C.box("Floor", (0, 0.12, 0.3), (0.36, 0.58, 0.04), M["black"], bevel=0.015))
    b.append(C.box("FloorSkirt", (0, 0.12, 0.24), (0.32, 0.56, 0.1), M["paint"], bevel=0.03))
    b.append(C.loft("Tunnel", [(0.4, 0, 0.36, 0.08, 0.08), (0.2, 0, 0.32, 0.06, 0.05)], M["paint"], n=12))
    # The rear body round the engine.
    b.append(C.loft("RearBody", [
        (-0.12, 0, 0.5, 0.13, 0.22),
        (-0.3, 0, 0.56, 0.2, 0.24),
        (-0.55, 0, 0.58, 0.2, 0.22),
        (-0.78, 0, 0.62, 0.14, 0.16),
        (-0.88, 0, 0.66, 0.06, 0.08),
    ], M["paint"], n=18))
    b.append(_seat(M, -0.05, -0.68, 0.8, w=0.16, rise=0.03))
    b.append(C.box("Rack", (0, -0.78, 0.82), (0.2, 0.22, 0.02), M["chrome"], bevel=0.008))
    b += P.tail_lamp("TailLamp", -0.88, 0.7, M, w=0.12, h=0.04, tilt=-20)
    b += _fender("FrontMud", fy, fr, M, M["paint"], a0=10, a1=140, w=0.06, gap=0.03)
    b.append(C.box("EngineCase", (-0.1, -0.5, 0.25), (0.1, 0.45, 0.16), M["engine"], bevel=0.03))
    b += P.exhaust("Exhaust", [(0.05, -0.2, 0.22), (0.1, -0.35, 0.18), (0.14, -0.45, 0.24)], (0.15, -0.45, 0.25), (0.16, -0.72, 0.32), 0.02, M, can_r=0.05, mat=M["dark"], can_mat=M["chrome"])
    b += P.shock("Shock", (0.11, -0.62, 0.58), (0.11, -0.66, 0.25), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.07, M))
    b += P.bars("Bars", (0.45, 0.98), (0.3, 0.33, 1.0), M, rise=0.0, mirrors=False)
    wheels = [P.wheel("WheelF", fy, fr, 0.11, M, "scooter"), P.wheel("WheelR", ry, rr, 0.12, M, "scooter", disc=False, rear=True)]
    rider = dict(hip=(-0.25, 0.87), lean=12, grip=(0.3, 0.33, 1.0), peg=(0.06, 0.17, 0.33), knee=0.15, elbow=0.35, head=4)
    return b, wheels, rider


def cruiser(M):
    fy, ry, fr, rr = 0.84, -0.78, 0.33, 0.32
    head = (0.48, 0.96)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.12, r=0.024, upside_down=False, color=M["chrome"])
    b += P.round_lamp("Lamp", 0.7, 0.92, 0.1, M, shell=M["chrome"], depth=0.13)
    for sx in (-1, 1):
        b += P.round_lamp(f"Spot{sx}", 0.74, 0.72, 0.045, M, shell=M["chrome"], depth=0.06)
        b[-1].location.x = b[-2].location.x = b[-3].location.x = sx * 0.14
    b.append(C.box("LampBar", (0, 0.72, 0.72), (0.3, 0.02, 0.02), M["chrome"]))
    b.append(_tank(M, 0.46, -0.04, 0.95, w=0.18, h=0.12))
    b.append(C.loft("Seat", [
        (-0.05, 0, 0.74, 0.1, 0.03, 0.6), (-0.15, 0, 0.7, 0.18, 0.05, 0.6), (-0.32, 0, 0.7, 0.2, 0.06, 0.6),
        (-0.42, 0, 0.76, 0.17, 0.07, 0.6), (-0.52, 0, 0.8, 0.1, 0.05, 0.6),
    ], M["seat"], n=16))
    b.append(C.loft("RearFender", [(-0.4, 0, 0.62, 0.11, 0.05), (-0.62, 0, 0.7, 0.13, 0.06), (-0.86, 0, 0.66, 0.13, 0.06), (-1.06, 0, 0.5, 0.11, 0.05), (-1.14, 0, 0.38, 0.08, 0.03)], M["paint"], n=16))
    b += _fender("FrontMud", fy, fr, M, M["paint"], a0=0, a1=150, w=0.08, gap=0.03)
    b += P.tail_lamp("TailLamp", -1.08, 0.56, M, w=0.08, h=0.04, tilt=-50)
    b += P.engine_vtwin("Engine", 0.06, 0.38, M, width=0.3)
    for sx in (-1, 1):
        x = sx * 0.11
        b.append(C.smooth_tube(f"Frame{sx}", [(sx * 0.03, 0.46, 0.9), (x, 0.3, 0.6), (x, 0.28, 0.22), (x, -0.1, 0.2), (x, -0.4, 0.4), (x, -0.62, 0.62)], 0.018, M["dark"], segs=8))
        b.append(C.tube(f"Backbone{sx}", [(sx * 0.03, 0.46, 0.92), (sx * 0.05, -0.05, 0.78), (x, -0.62, 0.62)], 0.018, M["dark"], segs=8))
        b.append(C.smooth_tube(f"Pipe{sx}", [(0.1, 0.25 + 0.05 * sx, 0.6 + 0.1 * sx), (0.16, 0.32, 0.3), (0.17, 0.1, 0.18 + 0.06 * (sx + 1)), (0.18, -0.6, 0.18 + 0.06 * (sx + 1)), (0.18, -0.95, 0.22 + 0.06 * (sx + 1))], 0.028, M["chrome"], segs=10))
        b.append(C.cylinder(f"PipeTip{sx}", (0.18, -0.95, 0.22 + 0.06 * (sx + 1)), 0.032, 0.03, M["dark"], axis="Y", segs=14))
        b.append(C.box(f"Board{sx}", (sx * 0.26, 0.42, 0.3), (0.12, 0.26, 0.025), M["black"], bevel=0.01))
    b += P.shock("Shock", (0.17, -0.5, 0.62), (0.17, -0.7, 0.36), M, spring=M["chrome"])
    b += P.shock("ShockL", (-0.17, -0.5, 0.62), (-0.17, -0.7, 0.36), M, spring=M["chrome"])
    b += P.swingarm("Swing", (-0.12, 0.32), (ry, rr), M, width=0.15, mat=M["dark"])
    b.append(C.cylinder("Pulley", (-0.12, ry, rr), 0.17, 0.012, M["chrome"], axis="X", segs=32))
    b += P.bars("Bars", (0.48, 1.02), (0.2, 0.44, 1.1), M, rise=0.14, mirrors=False)
    wheels = [P.wheel("WheelF", fy, fr, 0.12, M, "wire"), P.wheel("WheelR", ry, rr, 0.19, M, "wire", rear=True)]
    rider = dict(hip=(-0.28, 0.79), lean=6, grip=(0.2, 0.44, 1.1), peg=(0.4, 0.26, 0.34), knee=0.25, elbow=0.45, head=0)
    return b, wheels, rider


def trail(M):
    fy, ry, fr, rr = 0.72, -0.7, 0.35, 0.33
    head = (0.42, 1.1)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.1, r=0.024)
    b += _fender("FrontMud", fy, fr, M, M["paint"], a0=20, a1=120, w=0.07, gap=0.08)
    b.append(C.box("NumberBoard", (0, 0.6, 1.08), (0.24, 0.04, 0.22), M["paint"], bevel=0.03, rot=(math.radians(-20), 0, 0)))
    b.append(C.box("HeadLamp", (0, 0.62, 1.06), (0.1, 0.02, 0.07), M["head"], bevel=0.02, rot=(math.radians(-20), 0, 0)))
    b.append(_tank(M, 0.42, 0.0, 1.06, w=0.17, h=0.1))
    for sx in (-1, 1):
        b.append(C.loft(f"Shroud{sx}", [(0.44, sx * 0.15, 0.95, 0.01, 0.08), (0.3, sx * 0.2, 0.92, 0.04, 0.12), (0.12, sx * 0.17, 0.88, 0.02, 0.1)], M["trim"], n=10))
        b.append(C.loft(f"SidePanel{sx}", [(-0.15, sx * 0.13, 0.82, 0.01, 0.06), (-0.3, sx * 0.15, 0.84, 0.03, 0.09), (-0.5, sx * 0.12, 0.9, 0.01, 0.05)], M["paint"], n=10))
    b.append(_seat(M, 0.1, -0.62, 0.95, w=0.12, rise=0.02))
    b.append(C.loft("Tail", [(-0.5, 0, 0.92, 0.09, 0.04), (-0.68, 0, 0.98, 0.07, 0.03), (-0.86, 0, 1.0, 0.03, 0.015)], M["paint"], n=12))
    b += P.tail_lamp("TailLamp", -0.82, 0.96, M, w=0.06, h=0.025, tilt=-20)
    b += P.engine_inline("Engine", 0.04, 0.5, M, width=0.24, length=0.38, height=0.36, tilt=15, finned=True)
    for sx in (-1, 1):
        b.append(C.tube(f"Frame{sx}", [(sx * 0.03, 0.42, 1.0), (sx * 0.09, 0.2, 0.9), (sx * 0.1, -0.1, 0.8), (sx * 0.09, -0.12, 0.42)], 0.016, M["dark"], segs=8))
        b.append(C.tube(f"Down{sx}", [(sx * 0.03, 0.4, 0.95), (sx * 0.06, 0.3, 0.4), (sx * 0.08, 0.15, 0.26), (sx * 0.09, -0.12, 0.3)], 0.016, M["dark"], segs=8))
    b.append(C.box("Skid", (0, 0.08, 0.24), (0.18, 0.42, 0.02), M["alu"], bevel=0.008))
    b += P.swingarm("Swing", (-0.14, 0.45), (ry, rr), M, width=0.12)
    b += P.shock("Shock", (0, -0.15, 0.8), (0, -0.32, 0.45), M)
    b += P.chain("Chain", (-0.0, 0.38, 0.04), (ry, rr, 0.1), M, x=-0.09)
    b += P.exhaust("Exhaust", [(0.04, 0.25, 0.65), (0.1, 0.2, 0.45), (0.13, 0.0, 0.5), (0.15, -0.25, 0.72)], (0.15, -0.3, 0.76), (0.16, -0.62, 0.9), 0.022, M, can_r=0.05, mat=M["dark"], can_mat=M["alu"])
    b += P.pegs("Pegs", (-0.12, 0.18, 0.44), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.08, M))
    b.append(P.caliper("CaliperR", ry, rr, rr, -0.09, M, rear=True))
    b += P.bars("Bars", (0.42, 1.15), (0.3, 0.4, 1.2), M, rise=0.06, mirrors=False, guards=True)
    wheels = [P.wheel("WheelF", fy, fr, 0.09, M, "knobby"), P.wheel("WheelR", ry, rr, 0.13, M, "knobby", rear=True)]
    rider = dict(hip=(-0.12, 1.02), lean=32, grip=(0.3, 0.4, 1.2), peg=(-0.12, 0.18, 0.44), knee=0.25, elbow=0.45, head=10)
    return b, wheels, rider


def cafe(M):
    fy, ry, fr, rr = 0.71, -0.71, 0.32, 0.32
    head = (0.44, 0.96)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.1, r=0.021, upside_down=False, color=M["chrome"])
    b += P.round_lamp("Lamp", 0.66, 0.88, 0.09, M, shell=M["chrome"])
    b.append(_tank(M, 0.46, -0.16, 1.0, w=0.17, h=0.12))
    b.append(C.loft("TankStripe", [(0.42, 0, 1.0, 0.04, 0.122), (0.1, 0, 1.01, 0.05, 0.123), (-0.1, 0, 0.96, 0.04, 0.115)], M["trim"], n=12))
    b.append(_seat(M, -0.12, -0.46, 0.86, w=0.12, rise=0.0))
    b.append(C.loft("Cowl", [(-0.4, 0, 0.88, 0.12, 0.06), (-0.5, 0, 0.92, 0.12, 0.08), (-0.62, 0, 0.92, 0.1, 0.07), (-0.7, 0, 0.88, 0.04, 0.04)], M["paint"], n=16))
    b += P.tail_lamp("TailLamp", -0.71, 0.86, M, w=0.06, h=0.03, tilt=-10)
    b += _fender("FrontMud", fy, fr, M, M["chrome"], a0=10, a1=130, w=0.06)
    b += _fender("RearMud", ry, rr, M, M["chrome"], a0=40, a1=150, w=0.08)
    b += P.engine_inline("Engine", 0.06, 0.44, M, width=0.32, length=0.42, height=0.38, tilt=12, finned=True, cyl_mat=M["alu"])
    for sx in (-1, 1):
        x = sx * 0.1
        b.append(C.smooth_tube(f"Cradle{sx}", [(sx * 0.03, 0.44, 0.92), (x, 0.32, 0.5), (x, 0.22, 0.22), (x, -0.15, 0.22), (x, -0.2, 0.5), (x, -0.12, 0.82)], 0.016, M["black"], segs=8))
        b.append(C.tube(f"Rail{sx}", [(x, -0.12, 0.8), (sx * 0.08, -0.7, 0.86)], 0.014, M["black"], segs=6))
        b.append(C.smooth_tube(f"Pipe{sx}", [(sx * 0.1, 0.3, 0.6), (sx * 0.13, 0.32, 0.3), (sx * 0.15, 0.1, 0.22), (sx * 0.16, -0.25, 0.3)], 0.022, M["chrome"], segs=10))
        b += P.exhaust(f"Meg{sx}", [(sx * 0.16, -0.25, 0.3), (sx * 0.16, -0.3, 0.32)], (sx * 0.16, -0.3, 0.32), (sx * 0.17, -0.7, 0.42), 0.022, M, can_r=0.05, can_mat=M["chrome"])
    b.append(C.tube("Backbone", [(0, 0.44, 0.95), (0, -0.12, 0.82)], 0.02, M["black"], segs=8))
    b += P.swingarm("Swing", (-0.15, 0.4), (ry, rr), M, width=0.13, mat=M["black"])
    b += P.shock("ShockR", (0.13, -0.5, 0.78), (0.13, -0.66, 0.38), M, spring=M["chrome"])
    b += P.shock("ShockL", (-0.13, -0.5, 0.78), (-0.13, -0.66, 0.38), M, spring=M["chrome"])
    b += P.chain("Chain", (-0.02, 0.38, 0.045), (ry, rr, 0.1), M, x=-0.1)
    b += P.pegs("Pegs", (-0.3, 0.2, 0.4), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.09, M))
    b += P.bars("Bars", (0.44, 0.94), (0.38, 0.3, 0.92), M, rise=-0.04, mirrors=False)
    for sx in (-1, 1):
        b.append(C.smooth_tube(f"BarEndStem{sx}", [(sx * 0.31, 0.38, 0.92), (sx * 0.38, 0.37, 0.92)], 0.008, M["chrome"], segs=6))
        b.append(C.sphere(f"BarEnd{sx}", (sx * 0.42, 0.37, 0.92), 0.04, M["chrome"], scale=(0.5, 1.0, 1.0), segs=14, rings=8))
    wheels = [P.wheel("WheelF", fy, fr, 0.1, M, "wire"), P.wheel("WheelR", ry, rr, 0.13, M, "wire", disc=False, rear=True)]
    rider = dict(hip=(-0.24, 0.93), lean=60, grip=(0.38, 0.3, 0.92), peg=(-0.3, 0.2, 0.4), knee=0.25, elbow=0.5, head=30)
    return b, wheels, rider


def adventure(M):
    fy, ry, fr, rr = 0.78, -0.74, 0.34, 0.32
    head = (0.46, 1.1)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.1, r=0.025)
    # The beak, a tall fairing with twin lamps and a big screen.
    b.append(C.loft("Beak", [(1.0, 0, 0.8, 0.03, 0.01), (0.92, 0, 0.88, 0.09, 0.02), (0.8, 0, 0.97, 0.12, 0.03)], M["paint"], n=10))
    b.append(C.loft("Fairing", [(0.78, 0, 1.08, 0.1, 0.09), (0.68, 0, 1.08, 0.2, 0.16), (0.5, 0, 1.02, 0.24, 0.2), (0.38, 0, 0.98, 0.22, 0.17)], M["paint"], n=18, power=2.6))
    for sx in (-1, 1):
        b.append(C.box(f"Lamp{sx}", (sx * 0.06, 0.78, 1.07), (0.07, 0.02, 0.06), M["head"], bevel=0.02))
    b.append(C.loft("Screen", [(0.74, 0, 1.18, 0.15, 0.008), (0.66, 0, 1.34, 0.17, 0.008), (0.6, 0, 1.44, 0.16, 0.008)], M["glass"], n=12))
    b.append(_tank(M, 0.42, -0.06, 1.06, w=0.24, h=0.13))
    b.append(C.loft("Seat", [(-0.04, 0, 0.94, 0.1, 0.03, 0.6), (-0.14, 0, 0.92, 0.17, 0.05, 0.6), (-0.36, 0, 0.93, 0.16, 0.05, 0.6),
                             (-0.46, 0, 0.99, 0.14, 0.05, 0.6), (-0.66, 0, 1.0, 0.13, 0.05, 0.6), (-0.74, 0, 1.0, 0.08, 0.03, 0.6)], M["seat"], n=16))
    b.append(C.box("Rack", (0, -0.82, 0.98), (0.26, 0.24, 0.025), M["dark"], bevel=0.008))
    b.append(C.loft("Tail", [(-0.6, 0, 0.9, 0.12, 0.06), (-0.84, 0, 0.92, 0.08, 0.04)], M["paint"], n=12))
    b += P.tail_lamp("TailLamp", -0.85, 0.9, M, w=0.08, h=0.03)
    b += P.engine_inline("Engine", 0.04, 0.48, M, width=0.4, length=0.42, height=0.36, tilt=20)
    for sx in (-1, 1):
        b.append(C.smooth_tube(f"CrashBar{sx}", [(sx * 0.12, 0.42, 0.9), (sx * 0.3, 0.36, 0.7), (sx * 0.3, 0.3, 0.42), (sx * 0.2, 0.12, 0.3)], 0.014, M["dark"], segs=8))
        box_ = C.box(f"Pannier{sx}", (sx * 0.31, -0.6, 0.68), (0.18, 0.46, 0.38), M["alu"], bevel=0.02)
        b.append(box_)
        b.append(C.box(f"PannierLid{sx}", (sx * 0.31, -0.6, 0.88), (0.19, 0.47, 0.03), M["black"], bevel=0.008))
        b.append(C.loft(f"Side{sx}", [(-0.1, sx * 0.16, 0.86, 0.01, 0.07), (-0.3, sx * 0.17, 0.86, 0.03, 0.09), (-0.5, sx * 0.14, 0.9, 0.01, 0.05)], M["trim"], n=10))
    b.append(C.box("Skid", (0, 0.1, 0.26), (0.22, 0.46, 0.03), M["alu"], bevel=0.01))
    b += P.swingarm("Swing", (-0.14, 0.44), (ry, rr), M, width=0.13)
    b += P.shock("Shock", (0, -0.16, 0.78), (0, -0.32, 0.44), M)
    b += P.chain("Chain", (-0.0, 0.38, 0.045), (ry, rr, 0.1), M, x=-0.1)
    b += P.exhaust("Exhaust", [(0.08, 0.3, 0.5), (0.12, 0.15, 0.3), (0.15, -0.1, 0.36), (0.18, -0.3, 0.52)], (0.19, -0.32, 0.53), (0.2, -0.6, 0.66), 0.024, M, can_r=0.06, mat=M["dark"], can_mat=M["dark"])
    b += P.pegs("Pegs", (-0.12, 0.2, 0.44), M)
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.09, M))
    b.append(P.caliper("CaliperF2", fy, fr, fr, -0.09, M))
    b.append(P.caliper("CaliperR", ry, rr, rr, -0.1, M, rear=True))
    b += P.bars("Bars", (0.46, 1.16), (0.32, 0.42, 1.2), M, rise=0.06, mirrors=False, guards=True)
    wheels = [P.wheel("WheelF", fy, fr, 0.1, M, "wire"), P.wheel("WheelR", ry, rr, 0.15, M, "wire", rear=True)]
    rider = dict(hip=(-0.16, 1.03), lean=28, grip=(0.32, 0.42, 1.2), peg=(-0.12, 0.2, 0.44), knee=0.28, elbow=0.45, head=8)
    return b, wheels, rider


def touring(M):
    fy, ry, fr, rr = 0.84, -0.81, 0.31, 0.32
    head = (0.5, 0.98)
    b = []
    b += P.fork("Fork", (fy, fr), head, M, gap=0.11, r=0.025, upside_down=False, color=M["dark"])
    b.append(C.loft("Fairing", [
        (1.0, 0, 0.82, 0.06, 0.05), (0.94, 0, 0.84, 0.2, 0.14), (0.8, 0, 0.84, 0.34, 0.24),
        (0.62, 0, 0.8, 0.4, 0.3), (0.46, 0, 0.74, 0.38, 0.32), (0.34, 0, 0.7, 0.28, 0.28),
    ], M["paint"], n=22, power=2.4))
    for sx in (-1, 1):
        b.append(C.box(f"Lamp{sx}", (sx * 0.11, 0.97, 0.86), (0.11, 0.03, 0.05), M["head"], bevel=0.015, rot=(0, 0, math.radians(sx * -15))))
    b.append(C.loft("Screen", [(0.86, 0, 1.0, 0.18, 0.008), (0.76, 0, 1.18, 0.22, 0.008), (0.68, 0, 1.3, 0.2, 0.008)], M["glass"], n=12))
    b.append(C.box("DashPanel", (0, 0.6, 1.02), (0.36, 0.1, 0.1), M["black"], bevel=0.02, rot=(math.radians(-30), 0, 0)))
    b.append(_tank(M, 0.44, 0.0, 1.02, w=0.24, h=0.12))
    b.append(C.loft("Seat", [(0.0, 0, 0.84, 0.12, 0.03, 0.6), (-0.12, 0, 0.82, 0.2, 0.06, 0.6), (-0.36, 0, 0.82, 0.2, 0.06, 0.6),
                             (-0.46, 0, 0.9, 0.18, 0.06, 0.6), (-0.7, 0, 0.92, 0.17, 0.06, 0.6), (-0.8, 0, 0.94, 0.12, 0.05, 0.6)], M["seat"], n=16))
    b.append(C.box("TopBox", (0, -1.0, 1.08), (0.44, 0.4, 0.3), M["paint"], bevel=0.06))
    b.append(C.box("TopBoxLamp", (0, -1.2, 1.06), (0.3, 0.02, 0.04), M["tail"], bevel=0.01))
    b.append(C.box("RackTop", (0, -0.98, 0.92), (0.34, 0.36, 0.03), M["dark"], bevel=0.01))
    for sx in (-1, 1):
        b.append(C.box(f"Case{sx}", (sx * 0.33, -0.66, 0.66), (0.2, 0.62, 0.38), M["paint"], bevel=0.06))
        b.append(C.box(f"CaseLamp{sx}", (sx * 0.33, -0.98, 0.72), (0.12, 0.02, 0.04), M["tail"], bevel=0.01))
        b.append(C.box(f"CaseTrim{sx}", (sx * 0.435, -0.66, 0.7), (0.01, 0.56, 0.03), M["chrome"]))
        b.append(C.box(f"Lower{sx}", (sx * 0.22, 0.46, 0.42), (0.1, 0.32, 0.26), M["paint"], bevel=0.04))
        b.append(C.box(f"Board{sx}", (sx * 0.27, -0.12, 0.34), (0.1, 0.2, 0.02), M["black"], bevel=0.008))
    b += P.tail_lamp("TailLamp", -0.92, 0.84, M, w=0.16, h=0.04)
    b += _fender("FrontMud", fy, fr, M, M["paint"], a0=5, a1=130, w=0.08)
    b.append(C.loft("RearMud", [(-0.6, 0, 0.62, 0.11, 0.04), (-0.85, 0, 0.66, 0.12, 0.05), (-1.08, 0, 0.5, 0.1, 0.04)], M["paint"], n=12))
    b += P.engine_inline("Engine", 0.02, 0.4, M, width=0.48, length=0.5, height=0.34, tilt=25)
    b += P.swingarm("Swing", (-0.18, 0.38), (ry, rr), M, width=0.14, mat=M["dark"])
    b += P.shock("Shock", (0, -0.2, 0.7), (0, -0.38, 0.4), M)
    for sx in (-1, 1):
        b.append(C.smooth_tube(f"Pipe{sx}", [(sx * 0.12, 0.3, 0.4), (sx * 0.16, 0.15, 0.22), (sx * 0.18, -0.4, 0.26), (sx * 0.2, -0.6, 0.32)], 0.024, M["chrome"], segs=10))
        b += P.exhaust(f"Muffler{sx}", [(sx * 0.2, -0.6, 0.32), (sx * 0.2, -0.62, 0.33)], (sx * 0.2, -0.62, 0.33), (sx * 0.21, -1.02, 0.42), 0.022, M, can_r=0.055, can_mat=M["chrome"])
    b.append(P.caliper("CaliperF", fy, fr, fr, 0.1, M))
    b.append(P.caliper("CaliperF2", fy, fr, fr, -0.1, M))
    b.append(P.caliper("CaliperR", ry, rr, rr, -0.11, M, rear=True))
    b += P.bars("Bars", (0.5, 1.02), (0.34, 0.37, 1.06), M, rise=0.05, mirrors=False)
    wheels = [P.wheel("WheelF", fy, fr, 0.13, M, "cast"), P.wheel("WheelR", ry, rr, 0.19, M, "cast", rear=True)]
    rider = dict(hip=(-0.24, 0.9), lean=22, grip=(0.34, 0.37, 1.06), peg=(-0.12, 0.27, 0.37), knee=0.25, elbow=0.42, head=4)
    return b, wheels, rider


# The colours here are only for the previews; the game paints each bike its own.
STYLES = {
    "Naked": (naked, (0.98, 0.45, 0.09), (0.12, 0.16, 0.22)),
    "Scooter": (scooter, (0.37, 0.77, 0.71), (0.95, 0.92, 0.86)),
    "Cruiser": (cruiser, (0.17, 0.18, 0.22), (0.42, 0.25, 0.15)),
    "Sport": (sport, (0.15, 0.39, 0.92), (0.07, 0.09, 0.15)),
    "Trail": (trail, (0.98, 0.8, 0.08), (0.12, 0.23, 0.54)),
    "Cafe": (cafe, (0.08, 0.33, 0.18), (0.69, 0.55, 0.34)),
    "Adventure": (adventure, (0.84, 0.76, 0.6), (0.22, 0.25, 0.32)),
    "Touring": (touring, (0.5, 0.11, 0.11), (0.12, 0.16, 0.22)),
}


# What the rider sees: the dashboard (a colour screen with its centre, width and height, the rev
# counter's top and red line in thousands; or a round clock with its radius and top speed), and the
# right-hand mirror (its glass's centre, set so that from the rider's raised eye it shows just
# above the brake pedal and horn button, half width and height, and the foot of its stem, or None
# where it sits on the fairing). The left mirror is its reflection.
COCKPITS = {
    "Naked": (("tft", (0.47, 1.1), 0.2, 0.1, 12, 10.5, "lcd"), ((0.404, 0.392, 1.373), 0.06, 0.034, (0.24, 0.33, 1.05))),
    "Scooter": (("tft", (0.42, 1.12), 0.19, 0.095, 10, 9), ((0.416, 0.387, 1.337), 0.058, 0.034, (0.23, 0.34, 1.02))),
    "Cruiser": (("clock", (0.4, 1.13), 0.09, 180), ((0.421, 0.293, 1.434), 0.06, 0.036, (0.33, 0.22, 1.12))),
    "Sport": (("twin", (0.53, 1.0), 0.3, 15, 13, 300), ((0.427, 0.718, 1.211), 0.078, 0.042, (0.2, 0.7, 0.9))),
    "Trail": (("tft", (0.47, 1.23), 0.16, 0.08, 10, 9), ((0.411, 0.381, 1.54), 0.058, 0.034, (0.29, 0.31, 1.22))),
    "Cafe": (("twin", (0.5, 1.13), 0.22, 10, 8, 200, "classic"), ((0.398, 0.445, 1.267), 0.058, 0.034, (0.28, 0.32, 0.93))),
    "Adventure": (("twin", (0.56, 1.25), 0.26, 10, 9, 240), ((0.414, 0.405, 1.538), 0.064, 0.036, (0.3, 0.33, 1.22))),
    "Touring": (("twin", (0.6, 1.11), 0.3, 10, 8, 240), ((0.465, 0.724, 1.238), 0.095, 0.05, (0.36, 0.7, 0.98))),
}


# Turn signals: the right-hand front and back ones (y, x, z); the left are their reflections.
INDICATORS = {
    "Naked": ((0.58, 0.13, 0.92), (-0.74, 0.1, 0.84)),
    "Sport": ((0.84, 0.165, 0.79), (-0.86, 0.09, 0.66)),
    "Scooter": ((0.6, 0.13, 0.98), (-0.85, 0.13, 0.72)),
    "Cruiser": ((0.64, 0.17, 0.9), (-1.02, 0.15, 0.62)),
    "Trail": ((0.56, 0.1, 1.02), (-0.78, 0.09, 0.88)),
    "Cafe": ((0.6, 0.15, 0.86), (-0.68, 0.11, 0.8)),
    "Adventure": ((0.66, 0.17, 1.0), (-0.82, 0.11, 0.84)),
    "Touring": ((0.82, 0.24, 0.86), (-0.95, 0.2, 0.8)),
}


def indicators(style, M):
    """Amber turn signals on short black stalks, front and back."""
    parts = []
    (fy, fx, fz), (ry, rx, rz) = INDICATORS[style]
    for sx in (-1, 1):
        for tag, (y, x, z), dy in (("F", (fy, fx, fz), 0.03), ("R", (ry, rx, rz), -0.03)):
            parts.append(C.tube(f"Stalk{tag}{sx}", [(sx * (x - 0.05), y - dy, z), (sx * x, y, z)], 0.008, M["black"], segs=6))
            parts.append(C.sphere(f"Signal{tag}{sx}", (sx * x, y + dy * 0.5, z), 0.022, M["amber"], scale=(1.0, 1.4, 0.8), segs=12, rings=8))
    return parts


def cockpit(style, eye, M, accent):
    """The dashboard and mirrors for [style]: parts for the body, and the objects the game moves."""
    dash, (mc, hw, hh, foot) = COCKPITS[style]
    if dash[0] == "tft":
        _, (y, z), w, h, revs, red = dash[:6]
        lcd = ((255, 92, 40), (28, 8, 4)) if dash[6:] == ("lcd",) else None
        body, live = D.tft(style, (0, y, z), w, h, eye, M, revs, red, (0.15, 0.75, 1.0), lcd=lcd)
    elif dash[0] == "twin":
        _, (y, z), w, revs, red, top = dash[:6]
        classic = dash[6:] == ("classic",)
        body, live = D.twin(style, (0, y, z), w, eye, M, revs, red, top, chrome=classic, cream=classic)
    else:
        _, (y, z), r, top = dash
        body, live = D.clock(style, (0, y, z), r, eye, M, top, (0.95, 0.6, 0.2))
    for sx in (-1, 1):
        c = (sx * mc[0], mc[1], mc[2])
        stem = None if foot is None else (sx * foot[0], foot[1], foot[2])
        parts, e = D.mirror("MirrorR" if sx > 0 else "MirrorL", c, hw, hh, eye, (sx * 0.12, -1, 0), M, stem=stem,
                            shell=M["paint"] if style in ("Sport", "Touring") else None)
        body += parts
        live.append(e)
    return body, live


def riders_from_glb(style):
    """Without the character pack: the posed rider from the bike's glb as it was last built."""
    path = os.path.join(C.ASSETS, f"bike_{style.lower()}.glb")
    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=path)
    new = [o for o in bpy.data.objects if o not in before]
    keep = {}
    for o in new:
        base = o.name.split(".")[0]
        if base in ("RiderBody", "RiderHead", "RiderArms") and o.type == "MESH":
            keep[base] = o
    for o in new:
        if o not in keep.values():
            bpy.data.objects.remove(o, do_unlink=True)
    for name, o in keep.items():
        mw = o.matrix_world.copy()
        o.parent = None
        o.matrix_world = mw
        o.name = name
    return keep["RiderBody"], keep["RiderHead"], keep["RiderArms"]


def build(style):
    C.reset()
    M = palette()
    fn, paint, trim = STYLES[style]
    M["paint"].node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (*paint, 1)
    M["trim"].node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (*trim, 1)
    body_parts, wheels, rider_spec = fn(M)
    # Where the camera sits for the view over the bars: behind and above the grips.
    gy, gx, gz = rider_spec["grip"]
    eye_at = (0, gy - rider_spec.get("eye_back", 0.42), gz + rider_spec.get("eye_up", 0.32))
    seen, live = cockpit(style, eye_at, M, trim)
    live.append(D.gloves("Hands", rider_spec["grip"], M, M["trim"], M["paint"]))
    body = C.join("Body", body_parts + seen + indicators(style, M))
    if os.path.exists(os.path.join(C.SRC, "men")):
        rbody, rhead, rarms = R.build(rider_spec, M)
    else:
        rbody, rhead, rarms = riders_from_glb(style)
    eye = bpy.data.objects.new("Eye", None)
    eye.location = eye_at
    bpy.context.scene.collection.objects.link(eye)
    return [body, rbody, rhead, rarms, eye] + wheels + live


def main(styles):
    for s in styles:
        objs = build(s)
        out = os.path.join(C.ASSETS, f"bike_{s.lower()}.glb")
        C.export_glb(out, objs)
        print("wrote", out, os.path.getsize(out) // 1024, "KiB", sum(len(o.data.vertices) for o in objs if o.type == "MESH"), "verts")


if __name__ == "__main__":
    main([a for a in sys.argv[1:] if not a.startswith("-")] or list(STYLES))
