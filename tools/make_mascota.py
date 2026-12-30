"""Deseneaza skinul mascotei din launcher (launcher/assets/mascota.png), pentru cine nu are cont sau skin."""
import random
from pathlib import Path
from PIL import Image

random.seed(7)
im = Image.new("RGBA", (64, 64))
HAIR, SKIN, NAVY, DARK, GOLD, PANTS, BOOT, WHITE = (74, 45, 30), (226, 172, 132), (38, 50, 98), (26, 34, 70), (255, 199, 102), (52, 56, 74), (92, 60, 38), (245, 248, 255)


def area(x, y, w, h, c, noise=7):
    for j in range(y, y + h):
        for i in range(x, x + w):
            d = random.randint(-noise, noise)
            im.putpixel((i, j), tuple(max(0, min(255, v + d)) for v in c) + (255,))


def dots(at, c):
    for x, y in at:
        im.putpixel((x, y), c + (255,))


# cap: par pe crestet, ceafa si laterale
area(0, 0, 32, 16, HAIR)
area(8, 8, 8, 8, SKIN, 4)
area(8, 8, 8, 2, HAIR)
dots([(8, 10), (9, 10), (15, 10), (8, 11), (15, 11)], HAIR)
area(16, 0, 8, 8, SKIN, 4)
for x in (2, 17):
    area(x, 12, 5, 4, SKIN, 4)
dots([(9, 12), (14, 12)], WHITE)
dots([(10, 12), (13, 12)], (52, 104, 190))
dots([(11, 13), (12, 13)], (204, 146, 108))
dots([(10, 14), (11, 14), (12, 14), (13, 14)], (168, 92, 78))
# corp: hanorac cu un M auriu
area(16, 16, 24, 16, NAVY)
area(16, 30, 24, 2, DARK)
area(20, 20, 8, 1, DARK)
dots([(21, y) for y in range(22, 27)] + [(26, y) for y in range(22, 27)] + [(22, 23), (23, 24), (24, 24), (25, 23)], GOLD)
# brate si picioare
for x, y in ((40, 16), (32, 48)):
    area(x, y, 16, 16, NAVY)
    area(x, y + 8, 16, 1, GOLD, 4)
    area(x, y + 13, 16, 3, SKIN, 4)
    area(x + 8, y, 4, 4, SKIN, 4)
for x, y in ((0, 16), (16, 48)):
    area(x, y, 16, 16, PANTS)
    area(x, y + 12, 16, 4, BOOT)
    area(x + 8, y, 4, 4, BOOT)
# al doilea strat: suvite pe frunte si gluga la spate
dots([(40, 8), (41, 8), (42, 8), (44, 8), (45, 8), (46, 8), (47, 8), (41, 9), (45, 9), (47, 9)], (96, 60, 38))
area(32, 37, 8, 3, DARK)
im.save(Path(__file__).parent.parent / "launcher/assets/mascota.png")
