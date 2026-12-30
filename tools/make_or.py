#!/usr/bin/env python3
"""Coace modelele alese in or_cosmetice.txt: python3 tools/make_or.py <pachetul OR dezarhivat>
Scrie cosmetice/modele3d.bin + textures/cosmetice/modele3d.png, randurile din catalog.txt si traducerile."""
import gzip, os, re, struct, sys
import numpy as np
from PIL import Image
from or_models import load, rot, rotxyz

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '../src/main/resources/assets/mayacraft/')
RARITY = {'C': 'COMMON', 'R': 'RARE', 'E': 'EPIC', 'L': 'LEGENDARY', 'S': 'LIMITED'}
WIDTH = 2048
# Unde pachetul nu spune cum sta pe cap.
HEAD = {'atlantis/sea_horse_head': {'translation': [0, -8, 0], 'scale': [1.6, 1.6, 1.6]}}
BACK_Y = 56.5  # modelele de spate din pachet stau pe un suport aflat mult mai jos
WINGED = 'bat_|parrot|dragon_b|phoenix|crow|moth|nymph|fairy|fly_|alebrije|beelloon'
GLOW, NOSHADE, LEFT, RIGHT = 1, 2, 4, 8
# Reguli care se potrivesc cu tema.
THEMED = {'badger/beenie': 'husbandry/bee_our_guest', 'thirdperson/bee_wings': 'husbandry/safely_harvest_honey', 'summer/diver_helmet': 'husbandry/tactical_fishing',
          'summer/neptunes_trident': 'adventure/throw_trident', 'thirdperson/nether_hunter_gear': 'nether/find_bastion', 'thirdperson/witch_cauldron': 'nether/brew_potion',
          'thirdperson/quiver': 'adventure/shoot_arrow', 'archaeology/general/explorers_torch': 'story/root', 'mining_crate/pickaxe_prop': 'story/upgrade_tools',
          'badger/spell_book': 'story/enchant_item', 'wither': 'nether/summon_wither', 'vote/sniffer_balloon/sniffer_balloon_base': 'husbandry/obtain_sniffer_egg',
          'thirdperson/crop_basket': 'husbandry/plant_seed', 'thirdperson/adventurer_pack': 'adventure/adventuring_time', 'halloween/soul_scythe_med': 'nether/uneasy_alliance',
          'thirdperson/scarab_wings': 'adventure/salvage_sherd', 'thirdperson/panda_pack': 'husbandry/bred_all_animals', 'christmas/snowman_helmet': 'adventure/walk_on_powder_snow_with_leather_boots',
          'medieval/knight_helmet': 'story/obtain_armor', 'thirdperson/robo_commander_arms': 'adventure/summon_iron_golem', 'thirdperson/money_sack': 'adventure/trade'}
EASY = {'C': (['nivel', 'realizari', 'ore', 'zile'], {'ore': (1, 4), 'nivel': (3, 12), 'realizari': (2, 7), 'zile': (2, 3)}),
        'R': (['ore', 'nivel', 'realizari', 'zile'], {'ore': (4, 14), 'nivel': (10, 20), 'realizari': (8, 18), 'zile': (3, 8)}),
        'E': (['ore', 'nivel', 'realizari', 'zile'], {'ore': (14, 40), 'nivel': (20, 34), 'realizari': (18, 34), 'zile': (8, 20)}),
        'L': (['ore', 'nivel', 'realizari', 'zile'], {'ore': (35, 80), 'nivel': (35, 60), 'realizari': (35, 60), 'zile': (20, 40)}),
        'S': (['ore', 'zile', 'nivel', 'realizari'], {'ore': (90, 150), 'nivel': (65, 90), 'realizari': (65, 80), 'zile': (45, 60)})}


def rows():
    for line in open(os.path.join(HERE, 'or_cosmetice.txt'), encoding='utf-8'):
        if line.startswith('#'): continue
        c = line.rstrip('\n').split('|')
        yield c[0], c[1], c[2], int(c[3], 16), c[4], c[5:]


class Atlas:
    """Bucatile identice se pun o singura data."""

    def __init__(self):
        self.seen, self.images = {}, []

    def add(self, a):
        k = (a.shape, a.tobytes())
        if k not in self.seen:
            self.seen[k] = len(self.images); self.images.append(a)
        return self.seen[k]

    def pack(self):
        at, x, y, row = [None] * len(self.images), 0, 0, 0
        for i in sorted(range(len(self.images)), key=lambda i: (-self.images[i].shape[0], -self.images[i].shape[1])):
            h, w = self.images[i].shape[:2]
            if x + w > WIDTH: x, y, row = 0, y + row, 0
            at[i] = (x, y); x += w; row = max(row, h)
        out = np.zeros((-(-(y + row) // 16) * 16, WIDTH, 4), 'uint8')
        for (x, y), a in zip(at, self.images): out[y:y + a.shape[0], x:x + a.shape[1]] = a
        return at, out


def decode(im):
    """In pachet, alfa 252/254 = lumineaza (252 si putin transparent), 253 = fara umbre, turcoaz curat = gol."""
    a = np.array(im); al = a[..., 3].copy()
    al[(a[..., 0] == 0) & (a[..., 1] == 255) & (a[..., 2] == 255) & (al == 255)] = 0
    glow, flat = (al == 252) | (al == 254), al == 253
    out = al.copy(); out[al >= 200] = 255; out[al == 252] = 191; out[al < 26] = 0
    a[..., 3] = out; a[out == 0] = 0
    return a, glow & (out > 0), flat


def place(slot, name, d, p):
    """Din unitatile modelului in pixeli de skin, cu y in jos, fata de partea corpului de care se tine."""
    q = tuple(v - 8 for v in p)
    if slot in ('BALLOON', 'PET'): return (-q[0], -q[1], q[2])
    if slot == 'HAND':
        k = d.get('thirdperson_lefthand') or d.get('thirdperson_righthand')
        if k.get('scale', [1])[0] == 0: k = d['thirdperson_righthand']
        t, r, s = k.get('translation', [0] * 3), k.get('rotation', [0] * 3), k.get('scale', [1] * 3)
        q = rotxyz(tuple(q[i] * s[i] for i in range(3)), (r[0], -r[1], -r[2]))
        q = (q[0] - t[0] - 1, q[1] + t[1] + 2, q[2] + t[2] - 10)
        q = (-q[0], q[1], -q[2])            # y 180
        return (q[0], q[2], -q[1])          # x -90
    k = HEAD.get(name) or d['head']
    t, r, s = k.get('translation', [0] * 3), k.get('rotation', [0] * 3), k.get('scale', [1] * 3)
    q = rotxyz(tuple(q[i] * min(4, s[i]) for i in range(3)), r)
    q = tuple((q[i] + max(-80, min(80, t[i]))) * 0.625 for i in range(3))
    return (-q[0], -q[1] - 4 - (BACK_Y if slot == 'BACK' else 0), q[2])


def bake(root, slot, name, tint, atlas, texes):
    faces, tex, disp = load(root, 'custom/cosmetics/' + name)
    P = np.array([[place(slot, name, disp, p) for p in f[0]] for f in faces], float)
    if slot in ('BALLOON', 'PET'):
        lo, hi = P.reshape(-1, 3).min(0), P.reshape(-1, 3).max(0)
        size = hi - lo
        k = min(16 / size[1], (26 if re.search(WINGED, name) else 17) / size[0], 27 / size[2], 1.5) if slot == 'BALLOON' else 8 / max(size)
        P = (P - (lo + hi) / 2) * k
        if size[1] * k < 4:  # cele plate se inclina, ca sa se vada si de jos
            P = np.array([[rot(p, 'x', 28) for p in q] for q in P])
    lo, hi = P.reshape(-1, 3).min(0), P.reshape(-1, 3).max(0)
    # aripile bat: fiecare element aflat doar pe o parte se roteste in jurul spatelui
    flap = 1 if slot == 'BACK' and name.endswith('_wings') and 'rainbow' not in name else 2 if slot == 'BALLOON' and re.search(WINGED, name) else 0
    side, hinge = {}, 0.0
    if flap:
        half = max(-lo[0], hi[0])
        for n in {f[4] for f in faces}:
            x = P[[i for i, f in enumerate(faces) if f[4] == n]][..., 0]
            for s, v in ((LEFT, -x), (RIGHT, x)):
                if v.min() > -0.6 if flap == 1 else v.min() > half * 0.12 and v.max() > half * 0.45: side[n] = s
        flapping = [abs(P[i][..., 0]).min() for i, f in enumerate(faces) if f[4] in side]
        if len(set(side.values())) < 2: flap, side = 0, {}
        else: hinge = float(min(flapping))
    decoded = [decode(t.strip) for t in tex]
    boxes = {}
    for f in faces:
        t, uv = tex[f[2]], f[1]
        u, v = [c[0] * t.w for c in uv], [c[1] * t.h for c in uv]
        x0, y0, x1, y1 = max(0, int(min(u) + 1e-3)), max(0, int(min(v) + 1e-3)), min(t.w, int(np.ceil(max(u) - 1e-3))), min(t.h, int(np.ceil(max(v) - 1e-3)))
        b = boxes.setdefault(f[2], [t.w, t.h, 0, 0]); boxes[f[2]] = [min(b[0], x0), min(b[1], y0), max(b[2], x1), max(b[3], y1)]

    def texture(i, only):
        t, (a, glow, _), (x0, y0, x1, y1) = tex[i], decoded[i], boxes[i]
        if only: a = np.where(glow[..., None], a, 0).astype('uint8')
        ids = tuple(atlas.add(a[n * t.h + y0:n * t.h + y1, x0:x1]) for n in range(a.shape[0] // t.h))
        seq = tuple(t.seq)
        if len(set(ids)) == 1: ids, seq = ids[:1], (0,)
        return texes.setdefault((min(255, t.tick) if len(seq) > 1 else 1, ids, seq), len(texes))

    lists = ([], [])
    for i, f in enumerate(faces):
        t, (a, glow, flat), uv = tex[f[2]], decoded[f[2]], f[1]
        u, v = np.array([c[0] * t.w for c in uv]), np.array([c[1] * t.h for c in uv])
        x0, x1, y0, y1 = int(max(0, u.min() + 1e-3)), int(np.ceil(u.max() - 1e-3)), int(max(0, v.min() + 1e-3)), int(np.ceil(v.max() - 1e-3))
        cut = np.s_[:, y0:max(y1, y0 + 1), x0:max(x1, x0 + 1)]
        view = lambda m: m.reshape(-1, t.h, t.w)[cut]
        al, gl = view(a[..., 3]), view(glow)
        if not al.any(): continue
        n = np.cross(P[i][1] - P[i][0], P[i][2] - P[i][1]); n = n / (np.linalg.norm(n) or 1)
        flags = side.get(f[4], 0)
        if view(flat).sum() > (al > 0).sum() / 2: flags |= NOSHADE
        # un pic spre mijloc, ca sa nu se vada pixelii vecini din atlas
        bx, by = boxes[f[2]][:2]
        u, v = u + (u.mean() - u) * 0.004 - bx, v + (v.mean() - v) * 0.004 - by
        color = tint if f[3] else 0xFFFFFF
        clear = int(((al > 0) & (al < 200)).any())
        full = gl[al > 0].all()
        lists[clear].append((texture(f[2], False), flags | (GLOW if full else 0), color, n, P[i], u, v))
        if gl.any() and not full: lists[clear].append((texture(f[2], True), flags | GLOW, color, n, P[i], u, v))
    animated = any(len(k[2]) > 1 for k, i in texes.items() if any(q[0] == i for l in lists for q in l))
    out = struct.pack('>BffHH', flap, hinge, float(hi[1]), len(lists[0]), len(lists[1]))
    for l in lists:
        for t, fl, color, n, p, u, v in l:
            out += struct.pack('>HBI3b', t, fl, color, *(int(round(c * 127)) for c in n))
            for j in range(4): out += struct.pack('>3h2H', *(int(round(max(-255, min(255, c)) * 128)) for c in p[j]), max(0, round(float(u[j]) * 256)), max(0, round(float(v[j]) * 256)))
    return out, animated or flap > 0, (len(lists[0]) + len(lists[1]), lo, hi, flap)


def main(root):
    atlas, texes, models, wide = Atlas(), {}, {}, {}
    for slot, rar, name, tint, old, titles in rows():
        key = re.sub(r'_(whole|full|base|head|backswag|prop|down)$', '', name.split('/')[-1])
        if key in models: key += '_' + slot.lower()
        assert key not in models, key
        data, moving, info = bake(root, slot, name, tint, atlas, texes)
        models[key] = data; wide[key] = (slot, rar, name, old, titles, moving)
        if '-v' in sys.argv: print(slot, key, info[0], info[1].round(1), info[2].round(1), info[3])
    at, sheet = atlas.pack()
    out = struct.pack('>HHH', sheet.shape[1], sheet.shape[0], len(texes))
    for (tick, ids, seq) in texes:
        out += struct.pack('>BH', tick, len(ids)) + b''.join(struct.pack('>HH', *at[i]) for i in ids) + struct.pack('>H', len(seq)) + bytes(seq)
    out += struct.pack('>H', len(models))
    for k, d in models.items(): out += struct.pack('>H', len(k)) + k.encode() + d
    Image.fromarray(sheet).save(OUT + 'textures/cosmetice/modele3d.png', optimize=True)
    with open(OUT + 'cosmetice/modele3d.bin', 'wb') as f: f.write(gzip.compress(out, 9, mtime=0))
    print(len(models), 'modele, atlas', sheet.shape[1::-1], os.path.getsize(OUT + 'textures/cosmetice/modele3d.png'), os.path.getsize(OUT + 'cosmetice/modele3d.bin'))
    catalog(wide)


def catalog(wide):
    path = OUT + 'cosmetice/catalog.txt'
    lines = [l for l in open(path, encoding='utf-8').read().splitlines() if l]
    head, body = [l for l in lines if l.startswith('#')], [l.split(' | ') for l in lines if not l.startswith('#')]
    body = [c for c in body if not c[0].startswith('or_')]
    ids = {c[0]: c for c in body}
    count, new = {}, []
    words = open(OUT + 'limbi/texte.txt', encoding='utf-8').read().splitlines()
    known = {l.split(' | ')[0]: l for l in words if ' | ' in l}
    total = {}
    for slot, rar, name, old, titles, moving in wide.values():
        if not old: total[rar] = total.get(rar, 0) + 1
    for key, (slot, rar, name, old, titles, moving) in wide.items():
        moving = '1' if moving or slot in ('BALLOON', 'PET') else '0'
        if old:
            c = ids[old]; assert c[1] == slot, old
            c[3], c[5] = moving, 'or3d ' + key
            continue
        n = count[rar] = count.get(rar, -1) + 1
        kinds, span = EASY[rar]
        kind = kinds[n % 4]; a, b = span[kind]
        rule = 'r:' + THEMED[name] if name in THEMED else f'{kind} {a + (b - a) * n // max(1, total[rar] - 1)}'
        new.append(['or_' + key, slot, RARITY[rar], moving, rule, 'or3d ' + key, titles[0]])
        line = ' | '.join(titles)
        if titles[0] not in known: known[titles[0]] = line; words.append(line)
        elif known[titles[0]] != line: print('nume folosit deja, ramane traducerea veche:', known[titles[0]])
    body += new
    slots = ['CAPE', 'HAT', 'BACK', 'HAND', 'BALLOON', 'AURA', 'PET']; rar = list(RARITY.values())
    body.sort(key=lambda c: (slots.index(c[1]), rar.index(c[2]), not c[5].startswith('or3d'), c[4] != 'gratuit'))
    open(path, 'w', encoding='utf-8').write('\n'.join(head + [' | '.join(c) for c in body]) + '\n')
    open(OUT + 'limbi/texte.txt', 'w', encoding='utf-8').write('\n'.join(words) + '\n')
    print(len(body), 'cosmetice in catalog')


if __name__ == '__main__':
    main(sys.argv[1])
