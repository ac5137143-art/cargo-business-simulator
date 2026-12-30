# sport bike with smooth-shaded surfaces
import math
import make_models as m

RED, BLACK, DARK, CHROME, GOLD, GLASS = (196, 20, 30), (22, 22, 26), (52, 54, 60), (200, 205, 212), (212, 165, 60), (40, 60, 86)

def sub(a, b):
    return [a[k] - b[k] for k in range(3)]

def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]

def surface(rings, col):
    n, base = len(rings[0]), len(m.V)
    for i, ring in enumerate(rings):
        mid = [sum(p[k] for p in ring) / n for k in range(3)]
        for j, p in enumerate(ring):
            u = sub(ring[(j + 1) % n], ring[j - 1])
            v = sub(rings[min(i + 1, len(rings) - 1)][j], rings[max(i - 1, 0)][j])
            nr = cross(u, v)
            size = math.sqrt(sum(x * x for x in nr)) or 1
            if sum(nr[k] * (p[k] - mid[k]) for k in range(3)) < 0:
                size = -size
            m.V.append((p, [x / size for x in nr], col))
    for i in range(len(rings) - 1):
        for j in range(n):
            a, b = base + i * n + j, base + i * n + (j + 1) % n
            m.I.extend((a, b, a + n, b, b + n, a + n))

def ring(cx, cy, cz, ax, ay, n, power=1.0):
    out = []
    for j in range(n):
        c, s = math.cos(2 * math.pi * j / n), math.sin(2 * math.pi * j / n)
        x, y = math.copysign(abs(c) ** power, c), math.copysign(abs(s) ** power, s)
        out.append([cx + ax[0] * x + ay[0] * y, cy + ax[1] * x + ay[1] * y, cz + ax[2] * x + ay[2] * y])
    return out

def loft(sections, col):
    surface([ring(0, y, z, (w, 0, 0), (0, h, 0), 28, 0.7) for z, y, w, h in sections], col)

def tube(path, r, col):
    rings = []
    for i, p in enumerate(path):
        d = sub(path[min(i + 1, len(path) - 1)], path[max(i - 1, 0)])
        a = cross(d, [0, 1, 0.01] if abs(d[0]) > abs(d[1]) else [1, 0, 0])
        b = cross(d, a)
        a, b = [[x * r / math.sqrt(sum(t * t for t in v)) for x in v] for v in (a, b)]
        rings.append(ring(*p, a, b, 12))
    surface(rings, col)

def torus(big, small, x0, col):
    rings = []
    for i in range(41):
        u = 2 * math.pi * i / 40
        rings.append(ring(x0, big * math.sin(u), big * math.cos(u), (small, 0, 0), (0, small * math.sin(u), small * math.cos(u)), 16))
    surface(rings, col)

# fairing, tank, seat, tail, windscreen
loft([(.96, .78, .01, .01), (.88, .78, .13, .11), (.66, .75, .20, .23), (.38, .68, .23, .26), (.08, .56, .20, .22), (-.14, .50, .08, .10)], RED)
loft([(.48, .90, .03, .02), (.32, .95, .16, .11), (.10, .94, .18, .11), (-.13, .86, .10, .06)], RED)
loft([(-.08, .84, .09, .04), (-.30, .83, .12, .045), (-.50, .89, .09, .04)], BLACK)
loft([(-.36, .81, .11, .05), (-.60, .93, .11, .08), (-.86, 1.00, .07, .05), (-.99, 1.02, .01, .01)], RED)
loft([(.88, .88, .12, .02), (.75, 1.02, .14, .018), (.60, 1.14, .08, .008)], GLASS)
# engine with cooling fins, exhaust, forks, swingarm, bars
m.box(0, .44, .04, .34, .30, .48, DARK, .08)
for k in range(5):
    m.box(0, .34 + k * .05, .20, .37, .012, .20, CHROME, .004)
tube([(-.12, .34, .28), (-.17, .24, .02), (-.19, .30, -.35), (-.19, .48, -.68)], .032, CHROME)
tube([(-.19, .48, -.68), (-.19, .54, -.80), (-.19, .62, -.98)], .062, DARK)
for s in (-.11, .11):
    tube([(s, .325, .72), (s, .68, .57), (s, 1.00, .44)], .03, GOLD)
    tube([(s, .46, -.06), (s, .39, -.40), (s, .325, -.72)], .038, DARK)
    m.box(s * 3.1, 1.08, .66, .12, .07, .035, BLACK, .015)
    tube([(s * 1.6, .93, .66), (s * 2.9, 1.07, .66)], .012, BLACK)
    m.box(s * 1.7, .42, -.18, .10, .03, .05, CHROME, .01)
tube([(-.36, .98, .40), (-.14, 1.01, .46), (.14, 1.01, .46), (.36, .98, .40)], .02, DARK)
for s in (-.33, .33):
    m.cyl((s, .983, .408), .032, .06, BLACK, 0, 12)
m.box(0, .80, .945, .17, .07, .03, (255, 244, 200), .015)
m.box(0, 1.00, -.985, .09, .04, .025, (255, 40, 40), .008)
m.arc(.72, .325, .345, .37, -.07, .07, RED, 30, 140, 14)
m.save('bike_body.cbt')

# wheel: tyre, gold rim, five spokes, brake ring
torus(.25, .075, 0, BLACK)
torus(.185, .018, .03, GOLD)
torus(.185, .018, -.03, GOLD)
torus(.12, .016, .07, CHROME)
m.cyl((0, 0, 0), .045, .09, CHROME, 0, 16)
for k in range(5):
    m.arc(0, 0, .03, .185, -.02, .02, GOLD, k * 72, k * 72 + 13)
m.save('bike_wheel.cbt')
