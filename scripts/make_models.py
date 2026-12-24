import math, struct, sys, zlib
from pathlib import Path

out = Path(sys.argv[1])
V, I = [], []
RED, DARK, CHROME, GLASS = (172, 30, 34), (34, 36, 40), (188, 194, 202), (44, 72, 100)

def poly(pts, col, o):
    a, b, c = pts[:3]
    u = [b[i] - a[i] for i in range(3)]
    v = [c[i] - a[i] for i in range(3)]
    n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
    size = math.sqrt(sum(x * x for x in n)) or 1
    n = [x / size for x in n]
    if sum(n[i] * (sum(q[i] for q in pts) / len(pts) - o[i]) for i in range(3)) < 0:
        n, pts = [-x for x in n], pts[::-1]
    s = len(V)
    V.extend((q, n, col) for q in pts)
    for k in range(1, len(pts) - 1):
        I.extend((s, s + k, s + k + 1))

def box(cx, cy, cz, sx, sy, sz, col, r=0.025):
    o, h = (cx, cy, cz), (sx / 2, sy / 2, sz / 2)
    r = min(r, min(h) * 0.9)
    def p(sg, k):
        return [o[i] + sg[i] * (h[i] - (0 if i == k else r)) for i in range(3)]
    for k in range(3):
        a, b = [i for i in range(3) if i != k]
        for s in (-1, 1):
            pts = []
            for u, v in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                sg = [0, 0, 0]
                sg[k], sg[a], sg[b] = s, u, v
                pts.append(p(sg, k))
            poly(pts, col, o)
        for u in (-1, 1):
            for v in (-1, 1):
                pts = []
                for w, face in ((-1, a), (1, a), (1, b), (-1, b)):
                    sg = [0, 0, 0]
                    sg[k], sg[a], sg[b] = w, u, v
                    pts.append(p(sg, face))
                poly(pts, col, o)
    for x in (-1, 1):
        for y in (-1, 1):
            for z in (-1, 1):
                poly([p((x, y, z), k) for k in range(3)], col, o)

def prism(prof, x0, x1, col):
    o = ((x0 + x1) / 2, sum(y for _, y in prof) / len(prof), sum(z for z, _ in prof) / len(prof))
    for x in (x0, x1):
        poly([[x, y, z] for z, y in prof], col, o)
    for k, (z, y) in enumerate(prof):
        z2, y2 = prof[(k + 1) % len(prof)]
        poly([[x0, y, z], [x1, y, z], [x1, y2, z2], [x0, y2, z2]], col, o)

def arc(cz, cy, r0, r1, x0, x1, col, a0, a1, n=1):
    for k in range(n):
        t, u = [math.radians(a0 + (a1 - a0) * j / n) for j in (k, k + 1)]
        prism([(cz + r * math.cos(a), cy + r * math.sin(a)) for r, a in ((r0, t), (r1, t), (r1, u), (r0, u))], x0, x1, col)

def cyl(c, r, h, col, axis=0, n=20, r2=None):
    r2 = r if r2 is None else r2
    def pt(k, s, rad):
        p = [rad * math.cos(2 * math.pi * k / n), rad * math.sin(2 * math.pi * k / n)]
        p.insert(axis, s * h)
        return [c[i] + p[i] for i in range(3)]
    for s, rad in ((-1, r), (1, r2)):
        poly([pt(k, s, rad) for k in range(n)], col, c)
    for k in range(n):
        poly([pt(k, -1, r), pt(k + 1, -1, r), pt(k + 1, 1, r2), pt(k, 1, r2)], col, c)

def vert(q, n, scale):
    return struct.pack('<3h3bx', *[round(x * scale) for x in q], *[round(x * 127) for x in n])

def save(name):
    d = b'CBT1' + struct.pack('<II', len(V), len(I) // 3)
    d += b''.join(vert(q, n, 2000) + bytes(c) + b'\0' for q, n, c in V)
    (out / name).write_bytes(d + struct.pack('<%dH' % len(I), *I))
    V.clear()
    I.clear()

# pickup body: bed floor top at y=0.06, same as physics
for x in (-.45, .45):
    box(x, -.25, -.05, .12, .14, 4.4, DARK)
box(0, .03, -1.27, 1.9, .06, 1.86, (56, 58, 62))
for x in (-.6, -.3, 0, .3, .6):
    box(x, .058, -1.27, .07, .012, 1.78, (80, 82, 88), .003)
for x in (-.93, .93):
    box(x, .2, -1.27, .07, .55, 1.92, RED)
    box(x, .49, -1.27, .09, .035, 1.94, DARK, .012)
for z in (-2.22, -.32):
    box(0, .2, z, 1.8, .55, .07, RED)
    box(0, .49, z, 1.86, .035, .09, DARK, .012)
box(0, 0, .55, 1.86, .6, 1.66, RED, .07)
prism([(-.25, .3), (1.3, .3), (.95, .92), (-.2, .92)], -.85, .85, GLASS)
box(0, .94, .37, 1.8, .09, 1.26, RED, .04)
for s in (-1, 1):
    x = s * .86
    box(x, .61, .36, .05, .62, .09, RED, .01)
    box(x, .61, -.2, .05, .62, .12, RED, .01)
    prism([(1.32, .3), (1.22, .3), (.89, .92), (.99, .92)], x - .025, x + .025, RED)
    box(s * .935, .16, .5, .02, .05, .2, CHROME, .008)
    box(s * .932, 0, .36, .006, .56, .015, DARK, .002)
    box(s * 1.04, .42, 1.2, .1, .2, .07, DARK)
    box(s * .95, .38, 1.2, .12, .03, .03, DARK, .008)
    box(s * .93, -.34, .2, .16, .06, 1.3, DARK)
    box(s * .66, .04, 2.26, .3, .17, .05, (255, 238, 180), .02)
    box(s * .79, .22, -2.265, .15, .22, .03, (235, 36, 36), .01)
    for z in (1.45, -1.5):
        arc(z, -.44, .42, .51, s * .86, s * 1.0, DARK, 0, 180, 10)
prism([(1.34, -.3), (2.25, -.3), (2.25, .17), (1.34, .31)], -.87, .87, RED)
box(0, -.02, 2.26, .96, .3, .03, DARK, .008)
for y in (-.11, -.03, .05):
    box(0, y, 2.28, .9, .025, .02, CHROME, .006)
for z in (2.31, -2.32):
    box(0, -.27, z, 1.94, .18, .15, CHROME, .05)
cyl((.55, -.36, -2.3), .055, .12, DARK, 2, 12)
save('truck_body.cbt')

# wheel with tread and six spokes
T = (24, 24, 27)
cyl((0, 0, 0), .36, .09, T, 0, 24)
cyl((.11, 0, 0), .36, .02, T, 0, 24, .31)
cyl((-.11, 0, 0), .31, .02, T, 0, 24, .36)
for k in range(18):
    arc(0, 0, .355, .375, -.085, .085, (42, 42, 46), k * 20, k * 20 + 11)
cyl((0, 0, 0), .22, .134, CHROME)
cyl((0, 0, 0), .175, .137, DARK)
for k in range(6):
    arc(0, 0, .04, .19, -.142, .142, CHROME, k * 60, k * 60 + 24)
cyl((0, 0, 0), .065, .152, CHROME, 0, 10)
save('truck_wheel.cbt')

# sofa 0.8 x 0.8 x 1.2
F, F2 = (48, 100, 128), (70, 132, 160)
box(0, -.25, 0, .8, .22, 1.2, F, .05)
box(-.28, .08, 0, .24, .64, 1.2, F, .08)
for z in (-.52, .52):
    box(.06, -.04, z, .68, .32, .16, F, .07)
for z in (-.22, .22):
    box(.1, -.08, z, .56, .16, .43, F2, .06)
    box(-.12, .15, z, .16, .34, .43, F2, .07)
for x in (-.33, .33):
    for z in (-.52, .52):
        cyl((x, -.38, z), .035, .02, DARK, 1, 8)
save('cargo_furniture.cbt')

# washing machine 0.75 x 0.85 x 0.75
box(0, 0, -.005, .75, .85, .73, (226, 229, 233), .045)
box(0, .32, .362, .68, .14, .012, (170, 176, 186), .004)
for r, z, col in ((.25, .365, CHROME), (.19, .368, DARK), (.15, .371, GLASS)):
    cyl((0, -.06, z), r, .012, col, 2, 24)
cyl((.22, .32, .375), .045, .012, CHROME, 2, 14)
box(-.17, .32, .372, .2, .07, .008, (40, 190, 150), .003)
save('cargo_appliance.cbt')

# glass crate 1.2 x 0.25 x 0.8
WOOD = (176, 128, 72)
for y in (-.105, .105):
    for x in (-.565, .565):
        box(x, y, 0, .07, .04, .8, WOOD, .012)
    for z in (-.365, .365):
        box(0, y, z, 1.2, .04, .07, WOOD, .012)
for x in (-.565, 0, .565):
    for z in (-.365, .365):
        box(x, 0, z, .07, .24, .07, WOOD, .012)
for k in range(4):
    box(0, -.07 + k * .045, 0, 1.08, .014, .68, (150, 214, 232), .004)
save('cargo_glass.cbt')

# spruce, height 1.0, colours go into a palette atlas
cyl((0, .13, 0), .035, .13, (104, 72, 46), 1, 8)
for t in range(6):
    y, r = .16 + t * .125, .33 * (1 - t * .13)
    ring = []
    for k in range(16):
        rr, a = (r if k % 2 else r * .68), k * math.pi / 8 + t * .4
        ring.append([rr * math.cos(a), y + (0 if k % 2 else .03), rr * math.sin(a)])
    g = (30 + t * 7, 82 + t * 13, 46 + t * 4)
    for k in range(16):
        a, b = ring[k], ring[(k + 1) % 16]
        poly([a, b, [0, y + .215, 0]], g if k // 2 % 2 else (g[0] + 8, g[1] + 14, g[2]), (0, y + .04, 0))
        poly([a, b, [0, y + .05, 0]], tuple(x * 2 // 3 for x in g), (0, y + .12, 0))
cols = sorted({c for _, _, c in V})
d = b'CBT2' + struct.pack('<II', len(V), len(I))
for q, n, c in V:
    d += vert(q, n, 20000) + struct.pack('<HH', int((cols.index(c) + .5) / len(cols) * 65535), 32768)
(out / 'tree.cbt').write_bytes(d + struct.pack('<%dH' % len(I), *I))
row = b'\0' + b''.join((bytes(c) + b'\xff') * 16 for c in cols)
def chunk(tag, x):
    return struct.pack('>I', len(x)) + tag + x + struct.pack('>I', zlib.crc32(tag + x))
head = struct.pack('>IIBBBBB', 16 * len(cols), 16, 8, 6, 0, 0, 0)
(out / 'tree_atlas.png').write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', head) + chunk(b'IDAT', zlib.compress(row * 16)) + chunk(b'IEND', b''))

# wheel track and glass model in the renderer (runs before javac)
java = Path(__file__).resolve().parent.parent / 'android/src/com/cbs/game/SceneRenderer.java'
s = java.read_text()
for old, new in (
        ('0.6192f', '0.82f'),
        ('sofa, washer;', 'sofa, washer, pane;'),
        ('"cargo_appliance.cbt");', '"cargo_appliance.cbt"); pane = loadCbt(am, "cargo_glass.cbt");'),
        ('washer : null;', 'washer : Math.abs(cw - 1.2f) < 0.01f && Math.abs(ch - 0.25f) < 0.01f ? pane : null;')):
    s = s.replace(old, new)
java.write_text(s)
print('models generated')
