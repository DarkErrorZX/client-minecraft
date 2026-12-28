"""Fundalurile meniului si cardurile de noutati, din art/fundal_*.webp. Folosire: python3 -I tools/make_backgrounds.py"""
import os
from PIL import Image, ImageOps
r = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'); g = r + '/src/main/resources/assets/mayacraft/textures/gui'
for i in range(1, 5):
    a = ImageOps.fit(Image.open(f'{r}/art/fundal_{i}.webp').convert('RGB'), (1280, 720), Image.LANCZOS)
    a.save(f'{g}/fundal_{i}.png', optimize=True); open(f'{g}/fundal_{i}.png.mcmeta', 'w').write('{"texture":{"blur":true,"clamp":true}}')
for n, i in (('news_1', 3), ('news_2', 1)):
    ImageOps.fit(Image.open(f'{r}/art/fundal_{i}.webp').convert('RGB'), (384, 216), Image.LANCZOS).save(f'{g}/{n}.png', optimize=True)
    open(f'{g}/{n}.png.mcmeta', 'w').write('{"texture":{"blur":true,"clamp":true}}')
