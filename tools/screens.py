"""Lays out the store screenshots from real app pictures. Run: python3 tools/screens.py <folder of screenshots> <output folder>"""
import sys, glob
from PIL import Image, ImageDraw, ImageFont, ImageFilter
src, out = sys.argv[1], sys.argv[2]
W, H = 1080, 1920
F = glob.glob("/usr/share/fonts/**/Inter-Bold.otf", recursive=True)[0]
def sky():
    s = [(74,163,255), (111,99,227), (27,31,82)]; g = Image.new("RGB", (1, H))
    for y in range(H):
        t = y / (H - 1) * 2; a, b = (s[0], s[1]) if t < 1 else (s[1], s[2]); t %= 1 if t < 2 else 3
        if y == H - 1: a, t = b, 0
        g.putpixel((0, y), tuple(round(p + (q - p) * t) for p, q in zip(a, b)))
    return g.resize((W, H))
def card(im, w, r=0):
    im = im.convert("RGBA"); im = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS)
    if r:
        m = Image.new("L", im.size, 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, im.width - 1, im.height - 1), r, fill=255); im.putalpha(m)
    return im
def put(page, im, x, y):
    sh = Image.new("RGBA", page.size, (0,0,0,0)); sh.paste((10, 12, 50, 110), (x, y + 14), im.getchannel("A")); page.alpha_composite(sh.filter(ImageFilter.GaussianBlur(22))); page.alpha_composite(im, (x, y))
def make(n, title, cards, gap=44):
    p = sky().convert("RGBA"); d = ImageDraw.Draw(p); f = ImageFont.truetype(F, 76); y = 110
    for line in title.split("\n"): d.text((W / 2, y), line, font=f, fill="white", anchor="ma"); y += 94
    top = y + 50; total = sum(c.height for c in cards) + gap * (len(cards) - 1); y = top + max(0, (H - 90 - top - total) // 2)
    for c in cards: put(p, c, (W - c.width) // 2, y); y += c.height + gap
    assert y - gap <= H - 40, (n, y)
    p.convert("RGB").save(f"{out}/sunstrip-screenshot-{n}.png", optimize=True)
g = lambda n, w=960: card(Image.open(f"{src}/{n}.png"), w)
page = lambda n, box: card(Image.open(f"{src}/{n}.png").convert("RGB").crop(box), 900, 44)
make(1, "Your weather, with\na living sky", [g("store-day"), g("store-dark")], 60)
make(2, "See if rain\nis on the way", [g("store-rain")])
make(3, "Five styles\nto choose from", [g(f"store-{s}", 590) for s in ("GLASS", "MATERIAL", "SOFT", "MINIMAL", "FLAT")], 26)
make(4, "Official air quality,\nwhere available", [page("phone-4-page", (0, 150, 1080, 1890))])
make(5, "Choose your area,\nnot just your city", [page("phone-14-areas", (0, 150, 1080, 1890))])
make(6, "Hindu calendar,\nif you want it", [g("store-calendar")])
make(7, "In English and five\nIndian languages", [g(f"store-{s}", 590) for s in ("hi", "te", "kn", "ta", "ml")], 26)
