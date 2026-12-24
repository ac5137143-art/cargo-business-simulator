import json, struct, sys, zipfile, zlib
from pathlib import Path

root = Path(__file__).resolve().parent.parent
out = Path(sys.argv[1])
arch = root / 'cargo-business-simulator-assets.zip'

def read(name):
    rel = 'android/assets/models/' + name + '.glb'
    if (root / rel).exists():
        return (root / rel).read_bytes()
    if arch.exists():
        with zipfile.ZipFile(arch) as z:
            return z.read(rel)

def load(data, node):
    n = struct.unpack_from('<I', data, 12)[0]
    j, b = json.loads(data[20:20 + n]), data[28 + n:]
    def acc(i):
        a = j['accessors'][i]
        v = j['bufferViews'][a['bufferView']]
        f = '<%d%s' % (3 if a['type'] == 'VEC3' else 1, {5121: 'B', 5123: 'H', 5125: 'I', 5126: 'f'}[a['componentType']])
        off = v.get('byteOffset', 0) + a.get('byteOffset', 0)
        step = v.get('byteStride', struct.calcsize(f))
        return [struct.unpack_from(f, b, off + k * step) for k in range(a['count'])]
    nd = next(x for x in j['nodes'] if x.get('name') == node)
    V, I = [], []
    for p in j['meshes'][nd['mesh']]['primitives']:
        pbr = j['materials'][p['material']].get('pbrMetallicRoughness', {})
        col = tuple(round(255 * c ** (1 / 2.2)) for c in pbr.get('baseColorFactor', [1, 1, 1])[:3])
        base = len(V)
        V += [(q, r, col) for q, r in zip(acc(p['attributes']['POSITION']), acc(p['attributes']['NORMAL']))]
        I += [base + i[0] for i in acc(p['indices'])]
    return V, I

def vert(q, n, scale):
    return struct.pack('<3h3bx', *[round(c * scale) for c in q], *[round(c * 127) for c in n])

def cbt1(name, V, I):
    d = b'CBT1' + struct.pack('<II', len(V), len(I) // 3)
    d += b''.join(vert(q, n, 2000) + bytes(c) + b'\0' for q, n, c in V)
    (out / name).write_bytes(d + struct.pack('<%dH' % len(I), *I))

def tree(V, I):
    h = max(q[1] for q, _, _ in V)
    cols = sorted({c for _, _, c in V})
    d = b'CBT2' + struct.pack('<II', len(V), len(I))
    for q, n, c in V:
        u = int((cols.index(c) + 0.5) / len(cols) * 65535)
        d += vert([x / h for x in q], n, 20000) + struct.pack('<HH', u, 32768)
    (out / 'tree.cbt').write_bytes(d + struct.pack('<%dH' % len(I), *I))
    row = b'\0' + b''.join((bytes(c) + b'\xff') * 32 for c in cols)
    def chunk(t, x):
        return struct.pack('>I', len(x)) + t + x + struct.pack('>I', zlib.crc32(t + x))
    head = struct.pack('>IIBBBBB', 32 * len(cols), 32, 8, 6, 0, 0, 0)
    (out / 'tree_atlas.png').write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', head) + chunk(b'IDAT', zlib.compress(row * 32)) + chunk(b'IEND', b''))

truck = read('truck')
if truck:
    cbt1('truck_body.cbt', *load(truck, 'body'))
    cbt1('truck_wheel.cbt', *load(truck, 'wheel_FL'))
    for name in ('cargo_furniture', 'cargo_appliance'):
        cbt1(name + '.cbt', *load(read(name), name))
    tree(*load(read('tree_1'), 'tree_1'))
    print('models converted')
