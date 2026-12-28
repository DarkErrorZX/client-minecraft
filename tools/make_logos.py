"""Transforma logourile animate MayaCraft in foi de cadre 6x6. Folosire: python3 -I tools/make_logos.py <folder MayaCraft-GIF-anotimpuri>"""
import sys, os, json
from PIL import Image
src = sys.argv[1]; res = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources')
gui = res + '/assets/mayacraft/textures/gui'
W, H, N = 380, 260, 6
for s in ('iarna', 'primavara', 'vara', 'toamna'):
    a = Image.open(f'{src}/{s}/fara-fundal/mayacraft-logo-{s}.webp')
    sheet = Image.new('RGBA', (W*N, H*N))
    for i in range(N*N):
        a.seek(i * a.n_frames // (N*N))
        sheet.paste(a.convert('RGBA').resize((W, H), Image.LANCZOS), (i % N * W, i // N * H))
    sheet.quantize(256, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(f'{gui}/logo_{s}.png', optimize=True)
    json.dump({'texture': {'blur': True, 'clamp': True}}, open(f'{gui}/logo_{s}.png.mcmeta', 'w'))
    print(s, os.path.getsize(f'{gui}/logo_{s}.png')//1024, 'KB')
i = Image.open(f'{src}/vara/fara-fundal/mayacraft-iconita-vara.webp').convert('RGBA').resize((128, 128), Image.LANCZOS)
i.save(res + '/assets/mayacraft/icon.png'); i.save(res + '/resourcepacks/mayacraft_ui/pack.png')
