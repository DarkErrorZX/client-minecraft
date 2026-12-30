"""Deseneaza texturile cosmeticelor: atlasul modelelor si pelerinele (cu cadre). Folosire: python3 -I tools/make_cosmetics.py"""
import math, os, random
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/mayacraft/textures/cosmetice/')
os.makedirs(OUT, exist_ok=True)
clamp = lambda v: max(0, min(255, int(v)))
mix = lambda a, b, k: tuple(a[i] + (b[i] - a[i]) * max(0, min(1, k)) for i in range(3))


def noise(x, y, s=0):
    n = math.sin(x * 12.9898 + y * 78.233 + s * 37.719) * 43758.5453
    return n - math.floor(n)


# ---------- atlas: 8 materiale gri (culoarea o pune jocul), desene mici si aripi ----------
atlas = Image.new('RGBA', (128, 128), (0, 0, 0, 0))
P = atlas.load()


def tile(i, f):
    for y in range(16):
        for x in range(16):
            v = clamp(f(x, y))
            P[i * 16 + x, y] = (v, v, v, 255)


tile(0, lambda x, y: 238 + 12 * noise(x, y) - y * 1.2)                                             # neted
tile(1, lambda x, y: 216 + (18 if (x + y) % 2 else 0) + 12 * noise(x // 2, y // 2, 1) - y)          # panza
tile(2, lambda x, y: 190 + 60 * noise(x, y // 3, 2) - y)                                            # blana
tile(3, lambda x, y: 250 - abs(x - 4) * 7 - y * 2 + (20 if (x + y) % 11 == 0 else 0))               # metal
tile(4, lambda x, y: 205 + 30 * math.sin(y * 1.7 + noise(x // 5, y, 3)) + 12 * noise(x, y, 4))      # lemn
tile(5, lambda x, y: 255 - 3 * max(abs(x - 7.5), abs(y - 7.5)))                                     # lumina
tile(6, lambda x, y: 175 + (60 if (x % 4 + (y % 4)) < 3 else 25 if (x % 4 + (y % 4)) < 5 else 0))   # solzi
tile(7, lambda x, y: 170 + 85 * (((x + y) // 4) % 2) * 0.6 + 30 * noise((x - y) // 3, 0, 5))        # cristal

ART = {
    'inima': ['................', '..####....####..', '.#++++#..#++++#.', '#+oo+++##++++++#', '#+o++++++++++++#', '#++++++++++++++#', '#++++++++++++++#', '.#++++++++++++#.',
              '..#++++++++++#..', '...#++++++++#...', '....#++++++#....', '.....#++++#.....', '......#++#......', '.......##.......', '................', '................'],
    'stea': ['.......##.......', '.......##.......', '......#++#......', '......#++#......', '.....#++++#.....', '######++++######', '#++++oo+++++++#.', '.##+++o+++++##..',
             '...#+++++++#....', '...#+++++++#....', '..#+++++++++#...', '..#+++###+++#...', '.#+++#...#+++#..', '.#+##.....##+#..', '.##.........##..', '................'],
    'fulg': ['.......o........', '....o..o..o.....', '.....o.o.o......', '......ooo.......', '.o.....o.....o..', '..o....o....o...', '...oo..o..oo....', 'oooooooooooooooo',
             '...oo..o..oo....', '..o....o....o...', '.o.....o.....o..', '......ooo.......', '.....o.o.o......', '....o..o..o.....', '.......o........', '................'],
}
SH = {'#': 150, '+': 225, 'o': 255}
for i, n in enumerate(['inima', 'stea', 'fulg']):
    for y, r in enumerate(ART[n]):
        for x, ch in enumerate(r):
            if ch != '.':
                P[i * 16 + x, 16 + y] = (SH[ch],) * 3 + (255,)
for f in range(4):  # flacara, 4 cadre
    for y in range(16):
        for x in range(16):
            h = 13 * (1 - abs(x - 7.5) / 7) + 3 * math.sin(x * 1.9 + f * math.pi / 2) + (2.5 * noise(x, f, 6))
            up = 15 - y
            if up < h:
                c = mix((255, 244, 170), (255, 150, 30), up / max(1, h) * 1.4) if up < h * 0.6 else mix((255, 150, 30), (214, 50, 20), (up / h - 0.6) * 2.5)
                P[(3 + f) * 16 + x, 16 + y] = tuple(map(clamp, c)) + (255,)
for x, y in [(8, 8)] + [(8 + d * s, 8) for d in range(1, 5) for s in (1, -1)] + [(8, 8 + d * s) for d in range(1, 5) for s in (1, -1)]:  # scanteie
    P[112 + x, 16 + y] = (255, 255, 255, 255)
for i in range(8):  # rune
    rnd = random.Random(70 + i)
    pts = [(rnd.randint(1, 3) * 4 - 1, rnd.randint(0, 3) * 4 + 1) for _ in range(5)]
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        for (xa, ya, xb, yb) in ((x0, y0, x1, y0), (x1, y0, x1, y1)):
            for k in range(max(abs(xb - xa), abs(yb - ya)) + 1):
                x = xa + (k if xb > xa else -k if xb < xa else 0)
                y = ya + (k if yb > ya else -k if yb < ya else 0)
                for a, b in ((0, 0), (1, 0), (0, 1), (1, 1)):
                    P[i * 16 + min(15, x + a), 32 + min(15, y + b)] = (255, 255, 255, 255)


def wing(ox, inside, paint):
    """32x32, radacina in coltul din stanga, la mijloc-sus."""
    m = [[inside(x, y) for x in range(32)] for y in range(32)]
    for y in range(32):
        for x in range(32):
            if m[y][x]:
                edge = any(not (0 <= x + a < 32 and 0 <= y + b < 32) or not m[y + b][x + a] for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                P[ox + x, 64 + y] = tuple(map(clamp, paint(x, y, edge))) + (255,)


def membrane(x, y, tips, top):
    """Aripa cu membrana intre degete: sub linia de sus si deasupra arcelor dintre varfuri."""
    if y < top(x):
        return False
    for (x0, y0), (x1, y1) in zip(tips, tips[1:]):
        if x0 <= x <= x1:
            k = (x - x0) / (x1 - x0)
            return y <= y0 + (y1 - y0) * k - 5 * math.sin(k * math.pi)
    return False


bat_tips = [(0, 24), (10, 30), (20, 27), (31, 14)]
top = lambda x: 12 - 11 * math.sin(min(1, x / 13) * math.pi / 2) + max(0, x - 13) * 0.55


def ribs(x, y, tips, root=(12, 2)):
    d = 99
    for tx, ty in tips:
        ax, ay = tx - root[0], ty - root[1]
        k = max(0, min(1, ((x - root[0]) * ax + (y - root[1]) * ay) / (ax * ax + ay * ay)))
        d = min(d, math.hypot(x - root[0] - ax * k, y - root[1] - ay * k))
    return d


wing(0, lambda x, y: membrane(x, y, bat_tips, top),
     lambda x, y, e: (38, 26, 44) if e or y < top(x) + 2 else (66, 42, 72) if ribs(x, y, bat_tips) < 0.8 else mix((112, 52, 96), (70, 34, 70), y / 30 + 0.2 * noise(x, y)))
wing(32, lambda x, y: membrane(x, y, bat_tips, top),
     lambda x, y, e: (28, 24, 36) if e or y < top(x) + 2 else (60, 50, 74) if ribs(x, y, bat_tips) < 0.9 else mix((146, 60, 214), (52, 22, 92), math.hypot(x - 12, y - 2) / 30 + 0.15 * noise(x, y)))


def fly(x, y):
    a = ((x - 14) / 15.5) ** 2 + ((y - 9 + (x - 14) * 0.25) / 9) ** 2 < 1 and x > 0
    b = ((x - 10) / 10.5) ** 2 + ((y - 23) / 8) ** 2 < 1
    return a or b


def flyc(x, y, e):
    if e or abs(math.sin(math.atan2(y - 14, x + 2) * 7)) < 0.16:
        return 34, 26, 48
    if math.hypot(x - 21, y - 7) < 2.6 or math.hypot(x - 13, y - 24) < 2.3:
        return 255, 240, 170
    return mix((90, 220, 255), (236, 90, 200), x / 30 + 0.12 * noise(x, y)) if y < 17 else mix((255, 170, 90), (236, 80, 170), x / 20)


wing(64, fly, flyc)
atlas.save(OUT + 'modele.png', optimize=True)

# ---------- pelerine: 128x64 (dublu fata de joc), fata mare 20x32 ----------
W, H = 20, 32


def cape(name, frames, paint, dark):
    for f in range(frames):
        k = f / frames
        im = Image.new('RGB', (128, 64), tuple(map(clamp, dark)))
        px = im.load()
        face = [[tuple(map(clamp, paint(x, y, k))) for x in range(W)] for y in range(H)]
        for y in range(H):
            for x in range(W):
                c = face[y][x]
                px[2 + x, 2 + y] = c                      # afara
                px[24 + x, 2 + y] = tuple(v * 5 // 10 for v in c)  # captuseala
            for s in range(2):
                px[s, 2 + y] = tuple(v * 7 // 10 for v in face[y][0])
                px[22 + s, 2 + y] = tuple(v * 7 // 10 for v in face[y][W - 1])
        for x in range(W):
            for s in range(2):
                px[2 + x, s] = face[0][x]
                px[22 + x, s] = face[H - 1][x]
        for y in range(44):                               # zona de elytra
            for x in range(48):
                px[44 + x, y] = face[int(y * H / 44)][x % W]
        im = im.convert('RGBA')
        im.save(OUT + (f'pelerina_{name}_{f}.png' if frames > 1 else f'pelerina_{name}.png'), optimize=True)


TAU = 2 * math.pi
border = lambda x, y: x == 0 or x == W - 1 or y == H - 1

M = ['#.......#', '##.....##', '###...###', '####.####', '#########', '##.###.##', '##..#..##', '##.....##', '##.....##', '##.....##']


def maya(x, y, k):
    if border(x, y): return 255, 206, 110
    if 0 <= y - 8 < 10 and 0 <= (x - 5.5) < 9 and M[y - 8][int(x - 5.5)] == '#': return mix((255, 240, 180), (240, 160, 60), (y - 8) / 9)
    if y in (22, 24) and 4 <= x <= 15: return 255, 206, 110
    return mix((44, 60, 104), (20, 26, 52), y / H + 0.12 * noise(x, y))


def tricolor(x, y, k):
    c = [(0, 48, 150), (252, 212, 32), (206, 20, 44)][min(2, x * 3 // W)]
    return mix(c, (0, 0, 0), 0.10 * math.sin(x * 1.3) + 0.12 * y / H + 0.06 * noise(x, y))


def regala(x, y, k):
    if y > H - 5: return (250, 248, 240) if not ((x + y) % 5 == 0 and y % 2) else (40, 34, 40)
    if y < 3: return 255, 214, 100
    if x in (0, W - 1): return 236, 178, 60
    if (x % 6 in (2, 3)) and (y % 8 in (3, 6)) or (y % 8 in (4, 5) and 1 <= x % 6 <= 4): return 250, 196, 80
    return mix((150, 22, 44), (92, 10, 30), y / H)


def ninsoare(x, y, k):
    for i in range(16):
        fx, s, l = noise(i, 1) * W, noise(i, 2) * H, 1 + i % 2
        if int(fx + 1.2 * math.sin(TAU * (k + noise(i, 3)))) % W == x and int(s + k * H * l) % H == y: return 255, 255, 255
    if y > 26 + 1.5 * math.sin(x * 0.7): return mix((236, 246, 255), (190, 214, 240), (y - 26) / 6)
    if y > 15 and abs((x % 10) - 5) < (y - 15) * 0.45 and y < 28: return mix((30, 92, 84), (18, 56, 62), noise(x, y))
    return mix((26, 44, 96), (84, 130, 190), y / H)


def petale(x, y, k):
    for i in range(13):
        a = noise(i, 7) * H + k * H
        fx = noise(i, 8) * W + 2.5 * math.sin(TAU * (k + noise(i, 9)))
        if abs((x - fx) % W) < 1.6 and int(a) % H == y or int(fx) % W == x and int(a + 1) % H == y: return 255, 190 + 40 * noise(i, 4), 222
    if x + (y * 0.4) < 7 + math.sin(y) and y < 13: return mix((255, 160, 200), (232, 104, 160), noise(x // 2, y // 2))
    if abs(x - 3 - y * 0.06) < 1.2: return 84, 50, 52
    return mix((92, 62, 122), (244, 164, 178), y / H)


def ocean(x, y, k):
    if y < 6: return mix((120, 210, 240), (230, 250, 250), y / 6)
    w = math.sin(TAU * (x / W + k)) * 1.5 + math.sin(TAU * (2 * x / W - k)) * 0.8
    d = y - 8 - w
    if d < 0: return mix((120, 210, 240), (230, 250, 250), y / 6)
    if d < 1.4: return 245, 255, 255
    ca = math.sin(TAU * (x / 10 + k) + y * 0.8) * math.sin(TAU * (x / 20 - k) - y * 0.5)
    if ca > 0.72: return 120, 236, 240
    for i in range(6):
        if int(noise(i, 5) * W) == x and int(noise(i, 6) * 24 - k * 24) % 24 + 8 == y: return 200, 250, 255
    return mix((22, 148, 190), (10, 40, 96), d / 22)


def lava(x, y, k):
    v = math.sin(TAU * (x / W * 2 + k) + y * 0.45) + math.sin(TAU * (y / H * 2 - k) + x * 0.6) + 0.7 * math.sin((x + y) * 0.7 + TAU * k)
    if v > 1.5: return 255, 240, 150
    if v > 0.75: return 255, 164, 40
    if v > 0.1: return 226, 74, 18
    return mix((92, 24, 22), (44, 16, 22), noise(x, y))


def aurora(x, y, k):
    base = mix((8, 12, 40), (22, 44, 70), y / H)
    for i, c in enumerate([(70, 255, 170), (90, 200, 255), (190, 100, 255)]):
        mid = 7 + i * 5 + 3 * math.sin(TAU * (x / W + k + i / 3))
        d = y - mid
        g = math.exp(-d * d / 3) if d < 0 else math.exp(-d / 5)
        base = mix(base, c, 0.75 * g * (0.65 + 0.35 * math.sin(TAU * (2 * x / W - k) + i)))
    if noise(x, y, 11) > 0.965 and y < 24: return mix(base, (255, 255, 255), 0.5 + 0.5 * math.sin(TAU * (k + noise(x, y))))
    if y > 27 - 2.5 * abs(math.sin(x * 0.55)): return 6, 10, 24
    return base


def galaxie(x, y, k):
    dx, dy = x - 9.5, (y - 15.5) * 0.8
    r = math.hypot(dx, dy)
    s = math.sin(2 * math.atan2(dy, dx) - r * 0.75 + TAU * k)
    c = mix((10, 8, 30), (96, 40, 160), max(0, s) * math.exp(-r / 9) * 1.5)
    c = mix(c, (90, 170, 255), max(0, s - 0.6) * math.exp(-r / 12) * 1.6)
    c = mix(c, (255, 244, 214), math.exp(-r * r / 5))
    if noise(x, y, 12) > 0.955: c = mix(c, (255, 255, 255), 0.55 + 0.45 * math.sin(TAU * (k + noise(x, y, 3))))
    return c


def cod(x, y, k):
    if x % 2: return 4, 14, 8
    d = (k * H * (1 + (x // 2) % 2) + noise(x, 0) * H - y) % H
    if noise(x, y, int(k * 12) % 3) < 0.2: return 4, 14, 8
    return (214, 255, 224) if d < 1 else mix((40, 240, 110), (4, 30, 14), d / 15)


def fulger(x, y, k):
    f = int(k * 12)
    base = mix((36, 40, 62), (70, 78, 108), 0.5 + 0.5 * math.sin(x * 0.6 + TAU * k) * math.sin(y * 0.5)) if y < 11 else mix((30, 32, 56), (16, 18, 38), y / H)
    if f % 6 in (0, 1, 3):
        bx, seed = 10, f // 6
        for yy in range(9, y + 1): bx += (noise(yy // 2, seed, 13) - 0.5) * 3.4
        if y >= 9 and abs(x - bx) < 1: return (255, 255, 235) if f % 6 != 1 else (150, 170, 255)
        if y >= 9 and abs(x - bx) < 2.4: return 110, 120, 230
        return mix(base, (130, 140, 220), 0.25)
    return base


def portal(x, y, k):
    c = mix((8, 14, 26), (14, 40, 50), noise(x // 3, y // 3))
    for l in range(3):
        n = noise(x + 7 * l, (y - int(k * H) * (1 if l else 2)) % H, 20 + l)
        if n > 0.93: return [(120, 255, 220), (70, 170, 190), (180, 120, 240)][l]
    return c


cape('maya', 1, maya, (20, 26, 52)); cape('tricolor', 1, tricolor, (0, 48, 150)); cape('regala', 1, regala, (92, 10, 30))
for n, fn, d in [('ninsoare', ninsoare, (26, 44, 96)), ('petale', petale, (92, 62, 122)), ('ocean', ocean, (10, 40, 96)), ('lava', lava, (44, 16, 22)), ('aurora', aurora, (8, 12, 40)),
                 ('galaxie', galaxie, (10, 8, 30)), ('cod', cod, (4, 14, 8)), ('fulger', fulger, (16, 18, 38)), ('portal', portal, (8, 14, 26))]:
    cape(n, 16 if n != 'fulger' else 12, fn, d)


# ---------- dulapul: rame 24x24, in culorile dulapului din OR ----------
def frame(name, out, hi, lo, fill, studs=None):
    im = Image.new('RGBA', (24, 24))
    q = im.load()
    for y in range(24):
        for x in range(24):
            e = min(x, y, 23 - x, 23 - y)
            c = out if e == 0 else (hi if x + y < 23 else lo) if e == 1 else mix(fill, out, 0.35) if e == 2 and (y == 2 or x == 2) else fill
            q[x, y] = tuple(map(clamp, c)) + (255,)
    for x, y in ((0, 0), (23, 0), (0, 23), (23, 23)): q[x, y] = (0, 0, 0, 0)
    if studs:
        for x, y in ((2, 2), (21, 2), (2, 21), (21, 21)): q[x, y] = studs + (255,)
    im.save(OUT + name + '.png', optimize=True)


frame('dulap', (43, 20, 14), (178, 98, 52), (96, 46, 28), (112, 56, 34), (255, 206, 110))
frame('raft', (54, 26, 18), (84, 42, 26), (150, 82, 46), (70, 34, 24))
frame('raft_sub', (54, 26, 18), (206, 124, 66), (150, 82, 46), (92, 46, 30))
frame('raft_ales', (62, 36, 10), (255, 226, 140), (236, 168, 62), (104, 58, 30), (255, 244, 200))
print(len(os.listdir(OUT)), 'fisiere', sum(os.path.getsize(OUT + f) for f in os.listdir(OUT)) // 1024, 'KB')

# ---------- desenele Origin Realms alese in catalog, intr-un singur atlas. Folderul pachetului se da ca argument si nu sta in repo. ----------
import sys
if len(sys.argv) > 1:
    import glob
    src = {}
    for d in ('interfata', 'decoratiuni', 'plante', 'iteme', 'unelte-si-arme', 'mobi-iconite'):  # ultimul castiga la nume egale
        for f in glob.glob(os.path.join(sys.argv[1], d, '*.png')):
            src[d + '/' + os.path.basename(f)[:-4]] = f
    CAT = os.path.join(OUT, '../../cosmetice/')
    want = []

    def exact(f):
        im = Image.open(f).convert('RGBA')
        return im.resize((16, 16), 0).resize(im.size, 0).tobytes() == im.tobytes()

    for line in open(CAT + 'catalog.txt', encoding='utf-8'):
        c = [x.strip() for x in line.split('|')]
        if line.startswith('#') or len(c) < 6 or c[5].split()[0] in ('pelerina', 'model'): continue
        kind, *names = c[5].split()
        dirs = ['mobi-iconite', 'iteme', 'unelte-si-arme'] if kind in ('cub', 'fluture', 'masca', 'cap', 'balon') or names[0] == 'butterfly' else ['unelte-si-arme'] if kind in ('arma', 'scut') else ['plante', 'iteme'] if kind == 'cruce' else ['iteme', 'unelte-si-arme']
        for n in names:
            f = next((src[d + '/' + n] for d in dirs if d + '/' + n in src and exact(src[d + '/' + n])), None)
            if not f: print('lipseste', kind, n); continue
            if n not in [w[0] for w in want]: want.append((n, f))
    for r in ('common', 'rare', 'epic', 'legendary', 'limited'):
        for t in ('hat', 'back', 'balloon', 'hand', 'gesture'):
            want.append((f'{r}_{t}_token', src[f'iteme/{r}_{t}_token']))
    assert len(want) <= 1024
    sheet = Image.new('RGBA', (512, 512), (0, 0, 0, 0))
    for i, (n, f) in enumerate(want):
        im = Image.open(f).convert('RGBA')
        a = im.resize((16, 16), 0)
        a.putalpha(a.getchannel('A').point(lambda v: 255 if v > 100 else 0))
        sheet.paste(a, (i % 32 * 16, i // 32 * 16))
    sheet.save(OUT + 'or.png', optimize=True)
    open(CAT + 'or.txt', 'w').write('\n'.join(n for n, _ in want) + '\n')
    print(len(want), 'desene OR')
