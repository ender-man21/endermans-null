"""litematic (уже распакованный lit.pkl + blocks.npy) -> endermans-null/purgatory.bin + purgatory_layout.json
Запуск: python convert.py <папка с lit.pkl и blocks.npy> <purgatory.bin> [purgatory_layout.json]
Раскладка (кабинет, арена, стеклянный пол) берётся из маркеров в схеме, см. layout.py.
Формат PGT1 (всё big-endian, как DataInputStream):
  magic 'PGT1', int sx, sy, sz (sx,sz кратны 16), int entryX, entryY, entryZ,
  int paletteSize, затем записи: UTF name, ubyte nProps, (UTF key, UTF value)*
  int gridX, int gridZ, затем gridX*gridZ раз (порядок: cz по возрастанию, внутри cx):
     int compressedLen, байты zlib: сперва sy*256 младших байт индекса, затем sy*256 старших;
     порядок ячеек: y, z(0..15), x(0..15).
"""
import os, pickle, struct, sys, zlib, numpy as np
from layout import PAD, ROOF_BOTTOM, ROOF_TOP, ENTRY_HINT, MARKER_NAMES, find_markers, write_layout

lit, out = sys.argv[1], sys.argv[2]
layout_out = sys.argv[3] if len(sys.argv) > 3 else os.path.join(os.path.dirname(os.path.abspath(out)), 'purgatory_layout.json')
d = pickle.load(open(lit + '/lit.pkl', 'rb'))
reg = d['Regions']['Unnamed']
pal = reg['BlockStatePalette']
b = np.load(lit + '/blocks.npy')            # y, z, x
sy, sz0, sx0 = b.shape
layout = find_markers(b, pal, PAD)   # маркеры ищем до замены палитры
print('layout', layout)

BED_WOOL = {'light_gray': 'light_gray_wool', 'black': 'black_wool', 'white': 'white_wool'}
newpal, lookup, remap = [], {}, np.zeros(len(pal), dtype=np.uint16)
def key(name, props): return (name, tuple(sorted((props or {}).items())))
for i, p in enumerate(pal):
    name, props = p['Name'], dict(p.get('Properties') or {})
    if name == 'minecraft:cave_air' or name in MARKER_NAMES: name, props = 'minecraft:air', {}
    elif name.endswith('_bed'):
        col = name[len('minecraft:'):-4]
        name, props = 'minecraft:' + BED_WOOL.get(col, 'white_wool'), {}
    elif name == 'minecraft:fire': name, props = 'minecraft:air', {}
    elif name.endswith('_leaves'): props['persistent'] = 'true'
    k = key(name, props)
    if k not in lookup:
        lookup[k] = len(newpal); newpal.append((name, props))
    remap[i] = lookup[k]
print('palette', len(pal), '->', len(newpal))
airnew = lookup[key('minecraft:air', {})]
b = remap[b]
# крыша схемы: камень на 238+ заменяем бедроком (как на видео)
stone_new = lookup[key('minecraft:stone', {})]
bed_new = lookup[key('minecraft:bedrock', {})]
# Только сама плита: камень на ROOF_BOTTOM..ROOF_TOP, у которого вся колонка выше до ROOF_TOP тоже твёрдая
# (так не страдают стоящие в крыше кабинет и тоннель: их камень остаётся камнем)
solid_all = b != airnew
run = solid_all[ROOF_TOP].copy()
for y in range(ROOF_TOP, ROOF_BOTTOM - 1, -1):
    if y < ROOF_TOP: run = run & solid_all[y]
    plate = run & (b[y] == stone_new)
    b[y][plate] = bed_new
# дно: y=0 только бедрок (вместо земли и лавы), на y=1 вместо земли (участки травы в углах) лава
def ids(*names): return np.isin(np.arange(len(newpal)), [i for i, (n, _) in enumerate(newpal) if n in names])
bed_i = lookup[key('minecraft:bedrock', {})]
lava_i = lookup[key('minecraft:lava', {'level': '0'})]
floor0 = ids('minecraft:dirt', 'minecraft:grass_block', 'minecraft:dirt_path', 'minecraft:mud', 'minecraft:lava', 'minecraft:farmland')
earth1 = ids('minecraft:dirt', 'minecraft:grass_block', 'minecraft:dirt_path', 'minecraft:farmland')
b[0][floor0[b[0]]] = bed_i
b[1][earth1[b[1]]] = lava_i
# дополняем z до кратного 16 копией последней строки
sz = (sz0 + 15) // 16 * 16; sx = (sx0 + 15) // 16 * 16
if sz != sz0: b = np.concatenate([b, np.repeat(b[:, -1:, :], sz - sz0, axis=1)], axis=1)
if sx != sx0: b = np.concatenate([b, np.repeat(b[:, :, -1:], sx - sx0, axis=2)], axis=2)

# ---- стены по периметру (зубчатые, градиент колотого сланца -> сланцевые кирпичи) ----
from scipy import ndimage
TH0 = 28; AOUT = 8; AIN = 4; PERIOD = 16
I = lambda n, p=None: lookup[key(n, p)]
AIR, BED, LAVA = airnew, I('minecraft:bedrock'), I('minecraft:lava', {'level': '0'})
if key('minecraft:cobbled_deepslate', {}) not in lookup:
    raise SystemExit('нет cobbled_deepslate в палитре')
COB, BRK = I('minecraft:cobbled_deepslate'), I('minecraft:deepslate_bricks')
nsx, nsz = sx + 2 * PAD, sz + 2 * PAD
solid0 = b != airnew
topc = np.where(solid0.any(0), (solid0 * (np.arange(sy)[:, None, None] + 1)).max(0), 0)   # z,x
Mold = topc == ROOF_TOP + 1
keepold = ndimage.binary_dilation(topc == 257, iterations=3)
# холст: поля снаружи = профиль открытой зоны (бедрок, лава, воздух, бедроковая крыша)
C = np.full((sy, nsz, nsx), AIR, dtype=np.uint16)
C[0] = BED; C[1] = LAVA; C[ROOF_BOTTOM:ROOF_TOP + 1] = BED
C[:, PAD:PAD + sz, PAD:PAD + sx] = b
M = np.zeros((nsz, nsx), bool); M[PAD:PAD + sz, PAD:PAD + sx] = Mold
keep = np.zeros((nsz, nsx), bool); keep[PAD:PAD + sz, PAD:PAD + sx] = keepold
dOut, (iz, ix) = ndimage.distance_transform_edt(~M, return_indices=True)
dIn, (jz, jx) = ndimage.distance_transform_edt(M, return_indices=True)
zz, xx = np.mgrid[0:nsz, 0:nsx]
sOut = np.where(np.abs(xx - ix) > np.abs(zz - iz), iz, ix)
sIn = np.where(np.abs(xx - jx) > np.abs(zz - jz), jz, jx)
def tri(sv, y):
    t = ((sv + (y // 20) * 5) % PERIOD) / PERIOD
    return np.abs(t * 2 - 1)
def hsh(x, y, z):
    return ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) % 1000 / 1000.0
outside = ~M
for y in range(0, ROOF_TOP + 1):
    t_out = tri(sOut, y); t_in = tri(sIn, y)
    wall = outside & (dOut <= TH0 + AOUT * t_out) & ~keep
    frac = min(1.0, y / float(ROOF_TOP)) * 0.9 + 0.05            # доля кирпичей растёт вверх
    mat = np.where(hsh(xx, y, zz) < frac, BRK, COB).astype(np.uint16)
    C[y][wall] = mat[wall]
    if 2 <= y < ROOF_BOTTOM:
        intr = M & (dIn <= AIN * t_in) & (C[y] == AIR)
        C[y][intr] = mat[intr]
# бедроковая крыша над всей схемой до верха холста (воздух -> бедрок), кроме тоннеля
tun = np.zeros((nsz, nsx), bool); tun[PAD + 0:PAD + 40, PAD + 397:PAD + 418] = True
cap = (C[ROOF_TOP + 1:] == AIR) & ~tun[None, :, :]
C[ROOF_TOP + 1:][cap] = BED
b = C
sx, sz = nsx, nsz
# точка входа: плоская площадка 3x3 (твёрдая, не лава и не бедрок) с тремя блоками воздуха над ней, ближе к (110,300) схемы
okb = np.ones(len(newpal), bool); okb[AIR] = False; okb[LAVA] = False; okb[BED] = False
best = None
for y in range(3, 200):
    ground = okb[b[y]]
    free = (b[y + 1] == AIR) & (b[y + 2] == AIR) & (b[y + 3] == AIR)
    cand = ground & free
    cand = ndimage.minimum_filter(cand.astype(np.uint8), size=3).astype(bool)
    zs_, xs_ = np.nonzero(cand)
    if len(zs_) == 0: continue
    dd = (xs_ - (ENTRY_HINT[0] + PAD)) ** 2 + (zs_ - (ENTRY_HINT[1] + PAD)) ** 2
    k = int(np.argmin(dd))
    if best is None or dd[k] < best[0]: best = (int(dd[k]), int(xs_[k]), y + 1, int(zs_[k]))
_, ex, ey, ez = best
print('walls ok; canvas', sx, sy, sz, 'entry', ex, ey, ez)

# точки спавна стражей: стоячие клетки внутри зала у стен (до 70 блоков от края) и на арене
rng = np.random.default_rng(7)
def stand_points(maxd, y0, y1, area, grid):
    out, seen = [], set()
    for y in range(y0, y1):
        ground = okb[b[y]] & (b[y + 1] == AIR) & (b[y + 2] == AIR) & (b[y + 3] == AIR) & area
        zs_, xs_ = np.nonzero(ground)
        for z_, x_ in zip(zs_.tolist(), xs_.tolist()):
            k = (x_ // grid, z_ // grid, y // 4)
            if k not in seen:
                seen.add(k); out.append((x_, y + 1, z_))
    return out
perim = stand_points(70, 2, ROOF_BOTTOM - 2, M & (dIn <= 70), 5)
acx, acz = layout['arena'][0], layout['arena'][2]
arena_area = ((xx - acx) ** 2 + (zz - acz) ** 2) <= 55 ** 2
ay = layout['arena'][1]
arena = stand_points(55, ay - 5, ay + 3, arena_area & M, 4)
if len(perim) > 30000:
    idx = rng.choice(len(perim), 30000, replace=False); perim = [perim[i] for i in sorted(idx)]
print('spawn points: perimeter', len(perim), 'arena', len(arena))
w = bytearray(b'PGT1')
w += struct.pack('>7i', sx, sy, sz, ex, ey, ez, len(newpal))
def utf(s): e = s.encode(); return struct.pack('>H', len(e)) + e
for name, props in newpal:
    w += utf(name) + bytes([len(props)])
    for k, v in props.items(): w += utf(k) + utf(str(v))
gx, gz = sx // 16, sz // 16
w += struct.pack('>2i', gx, gz)
total = 0
for cz in range(gz):
    for cx in range(gx):
        blk = b[:, cz*16:cz*16+16, cx*16:cx*16+16].reshape(-1)
        raw = (blk & 255).astype(np.uint8).tobytes() + (blk >> 8).astype(np.uint8).tobytes()
        z = zlib.compress(raw, 9); total += len(z)
        w += struct.pack('>i', len(z)) + z
for lst in (perim, arena):
    w += struct.pack('>i', len(lst))
    for x_, y_, z_ in lst: w += struct.pack('>3i', x_, y_, z_)
open(out, 'wb').write(bytes(w))
write_layout(layout_out, layout)
print('layout ->', layout_out)
print('bytes', len(w))
