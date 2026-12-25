"""The sprites KillBannerExtras draws: white or grey so the game tints them (tint multiplies). Original art, drawn here.

    python tools/killbanner/gen_extras.py
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

OUT = Path(__file__).resolve().parents[2] / 'TheLadsCore/common/src/main/resources/assets/theladscore/killbanner'
SS = 4  # drawn at this many times the size, then scaled down


def canvas(w, h):
    return Image.new('L', (w * SS, h * SS), 0)


def save(path, alpha, w, h, grey=None):
    """alpha (and grey, white when none) at SS scale -> an RGBA PNG."""
    alpha = alpha.resize((w, h), Image.LANCZOS)
    grey = Image.new('L', (w, h), 255) if grey is None else grey.resize((w, h), Image.LANCZOS)
    path = OUT / path
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.merge('RGBA', (grey, grey, grey, alpha)).save(path, optimize=True)


def disc(draw, x, y, r, fill=255):
    draw.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS], fill=fill)


def drop():
    a = canvas(32, 32)
    disc(ImageDraw.Draw(a), 16, 16, 14)
    save('fx/x_drop.png', a.filter(ImageFilter.GaussianBlur(SS * .6)), 32, 32)


def splat():
    a = canvas(48, 48)
    d = ImageDraw.Draw(a)
    rnd = random.Random(7)
    disc(d, 24, 24, 14)
    for i in range(9):  # lobes round the middle
        t = i * math.tau / 9 + rnd.uniform(-.25, .25)
        reach = rnd.uniform(11, 15)
        disc(d, 24 + reach * math.cos(t), 24 + reach * math.sin(t), rnd.uniform(3.5, 6.5))
    for i in range(6):  # satellites
        t = i * math.tau / 6 + rnd.uniform(-.4, .4)
        reach = rnd.uniform(19.5, 21)
        disc(d, 24 + reach * math.cos(t), 24 + reach * math.sin(t), rnd.uniform(1.5, 2.8))
    save('fx/x_splat.png', a, 48, 48)


def shard():
    a = canvas(24, 32)
    ImageDraw.Draw(a).polygon([(x * SS, y * SS) for x, y in ((15, 1), (23, 23), (10, 31), (2, 19))], fill=255)
    ramp = Image.linear_gradient('L').resize(a.size).point(lambda v: 255 - v * 70 // 255)
    save('fx/x_shard.png', a, 24, 32, ramp)


def glow():
    size = 128
    a = Image.new('L', (size, size))
    px = a.load()
    for y in range(size):
        for x in range(size):
            r = min(1, math.hypot(x + .5 - size / 2, y + .5 - size / 2) / (size / 2 - 1))
            px[x, y] = round(255 * (1 - r * r) ** 2)
    path = OUT / 'fx/x_glow.png'
    Image.merge('RGBA', (*[Image.new('L', a.size, 255)] * 3, a)).save(path, optimize=True)


# The tail's spine, root to tip (two beziers: an S that swells to the left and hooks back at the top), and its half width.
SPINE = (((52, 121), (24, 110), (23, 78), (45, 60)), ((45, 60), (69, 40), (79, 24), (55, 5)))
HALF = ((0, 5), (.18, 11), (.45, 27), (.66, 23), (.84, 10), (1, 0))


def spine(s):
    """Point and unit normal (to the right going up) at s in 0 (root) to 1 (tip)."""
    seg = 0 if s < .5 else 1
    t = s * 2 - seg
    p0, p1, p2, p3 = SPINE[seg]
    u = 1 - t
    point = [u ** 3 * p0[j] + 3 * u * u * t * p1[j] + 3 * u * t * t * p2[j] + t ** 3 * p3[j] for j in (0, 1)]
    dx, dy = [3 * u * u * (p1[j] - p0[j]) + 6 * u * t * (p2[j] - p1[j]) + 3 * t * t * (p3[j] - p2[j]) for j in (0, 1)]
    n = math.hypot(dx, dy)
    return point, (-dy / n, dx / n)


def half(s):
    for (a, x), (b, y) in zip(HALF, HALF[1:]):
        if s <= b:
            f = (s - a) / (b - a)
            return x + (y - x) * (f if b == 1 else f * f * (3 - 2 * f))
    return 0


def at(s, v):
    """The point v half widths (-1 left edge, 1 right edge) off the spine at s."""
    (x, y), (nx, ny) = spine(s)
    return (x + nx * half(s) * v) * SS, (y + ny * half(s) * v) * SS


def tails():
    """A fox tail: thin root at the bottom, a curled brush with fur tufts, its pointed tip hooking over at the top."""
    w, h = 96, 128
    steps = [i / 120 for i in range(121)]
    tuft = lambda s: 1 + (.2 * (((s - .26) / .15) % 1) if .26 <= s < .71 else 0)  # three jagged locks on the outer side
    outline = [at(s, -tuft(s)) for s in steps] + [at(s, 1) for s in reversed(steps)]
    body = canvas(w, h)
    ImageDraw.Draw(body).polygon(outline, fill=255)

    # Grey fur shading: a shadow along the inner side and a few strands following the curl.
    grey = Image.new('L', body.size, 255)
    d = ImageDraw.Draw(grey)
    for v, lo, hi, width, tone in ((.72, .05, .9, 9, 172), (.25, .12, .66, 2, 200), (-.3, .2, .68, 2, 208), (-.68, .14, .5, 3, 214)):
        d.line([at(s, v) for s in steps if lo <= s <= hi], fill=tone, width=width * SS, joint='curve')
    d.line([at(s, 0) for s in steps if s <= .14], fill=90, width=12 * SS)  # the dark root
    grey = grey.filter(ImageFilter.GaussianBlur(SS * 1.2))

    # A dark outline 3 px wide, inside the silhouette.
    edge = Image.new('L', body.size, 0)
    ImageDraw.Draw(edge).line(outline + outline[:2], fill=255, width=6 * SS, joint='curve')
    grey.paste(18, (0, 0), edge)
    save('ayakashi/tail.png', body, w, h, grey)

    # The tip: everything above a jagged fur boundary, inside the outline so the dark edge still frames it.
    jag = [at(.60 + (.1 if i % 2 else -.06), i / 3 - 1) for i in range(7)]
    upper = [s for s in steps if s >= .66]
    tip = canvas(w, h)
    ImageDraw.Draw(tip).polygon(jag + [at(s, 1.3) for s in upper] + [at(s, -1.3) for s in reversed(upper)], fill=255)
    inner = ImageChops.subtract(body, edge.filter(ImageFilter.MinFilter(SS + 1)))
    save('ayakashi/tail_tip.png', ImageChops.multiply(tip, inner), w, h)


if __name__ == '__main__':
    drop()
    splat()
    shard()
    glow()
    tails()
    print('wrote', OUT)
