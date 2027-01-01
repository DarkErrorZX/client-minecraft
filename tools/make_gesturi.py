"""Gesturile: animatiile Cryx' Emotes Pack (de Cryxow) si cateva ale noastre, plus emoji-urile OR.

python3 -I tools/make_gesturi.py <folder cu *.bbmodel> <folder cu emojis.png si emojis2.png>

Scrie cosmetice/gesturi.bin (20 de cadre pe secunda) si textures/cosmetice/emoji.png.
Unghiurile si mutarile raman ca in Blockbench: x, y, z in grade si in pixeli.
"""
import json, math, struct, sys
import numpy as np
from PIL import Image

OUT = 'src/main/resources/assets/mayacraft/'
BONES = ['player_root', 'hip', 'head', 'right_arm', 'left_arm', 'right_leg', 'left_leg']
FPS = 20
sin, cos, pi = math.sin, math.cos, math.pi


def value(keys, t):
    """Curba Blockbench: treapta, dreapta sau catmull-rom."""
    pt = lambda k, i: [float(k['data_points'][i].get(c) or 0) for c in 'xyz']
    if t <= keys[0]['time']: return pt(keys[0], 0)
    if t >= keys[-1]['time']: return pt(keys[-1], -1)
    i = max(n for n, k in enumerate(keys) if k['time'] <= t)
    a, b = keys[i], keys[i + 1]
    p1, p2 = pt(a, -1), pt(b, 0)
    if a['interpolation'] == 'step': return p1
    u = (t - a['time']) / (b['time'] - a['time'])
    if 'catmullrom' not in (a['interpolation'], b['interpolation']):
        return [x + (y - x) * u for x, y in zip(p1, p2)]
    p0 = pt(keys[i - 1], -1) if i else p1
    p3 = pt(keys[i + 2], 0) if i + 2 < len(keys) else p2
    return [.5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u * u + (3 * b - a - 3 * c + d) * u ** 3) for a, b, c, d in zip(p0, p1, p2, p3)]


def cryx(folder, name):
    a = json.load(open(f'{folder}/{name}.bbmodel'))['animations'][0]
    tracks = {}
    for v in a['animators'].values():
        for ch in ('rotation', 'position'):
            keys = sorted((k for k in v['keyframes'] if k['channel'] == ch), key=lambda k: k['time'])
            if keys: tracks[v['name'], ch] = keys
    n = max(2, round(a['length'] * FPS) + 1)
    return a['length'], {b: [value(tracks[b, 'rotation'], a['length'] * i / (n - 1)) if (b, 'rotation') in tracks else [0, 0, 0] for i in range(n)] for b in BONES if (b, 'rotation') in tracks or (b, 'position') in tracks}, \
        {b: [value(tracks[b, 'position'], a['length'] * i / (n - 1)) if (b, 'position') in tracks else [0, 0, 0] for i in range(n)] for b in BONES if (b, 'rotation') in tracks or (b, 'position') in tracks}


def matrix(r):
    x, y, z = -math.radians(r[0]), -math.radians(r[1]), math.radians(r[2])
    rx = np.array([[1, 0, 0], [0, cos(x), -sin(x)], [0, sin(x), cos(x)]])
    ry = np.array([[cos(y), 0, sin(y)], [0, 1, 0], [-sin(y), 0, cos(y)]])
    rz = np.array([[cos(z), -sin(z), 0], [sin(z), cos(z), 0], [0, 0, 1]])
    return rz @ ry @ rx


def angles(m, near):
    """Inversul lui matrix(), cat mai aproape de cadrul dinainte."""
    y = math.asin(max(-1, min(1, -m[2, 0])))
    x, z = math.atan2(m[2, 1], m[2, 2]), math.atan2(m[1, 0], m[0, 0])
    best = None
    for a, b, c in ((x, y, z), (x + pi, pi - y, z + pi)):
        r = [n + (v - n + 180) % 360 - 180 for v, n in zip((-math.degrees(a), -math.degrees(b), math.degrees(c)), near)]
        d = sum(abs(v - n) for v, n in zip(r, near))
        if best is None or d < best[0]: best = d, r
    return best[1]


def attach(rot, pos):
    """La Cryx picioarele nu tin de sold; la noi soldul misca tot corpul, deci le trecem in spatiul lui."""
    if 'hip' not in rot: return
    n = len(rot['hip'])
    side = lambda p: np.array([-p[0], p[1], p[2]], float)
    for leg, x in (('right_leg', 1.875), ('left_leg', -1.875)):
        r0, p0 = rot.get(leg, [[0, 0, 0]] * n), pos.get(leg, [[0, 0, 0]] * n)
        r1, p1, near = [], [], [0, 0, 0]
        for i in range(n):
            h = matrix(rot['hip'][i])
            near = angles(h.T @ matrix(r0[i]), near)
            r1.append(near)
            off = np.array([x, 0, 0])
            p1.append(side(h.T @ (side(p0[i]) + off - side(pos['hip'][i])) - off))
        rot[leg], pos[leg] = r1, p1


ease = lambda u: (lambda v: v * v * (3 - 2 * v))(min(1, max(0, u)))


def tweak(name, length, rot, pos):
    """Ce nu se vedea in joc: miscari prea mici sau prea scurte."""
    n = len(next(iter(rot.values())))
    at = lambda i: length * i / (n - 1)
    if name == 'look':
        for i in range(n): rot['head'][i] = [-30, 50 * sin(2 * pi * at(i) / length), 0]
    if name == 'float':
        # Se ridica de la pamant si se leagana cat pluteste.
        pos['player_root'] = [[0, (11 + 1.5 * sin(2 * pi * at(i) / 2)) * ease(at(i) / 1.4) * (1 - ease((at(i) - length + 1.6) / 1.4)), 0] for i in range(n)]
        rot['player_root'] = [[0, 0, 0]] * n
    if name in ('dab', 'dabplus'):
        # Poza se tine o secunda.
        away = lambda i: sum(abs(a - b) for arm in ('right_arm', 'left_arm') for a, b in zip(rot[arm][i], rot[arm][0]))
        top = max(range(n), key=away)
        for t in (rot, pos):
            for b in t: t[b] = t[b][:top] + [t[b][top]] * FPS + t[b][top:]
        length += length * FPS / (n - 1)
    return length, rot, pos


# Ale noastre: bone -> (rotatie, mutare). x negativ la brat = in fata; z: dreapta +, stanga - = in lateral.
def clap(t):
    y = 20 + 20 * cos(2 * pi * t / .4)
    return {'right_arm': ((-78, -38 + y, 0),), 'left_arm': ((-78, 38 - y, 0),), 'head': ((6 + 3 * cos(2 * pi * t / .4), 0, 0),)}


def kiss(t):
    a, b = ease(t / .35), ease((t - .7) / .4)
    return {'right_arm': ((-128 * a + 48 * b, -38 * a + 48 * b, 0),), 'head': ((-6 * a + 12 * b, 0, 6 * a - 6 * b),), 'hip': ((8 * b, 0, 0),), 'right_leg': ((-8 * b, 0, 0),), 'left_leg': ((-8 * b, 0, 0),)}


def yes(t):
    u = sin(pi * min(1, t / 1.8)) ** .5
    k = .5 - .5 * cos(2 * pi * t / .6)
    return {'head': ((-8 * u + 42 * k * u, 0, 0),), 'hip': ((5 * k * u, 0, 0),), 'right_leg': ((-5 * k * u, 0, 0),), 'left_leg': ((-5 * k * u, 0, 0),)}


def no(t):
    u = sin(pi * min(1, t / 1.8)) ** .5
    k = sin(2 * pi * t / .6)
    return {'head': ((6 * u, 46 * k * u, 0),), 'right_arm': ((-62 * u, -42 * u + 8 * k * u, 0),), 'left_arm': ((-62 * u, 42 * u + 8 * k * u, 0),)}


def sit(t):
    s = sin(2 * pi * t / 4)
    return {'player_root': ((0, 0, 0), (0, -9.4, 0)), 'right_leg': ((-86, 14, 4),), 'left_leg': ((-86, -14, -4),), 'right_arm': ((22, 0, 14),), 'left_arm': ((22, 0, -14),),
            'hip': ((-6 + s, 0, 0),), 'head': ((4 + 2 * s, 8 * sin(2 * pi * t / 8), 0),)}


def lie(t):
    s = sin(2 * pi * t / 4)
    return {'player_root': ((-90, 0, 0), (0, 2, -14)), 'right_arm': ((-170, 0, -38 + s),), 'left_arm': ((-170, 0, 38 - s),), 'left_leg': ((0, 0, -8),), 'right_leg': ((-14 - 6 * sin(2 * pi * t / 2), 0, 6),), 'head': ((14 + 2 * s, 0, 0),)}


def jacks(t):
    u = .5 - .5 * cos(2 * pi * t / .8)
    return {'player_root': ((0, 0, 0), (0, 3 * abs(sin(2 * pi * t / .8)), 0)), 'right_arm': ((0, 0, 8 + 150 * u),), 'left_arm': ((0, 0, -8 - 150 * u),), 'right_leg': ((0, 0, 26 * u),), 'left_leg': ((0, 0, -26 * u),)}


def pushups(t):
    u = .5 - .5 * cos(2 * pi * t / 1.4)
    a = 63 + 18 * u
    return {'player_root': ((a, 0, 0), (0, 1.5, 12)), 'right_arm': ((-a - 4, 0, 8 + 34 * u),), 'left_arm': ((-a - 4, 0, -8 - 34 * u),), 'head': ((-30, 0, 0),)}


def cartwheel(t):
    u = ease(t / 1.2)
    k = ease(t / .25) * (1 - ease((t - 1.1) / .3))
    return {'player_root': ((0, 0, 0), (0, 0, 0)), 'hip': ((0, 0, 360 * u), (0, 5 * sin(pi * u), 0)), 'right_arm': ((0, 0, 160 * k),), 'left_arm': ((0, 0, -160 * k),), 'right_leg': ((0, 0, 38 * k),), 'left_leg': ((0, 0, -38 * k),)}


OWN = {'yes': (1.8, yes), 'no': (1.8, no), 'clap': (1.2, clap), 'kiss': (1.6, kiss), 'sit': (8, sit), 'lie': (4, lie), 'jacks': (.8, jacks), 'pushups': (1.4, pushups), 'cartwheel': (1.4, cartwheel)}


def own(name):
    length, f = OWN[name]
    n = round(length * FPS) + 1
    frames = [f(length * i / (n - 1)) for i in range(n)]
    return length, {b: [x[b][0] for x in frames] for b in BONES if b in frames[0]}, {b: [x[b][1] if len(x[b]) > 1 else (0, 0, 0) for x in frames] for b in BONES if b in frames[0]}


def main():
    folder, emojis = sys.argv[1:]
    rows = [[c.strip() for c in l.split('|')] for l in open(OUT + 'cosmetice/gesturi.txt') if l.strip() and l[0] != '#']
    out = bytearray()
    moves = [r for r in rows if r[1] != 'emoji']
    out += struct.pack('>H', len(moves))
    for r in moves:
        length, rot, pos = own(r[0]) if r[1] == 'maya' else cryx(folder, r[4])
        if r[1] == 'cryx': attach(rot, pos)
        length, rot, pos = tweak(r[0], length, rot, pos)
        n = len(next(iter(rot.values())))
        out += struct.pack('>HHB', round(length * 1000), n, sum(1 << BONES.index(b) for b in rot))
        for b in BONES:
            if b in rot:
                for i in range(n):
                    out += struct.pack('>6h', *(round(x * 10) for x in rot[b][i]), *(round(x * 100) for x in pos[b][i]))
    open(OUT + 'cosmetice/gesturi.bin', 'wb').write(out)
    small = [Image.open(f'{emojis}/{f}.png').convert('RGBA') for f in ('emojis', 'emojis2')]
    small = [i.resize((50, 210), 0) for i in small]
    faces = [r for r in rows if r[1] == 'emoji']
    sheet = Image.new('RGBA', (96, 48))
    for n, r in enumerate(faces):
        s, x, y = map(int, r[4].split(','))
        e = small[s].crop((x * 10, y * 10, x * 10 + 10, y * 10 + 10))
        sheet.paste(e, (n % 8 * 12 + 1, n // 8 * 12 + 1))
    sheet.save(OUT + 'textures/cosmetice/emoji.png')
    print(len(moves), 'gesturi,', len(faces), 'emoji,', len(out), 'octeti')


main()
