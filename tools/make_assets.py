"""Genereaza texturile clientului. Folosire: python3 -I tools/make_assets.py <folder OR-MayaCraft>
Iconitele vin din pachetul Origin Realms; panourile si butoanele sunt originale."""
import sys, os, math, random
from PIL import Image, ImageDraw, ImageFilter
src = sys.argv[1]
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
gui = os.path.join(root, 'src/main/resources/assets/mayacraft/textures/gui')
icons = os.path.join(gui, 'icons'); os.makedirs(icons, exist_ok=True)
I, U, F, H = 'OR-imagini/iteme/', 'OR-imagini/unelte-si-arme/', 'OR-imagini/interfata/', 'iconite-panou-hearth/'
ICONS = {
 'fps': I+'enchanted_book_0', 'cps': U+'legendary_sword', 'keystrokes': H+'key', 'ping': H+'network',
 'coords': I+'compass_00', 'armor': U+'legendary_shield', 'effects': I+'bewitched_potion', 'sprint': U+'rocket_boots',
 'zoom': I+'eye_dropper', 'clock': I+'grand_father_clock', 'server': I+'closed_map',
 'singleplayer': U+'legendary_pickaxe', 'play': U+'jade_sword', 'multiplayer': F+'member_realms_on', 'mods': H+'mods',
 'host': H+'dashboard', 'options': H+'settings', 'quit': F+'no_input', 'start': H+'power-start', 'stop': H+'power-stop',
 'restart': H+'power-restart', 'back': F+'back_button', 'on': F+'objective_button_complete',
 'off': F+'objective_button_incomplete', 'edit': H+'files', 'boost': I+'phoenix_feather', 'streamer': I+'shadow_cloak', 'freecam': I+'photo',
 'memory': I+'blue_crystal_shard', 'speed': I+'penguin_feather', 'day': F+'timer', 'reconnect': F+'next_button',
 'discord': F+'speech_bubble', 'console': H+'console', 'security': H+'lock', 'alert': F+'objective_marker',
}
def fit(p):
    a = Image.open(os.path.join(src, p + '.png')).convert('RGBA')
    a = a.crop(a.getbbox()) if a.getbbox() else a
    s = 32 / max(a.size)
    a = a.resize((max(1, round(a.width*s)), max(1, round(a.height*s))), Image.NEAREST)
    o = Image.new('RGBA', (32, 32)); o.paste(a, ((32-a.width)//2, (32-a.height)//2)); return o
for n, p in ICONS.items(): fit(p).save(f'{icons}/{n}.png')
# lacatul OR fara patratul rosu din spate
a = Image.open(os.path.join(src, F+'locked_button.png')).convert('RGBA').resize((16, 16), Image.NEAREST)
for x in range(16):
    for y in range(16):
        if a.getpixel((x, y))[3] < 200: a.putpixel((x, y), (0, 0, 0, 0))
a.resize((32, 32), Image.NEAREST).save(f'{icons}/security.png')
# start/stop: doar simbolul, mai inchis; cadrul il da butonul
for n, p in (('start', 'power-start'), ('stop', 'power-stop')):
    a = Image.open(f'{icons}/{n}.png')
    for x in range(32):
        for y in range(32):
            r, g, b, al = a.getpixel((x, y))
            a.putpixel((x, y), (r*6//10, g*5//10, b*5//10, 255) if al > 200 and b < 105 else (0, 0, 0, 0))
    a = a.crop(a.getbbox()); a = a.resize((a.width*2, a.height*2), Image.NEAREST); a.thumbnail((26, 26), Image.NEAREST)
    o = Image.new('RGBA', (32, 32)); o.paste(a, ((32-a.width)//2, (32-a.height)//2)); o.save(f'{icons}/{n}.png')
strip = Image.new('RGBA', (32, 32*32))     # busola animata, 32 de cadre pe verticala
for i in range(32):
    a = Image.open(os.path.join(src, f'{I}compass_{i:02d}.png')).convert('RGBA').resize((32, 32), Image.NEAREST)
    strip.paste(a, (0, 32*i))
strip.save(f'{icons}/compass_strip.png')

# --- panou 9-slice (24x24, colt 8) si butoane ---
def panel(name, fill, edge, hi):
    im=Image.new('RGBA',(24,24)); q=ImageDraw.Draw(im)
    q.rectangle((1,0,22,23),fill=edge); q.rectangle((0,1,23,22),fill=edge)
    q.rectangle((2,1,21,22),fill=hi); q.rectangle((1,2,22,21),fill=hi); q.rectangle((2,2,21,21),fill=fill)
    im.save(f'{gui}/{name}.png')
panel('panel',(20,24,36,224),(8,10,16,255),(64,78,98,255))

# --- butoane: cadrul quest_button din Origin Realms, fara simbol, intins la 24x24 (colt 4) ---
b = Image.open(os.path.join(root, 'art/or_buton.png')).convert('RGBA').resize((16, 16), Image.NEAREST).crop((2, 0, 14, 12))
order = [0, 1, 2, 3] + [6] * 16 + [8, 9, 10, 11]; rows = [0, 1, 2, 3] + [5] * 16 + [8, 9, 10, 11]
base = Image.new('RGBA', (24, 24))
for y, sy in enumerate(rows):
    for x, sx in enumerate(order): base.putpixel((x, y), b.getpixel((sx, sy)))
TONES = [(0xd8,0xc2,0xa2), (0xcf,0xba,0x9b), (0xc3,0xab,0x8b), (0xb8,0x99,0x83)]
def button(name, tones):
    im = base.copy()
    for y in range(24):
        for x in range(24):
            q = im.getpixel((x, y))
            if q[3]: im.putpixel((x, y), tones[min(range(4), key=lambda i: sum(abs(u-v) for u, v in zip(q, TONES[i])))] + (255,))
    im.save(f'{gui}/{name}.png')
button('button', TONES)
button('button_hover', [(255,240,208), (244,222,184), (230,202,160), (214,160,96)])
button('button_off', [(118,108,96), (106,97,86), (95,86,76), (80,72,64)])
button('play', [(255,170,98), (240,122,58), (222,92,36), (176,62,22)])
button('play_hover', [(255,206,140), (255,152,82), (240,116,52), (204,80,30)])
