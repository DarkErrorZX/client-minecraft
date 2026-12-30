#!/usr/bin/env python3
"""Citeste modelele de cosmetice (JSON de Minecraft) din pachetul Origin Realms. Pachetul nu sta in repo; se foloseste cu acordul lor."""
import json, math, os
from functools import reduce
from PIL import Image

SUB = 'assets/minecraft/'
FACES = {  # indicii (x, y, z): 0 = from, 1 = to, in ordinea din FaceInfo
    'down': ((0, 0, 1), (0, 0, 0), (1, 0, 0), (1, 0, 1)), 'up': ((0, 1, 0), (0, 1, 1), (1, 1, 1), (1, 1, 0)),
    'north': ((1, 1, 0), (1, 0, 0), (0, 0, 0), (0, 1, 0)), 'south': ((0, 1, 1), (0, 0, 1), (1, 0, 1), (1, 1, 1)),
    'west': ((0, 1, 0), (0, 0, 0), (0, 0, 1), (0, 1, 1)), 'east': ((1, 1, 1), (1, 0, 1), (1, 0, 0), (1, 1, 0))}


def rot(p, axis, deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a); x, y, z = p
    return (x, y * c - z * s, y * s + z * c) if axis == 'x' else (x * c + z * s, y, z * c - x * s) if axis == 'y' else (x * c - y * s, x * s + y * c, z)


def rotxyz(p, r):  # ca Quaternionf.rotationXYZ: intai z, apoi y, apoi x
    return rot(rot(rot(p, 'z', r[2]), 'y', r[1]), 'x', r[0])


class Texture:
    def __init__(self, path):
        self.im = Image.open(path).convert('RGBA')
        w, h = self.im.size
        self.w, self.h, self.seq, self.tick = w, h, [0], 1
        if os.path.exists(path + '.mcmeta'):
            a = json.load(open(path + '.mcmeta')).get('animation')
            if a is not None:
                self.w = int(a.get('width', min(w, h) if 'height' not in a else w))
                self.h = int(a.get('height', min(w, h)))
                n = (h // self.h) * (w // self.w)
                t = max(1, int(a.get('frametime', 1)))
                fr = [(int(f), t) if not isinstance(f, dict) else (int(f['index']), max(1, int(f.get('time', t)))) for f in a.get('frames', range(n))]
                fr = [(i, d) for i, d in fr if i < n] or [(0, 1)]
                self.tick = reduce(math.gcd, [d for _, d in fr])
                self.seq = [i for i, d in fr for _ in range(d // self.tick)]
                while len(self.seq) > 250:
                    self.seq = self.seq[::2]; self.tick *= 2
        used = sorted(set(self.seq))
        cols = w // self.w
        strip = Image.new('RGBA', (self.w, self.h * len(used)))
        for k, i in enumerate(used):
            strip.paste(self.im.crop((i % cols * self.w, i // cols * self.h, i % cols * self.w + self.w, i // cols * self.h + self.h)), (0, k * self.h))
        self.strip, self.seq = strip, [used.index(i) for i in self.seq]


def load(root, name):
    """name: calea fara .json, fata de models/. Intoarce (fete, texturi, display); fata = (4 varfuri, 4 uv in 0..1, textura, tint, numarul elementului)."""
    m = json.load(open(os.path.join(root, SUB, 'models', name + '.json')))
    tex, faces = [], []
    names = m.get('textures', {})
    keys = {}

    def texture(ref):
        while ref.startswith('#'):
            ref = names.get(ref[1:])
            if ref is None: return None
        ref = ref.replace('minecraft:', '')
        if ref not in keys:
            p = os.path.join(root, SUB, 'textures', ref + '.png')
            keys[ref] = len(tex) if os.path.exists(p) else None
            if keys[ref] is not None: tex.append(Texture(p))
        return keys[ref]

    for number, e in enumerate(m.get('elements', [])):
        a, b = e['from'], e['to']
        r = e.get('rotation')
        for side, f in e.get('faces', {}).items():
            t = texture(f['texture'])
            if t is None: continue
            uv = f.get('uv') or {'down': [a[0], 16 - b[2], b[0], 16 - a[2]], 'up': [a[0], a[2], b[0], b[2]], 'north': [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]],
                                 'south': [a[0], 16 - b[1], b[0], 16 - a[1]], 'west': [a[2], 16 - b[1], b[2], 16 - a[1]], 'east': [16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]]}[side]
            if abs(uv[0] - uv[2]) < 1e-6 or abs(uv[1] - uv[3]) < 1e-6: continue
            pts = []
            for ix, iy, iz in FACES[side]:
                p = ((a, b)[ix][0], (a, b)[iy][1], (a, b)[iz][2])
                if r:
                    o = r['origin']; q = tuple(p[i] - o[i] for i in range(3))
                    if 'axis' in r:
                        k = 1 / math.cos(math.radians(abs(r['angle']))) if r.get('rescale') else 1
                        q = rot(q, r['axis'], r['angle']); q = tuple(v if 'xyz'[i] == r['axis'] else v * k for i, v in enumerate(q))
                    else:
                        q = rot(rot(rot(q, 'x', r.get('x', 0)), 'y', r.get('y', 0)), 'z', r.get('z', 0))
                    p = tuple(q[i] + o[i] for i in range(3))
                pts.append(p)
            c = ((uv[0], uv[1]), (uv[0], uv[3]), (uv[2], uv[3]), (uv[2], uv[1]))
            n = f.get('rotation', 0) // 90
            # fetele fara suprafata nu se vad
            u, v = [pts[1][i] - pts[0][i] for i in range(3)], [pts[2][i] - pts[1][i] for i in range(3)]
            x = (u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
            if sum(q * q for q in x) < 1e-6: continue
            faces.append((pts, [(c[(i + n) % 4][0] / 16, c[(i + n) % 4][1] / 16) for i in range(4)], t, 'tintindex' in f, number))
    return faces, tex, m.get('display', {})
