"""Draws the notebook's book textures (needs Pillow): /usr/bin/python3 tools/make_textures.py

Original pixel art: one short ramp per material, light from the top left, strokes of 2-5 px one
step off the base colour instead of noise. The random generator is seeded: same files every run.
"""

import json
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/handynotebook/textures/gui"
SPRITES = OUT / "sprites"

PAGE = [(227, 213, 180), (232, 219, 188), (236, 224, 195)]
CARD = [(236, 224, 196), (243, 233, 209), (249, 241, 221), (253, 248, 234)]
SHEET = [(203, 183, 143), (212, 193, 154), (220, 202, 165)]
LEATHER = [(48, 20, 14), (84, 36, 24), (112, 50, 32), (138, 68, 42)]
GOLD = [(110, 70, 22), (176, 124, 40), (226, 178, 72), (250, 222, 130)]
RIBBON = [(84, 18, 24), (128, 30, 32), (158, 44, 40), (182, 64, 52)]

# The dark book: the same sheets in smoked paper, the light from the same side.
DARK_PAGE = [(40, 33, 31), (45, 37, 34), (51, 42, 38)]
DARK_CARD = [(70, 58, 50), (79, 66, 56), (88, 74, 62), (98, 82, 69)]
DARK_SHEET = [(27, 22, 22), (32, 26, 25), (38, 31, 29)]
DARK_SHADE = (6, 3, 4)

INK = (104, 76, 46)
THREAD = [(120, 34, 28), (170, 52, 40)]


class Pages:
    """The papers of one book: their ramps, their edges and the shade things throw on them."""

    def __init__(self, folder, page, card, card_edge, sheet, sheet_edge, shade, ink):
        self.folder, self.page, self.card, self.card_edge = folder, page, card, card_edge
        self.sheet, self.sheet_edge, self.shade, self.ink = sheet, sheet_edge, shade, ink


LIGHT = Pages("", PAGE, CARD, ((188, 162, 118), (160, 130, 88)), SHEET, ((166, 140, 98), (138, 110, 72)),
              LEATHER[0], INK)
DARK = Pages("dark", DARK_PAGE, DARK_CARD, ((118, 98, 78), (54, 44, 38)), DARK_SHEET,
             ((20, 16, 16), (70, 58, 50)), DARK_SHADE, (196, 170, 130))


def new(w, h):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def put(image, x, y, colour, alpha=255):
    image.putpixel((x, y), (*colour, alpha))


def save(image, path, border=None, stretch=True):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)
    if border is not None:
        scaling = {
            "type": "nine_slice",
            "width": image.width,
            "height": image.height,
            "border": border,
            "stretch_inner": stretch,
        }
        Path(f"{path}.mcmeta").write_text(json.dumps({"gui": {"scaling": scaling}}, indent=2) + "\n")


def paper(w, h, ramp, base, strokes, seed):
    """A sheet that tiles: short fibres one step off the base, in loose bunches. No big stains:
    repeated over a large window they read as camouflage."""
    rng = random.Random(seed)
    level = [[base] * w for _ in range(h)]
    for _ in range(strokes):
        x, y, length = rng.randrange(w), rng.randrange(h), rng.randint(2, 5)
        step = rng.choice((-1, -1, 1))
        for i in range(length):
            level[y][(x + i) % w] = base + step
        if rng.random() < 0.5:
            for i in range(1, length):
                level[(y + 1) % h][(x + i) % w] = base + step
    image = new(w, h)
    for y in range(h):
        for x in range(w):
            put(image, x, y, ramp[level[y][x]])
    return image


def page(pages):
    save(paper(128, 128, pages.page, 1, 190, 7), OUT / pages.folder / "page.png")


def shadow(image, w, h, shade):
    """The shade a w x h paper throws on what is under it: 2 px at the right and the foot."""
    for y in range(2, h + 2):
        for x in range(2, w + 2):
            if x >= w or y >= h:
                depth = max(x - w, y - h)
                put(image, x, y, shade, 96 if depth == 0 else 44)


def card(pages):
    """116 px of paper slip and 2 px of shadow; BookLook repeats its middle on tall cards."""
    w, h = 116, 254
    sheet = paper(w, h, pages.card, 2, 150, 11)
    image = new(w + 2, h + 2)
    shadow(image, w, h, pages.shade)
    for y in range(h):
        for x in range(w):
            colour = sheet.getpixel((x, y))[:3]
            if x in (0, w - 1) or y in (0, h - 1):
                colour = pages.card_edge[0] if x == 0 or y == 0 else pages.card_edge[1]
            elif y == h - 2 or x == w - 2:
                colour = pages.card[0]
            put(image, x, y, colour)
    save(image, OUT / pages.folder / "card.png")


def gutter(pages):
    """The fold between the pages: shade that deepens in steps, and the binding's stitches."""
    w, h = 32, 24
    shade = [6, 6, 12, 12, 12, 20, 20, 30, 30, 42, 56, 72, 92, 116, 146, 176]
    image = new(w, h)
    for y in range(h):
        for x in range(w):
            depth = shade[x] if x < 16 else shade[31 - x] // 2
            put(image, x, y, pages.shade, depth)
    for y in range(7, 17):
        x = 15 if 9 <= y <= 14 else 16
        put(image, x, y, THREAD[1] if y < 13 else THREAD[0])
        put(image, x + 1, y, pages.shade, 190)
    save(image, OUT / pages.folder / "gutter.png")


def cover(pages):
    """The leather around the pages (BookLook#EDGE px): grain, a stitched seam, metal corners, and
    the shade it throws on the page. The sides repeat, so they are long."""
    size, border = 128, 16
    edge = 5
    image = new(size, size)
    rng = random.Random(3)
    grain = {}
    for side in range(4):
        for _ in range(40):
            at, depth, step = rng.randrange(size), rng.choice((1, 2, 3)), rng.choice((-1, 1))
            for i in range(rng.randint(2, 4)):
                grain[side, (at + i) % size, depth] = step
    shade = (96, 60, 34, 16, 8)
    for y in range(size):
        for x in range(size):
            sides = (y, x, size - 1 - y, size - 1 - x)
            depth = min(sides)
            side = sides.index(depth)
            along = x if side in (0, 2) else y
            if depth in (0, edge - 1):
                put(image, x, y, LEATHER[0])
            elif depth < edge:
                tone = 2 if depth == 1 and side < 2 or depth == 2 else 1
                tone += grain.get((side, along, depth), 0)
                put(image, x, y, LEATHER[tone])
                if depth == 2 and along % 8 in (2, 3, 4):
                    put(image, x, y, GOLD[1] if along % 8 < 4 else GOLD[0])
            elif depth < edge + len(shade):
                put(image, x, y, pages.shade, shade[depth - edge] // (1 if side < 2 else 2))
    for flip_x in (False, True):
        for flip_y in (False, True):
            for a in range(13):
                for b in range(edge):
                    for x, y in ((a, b), (b, a)):
                        lit = (0, 3 if a < 8 else 2, 2, 1, 0)[b]
                        if a == 12:
                            lit = 0
                        px = size - 1 - x if flip_x else x
                        py = size - 1 - y if flip_y else y
                        put(image, px, py, GOLD[lit])
            for x, y in ((0, 0), (1, 0), (0, 1)):
                px = size - 1 - x if flip_x else x
                py = size - 1 - y if flip_y else y
                image.putpixel((px, py), (0, 0, 0, 0))
            put(image, size - 2 if flip_x else 1, size - 2 if flip_y else 1, GOLD[0])
    save(image, SPRITES / pages.folder / "cover.png", border, stretch=False)


def bookmark():
    """A cloth ribbon with a forked end, for the open section."""
    w, h = 40, 18
    image = new(w, h)
    for y in range(h):
        cut = max(0, 6 - abs(y - (h - 1) / 2) * 6 / (h / 2))
        end = w - 1 - round(cut)
        for x in range(end + 1):
            if y in (0, h - 1) or x == end:
                colour = RIBBON[0]
            elif y == 1:
                colour = RIBBON[3]
            elif y == h - 2:
                colour = RIBBON[1]
            else:
                colour = RIBBON[2]
            put(image, x, y, colour)
    for x, y in ((6, 5), (7, 5), (8, 5), (13, 12), (14, 12), (2, 9), (3, 9), (4, 9)):
        put(image, x, y, RIBBON[1])
    save(image, SPRITES / "bookmark.png", {"left": 16, "right": 10, "top": 3, "bottom": 3})


def column(pages):
    """A big sheet of brown paper, under a column's cards or the notes, and its shadow."""
    size, border = 62, {"left": 3, "top": 3, "right": 5, "bottom": 5}
    sheet = paper(size, size, pages.sheet, 1, 34, 5)
    image = new(size + 2, size + 2)
    shadow(image, size, size, pages.shade)
    for y in range(size):
        for x in range(size):
            colour = sheet.getpixel((x, y))[:3]
            if x in (0, size - 1) or y in (0, size - 1):
                colour = pages.sheet_edge[0] if x == 0 or y == 0 else pages.sheet_edge[1]
            elif x == 1 or y == 1:
                colour = pages.sheet[2]
            elif x == size - 2 or y == size - 2:
                colour = pages.sheet[0]
            put(image, x, y, colour)
    save(image, SPRITES / pages.folder / "column.png", border, stretch=False)


def button(name, outline, light, fill, shade):
    w, h = 32, 20
    image = new(w, h)
    for y in range(h):
        for x in range(w):
            edge = x in (0, w - 1) or y in (0, h - 1)
            if edge and x in (0, w - 1) and y in (0, h - 1):
                continue
            colour = outline if edge else light if y == 1 else shade if y >= h - 3 else fill
            put(image, x, y, colour)
    save(image, SPRITES / f"{name}.png", 4)


def dots(pages):
    """The notes page's dot grid."""
    image = new(16, 16)
    put(image, 7, 7, pages.ink, 110)
    put(image, 8, 7, pages.ink, 60)
    save(image, OUT / pages.folder / "dots.png")


def note_corner():
    """A sticky note's lower right corner, curling up: shade under it and a light crease."""
    size = 8
    image = new(size, size)
    for y in range(size):
        for x in range(size):
            past = x + y - (size - 1)
            if past == 0:
                put(image, x, y, (255, 255, 255), 110)
            elif past > 0:
                put(image, x, y, LEATHER[0], 40 if past < 4 else 80)
    save(image, OUT / "note_corner.png")


def work_notebook():
    """The work notebook's item: vanilla's book (item/book.png, pixel for pixel in shape and
    shading) in teal leather, with a yellow label on its cover and a ribbon out of its pages."""
    tones = {
        "I": (8, 24, 30), "A": (14, 42, 48), "E": (24, 70, 76), "B": (28, 78, 82),
        "D": (36, 94, 94), "C": (44, 112, 108),
        "J": (246, 238, 214), "G": (224, 210, 174), "H": (194, 176, 136), "F": (122, 108, 82),
        "T": (255, 226, 112), "S": (226, 182, 62), "Y": (150, 112, 34),
        "R": (206, 42, 50), "r": (136, 24, 36),
    }
    rows = (
        "................",
        "........AAA.....",
        "......AABCDA....",
        "....AABCTTCCA...",
        "..AABCCTYTTCCA..",
        "AABDCCCCTYTSCDA.",
        "ABDCCECCCTSCCCEA",
        "AABCCCECCCCCEEF.",
        "AAGBCCCCCCEEHGH.",
        "IBJGBDCCEEHGGHAE",
        ".IBJGBEEHRrHAEII",
        "..IBJGHGGRrEII..",
        "...IBJGHERrI....",
        "....IBEEIr......",
        ".....III........",
        "................",
    )
    image = new(16, 16)
    for y, row in enumerate(rows):
        assert len(row) == 16, y
        for x, key in enumerate(row):
            if key != ".":
                put(image, x, y, tones[key])
    save(image, OUT.parent / "item/work_notebook.png")


PIN_SHAPE = (
    "...ooo...",
    "..ollbo..",
    ".ollbbdo.",
    ".olbbbdo.",
    ".obbbddo.",
    "..odddo..",
    "...ono...",
    "....n....",
    "....n....",
)


def pushpin(name, ramp, needle):
    """A pin with a ball for a head: red when pinned, only paper when not."""
    colours = {"o": ramp[0], "d": ramp[1], "b": ramp[2], "l": ramp[3], "n": needle}
    image = new(9, 9)
    for y, row in enumerate(PIN_SHAPE):
        for x, key in enumerate(row):
            if key != ".":
                put(image, x, y, colours[key])
    save(image, SPRITES / f"{name}.png")


def slip(pages):
    """The cards' paper on its own, repeated under a place or a photo of any size."""
    save(paper(128, 128, pages.card, 2, 80, 23), OUT / pages.folder / "slip.png")


for book in (LIGHT, DARK):
    page(book)
    card(book)
    gutter(book)
    cover(book)
    column(book)
    dots(book)
    slip(book)
bookmark()
button("button", (134, 102, 62), (255, 249, 232), (246, 235, 208), (222, 202, 160))
button("button_highlighted", (92, 44, 30), (255, 253, 242), (255, 246, 222), (240, 212, 150))
button("button_disabled", (184, 163, 124), (228, 214, 181), (224, 209, 174), (216, 199, 162))
button("dark/button", (20, 16, 16), (108, 90, 74), (78, 64, 55), (58, 47, 42))
button("dark/button_highlighted", (232, 180, 134), (128, 106, 84), (98, 80, 66), (74, 60, 50))
button("dark/button_disabled", (28, 23, 22), (58, 48, 43), (50, 41, 37), (43, 35, 32))
note_corner()
work_notebook()
pushpin("pinned", ((84, 18, 24), (158, 36, 36), (206, 56, 48), (244, 132, 108)), (96, 92, 100))
pushpin("unpinned", ((104, 76, 46), (214, 196, 160), (236, 224, 196), (253, 248, 234)), (104, 76, 46))
pushpin("dark/unpinned", ((196, 170, 130), (79, 66, 56), (88, 74, 62), (112, 94, 78)), (196, 170, 130))
