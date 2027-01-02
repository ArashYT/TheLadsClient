"""Amethyst Bloom kill banner: original pixel art and chimes, all drawn/synthesised here.

python tools/killbanner-bloom/make.py  (needs Pillow and ffmpeg)
"""
import math
import random
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[2] / "TheLadsCore/common/src/main/resources/assets/theladscore"
ART = ASSETS / "killbanner/amethyst-bloom"
SOUNDS = ASSETS / "sounds/killbanner"
SCALE = 2  # one drawn pixel is 2x2 art pixels

INK = (26, 10, 44, 255)
VIOLET_D = (52, 20, 94, 255)
VIOLET = (92, 40, 158, 255)
VIOLET_L = (140, 78, 214, 255)
AMETHYST = (178, 112, 255, 255)
AMETHYST_L = (218, 180, 255, 255)
WHITE = (248, 238, 255, 255)
GOLD_D = (168, 104, 16, 255)
GOLD = (240, 172, 30, 255)
GOLD_L = (255, 218, 72, 255)
GOLD_H = (255, 244, 170, 255)
SEED = (74, 38, 24, 255)
SEED_L = (128, 76, 34, 255)


def canvas(w, h):
    image = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    return image, ImageDraw.Draw(image)


def polar(cx, cy, r, deg):
    """0 is up, clockwise."""
    a = math.radians(deg)
    return (cx + r * math.sin(a), cy - r * math.cos(a))


def outline(image, colour=INK):
    """A one pixel dark rim round everything drawn, so it reads over any world."""
    out = image.copy()
    src, dst = image.load(), out.load()
    w, h = image.size
    for y in range(h):
        for x in range(w):
            if src[x, y][3]:
                continue
            if any(0 <= x + dx < w and 0 <= y + dy < h and src[x + dx, y + dy][3] > 200
                   for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                dst[x, y] = colour
    return out


def save(image, name):
    ART.mkdir(parents=True, exist_ok=True)
    # Drawn at 2x, shipped at 1.5x: at 2x the frame's lower crystal reached into the raised hotbar of Sunflower MC.
    big = image.resize((image.width * SCALE * 4, image.height * SCALE * 4), Image.NEAREST)
    big.resize((image.width * SCALE * 3 // 4, image.height * SCALE * 3 // 4), Image.LANCZOS).save(ART / name, optimize=True)


def petal(d, cx, cy, deg, inner, outer, half, base, light, rim):
    """A pointed petal from radius inner to outer, half degrees wide, lit on one side."""
    mid = inner + (outer - inner) * .55
    left, right = polar(cx, cy, mid, deg - half), polar(cx, cy, mid, deg + half)
    root, tip = polar(cx, cy, inner, deg), polar(cx, cy, outer, deg)
    d.polygon([root, left, tip, right], fill=base, outline=rim)
    d.line([polar(cx, cy, inner + 2, deg), polar(cx, cy, outer - 2, deg)], fill=light)


def crystal(d, cx, cy, deg, inner, outer, half):
    """A faceted amethyst point standing outward: lit left face, shaded right face."""
    shoulder = outer - (outer - inner) * .38
    a, b = polar(cx, cy, inner, deg - half), polar(cx, cy, inner, deg + half)
    c, e = polar(cx, cy, shoulder, deg - half * .9), polar(cx, cy, shoulder, deg + half * .9)
    tip, root = polar(cx, cy, outer, deg), polar(cx, cy, inner, deg)
    d.polygon([a, c, tip, root], fill=AMETHYST)
    d.polygon([root, tip, e, b], fill=VIOLET)
    d.line([root, tip], fill=AMETHYST_L)
    d.line([c, tip], fill=WHITE)


def frame():
    size = 128
    image, d = canvas(size, size)
    c = 63.5

    def arc(r, start, end, colour, width=1):  # degrees, 0 up, clockwise
        d.arc([c - r, c - r, c + r, c + r], start - 90, end - 90, fill=colour, width=width)

    for side in (1, -1):
        def at(deg):
            return (deg * side) % 360

        def span(a, b):
            return (at(a), at(b)) if side > 0 else (at(b), at(a))

        # Crystal clusters on the flanks and shoulders, behind the band.
        crystal(d, c, c, at(90), 49, 63, 5.5)
        crystal(d, c, c, at(77), 49, 58, 4)
        crystal(d, c, c, at(103), 49, 58, 4)
        crystal(d, c, c, at(38), 49, 57, 3.2)
        crystal(d, c, c, at(142), 49, 57, 3.2)
        # The violet band, gold inside and out.
        arc(51, *span(34, 146), VIOLET_D, 5)
        arc(49, *span(38, 142), VIOLET, 2)
        arc(52, *span(32, 148), GOLD, 1)
        arc(46, *span(40, 140), GOLD_D, 1)
        arc(51, *span(52, 72), VIOLET_L, 1)
        arc(51, *span(108, 128), VIOLET_L, 1)
        # Gold leaves where the band ends.
        for deg, turn in ((32, -1), (148, 1)):
            root = polar(c, c, 49, at(deg))
            mid_a = polar(c, c, 55, at(deg + 3 * turn))
            tip = polar(c, c, 55, at(deg + 13 * turn))
            mid_b = polar(c, c, 48, at(deg + 9 * turn))
            d.polygon([root, mid_a, tip, mid_b], fill=GOLD, outline=GOLD_D)
            d.line([root, tip], fill=GOLD_H)
        # Studs on the band.
        for deg in (60, 90, 120):
            x, y = polar(c, c, 50, at(deg))
            d.polygon([(x, y - 2), (x + 2, y), (x, y + 2), (x - 2, y)], fill=GOLD_L, outline=GOLD_D)
    # Crown and drop: one crystal up, one down, on gold seats.
    for deg, outer in ((0, 62), (180, 59)):
        for off in (-7, 7):
            crystal(d, c, c, deg + off, 46, outer - 6, 2.8)
        crystal(d, c, c, deg, 46, outer, 4.6)
        arc(46, deg - 14, deg + 14, GOLD, 2)
    save(outline(image), "frame.png")


def ring():
    size = 85
    image, d = canvas(size, size)
    c = 42
    for i in range(24):  # the petals behind, shorter and darker
        petal(d, c, c, i * 15 + 7.5, 33, 39, 4.5, GOLD_D, GOLD, GOLD_D)
    for i in range(24):
        petal(d, c, c, i * 15, 33, 41.5, 5, GOLD, GOLD_H, GOLD_D)
    d.ellipse([c - 35, c - 35, c + 35, c + 35], outline=GOLD_L, width=2)
    d.ellipse([c - 33, c - 33, c + 33, c + 33], outline=VIOLET, width=1)
    save(outline(image), "ring.png")


def emblem():
    size = 64
    image, d = canvas(size, size)
    c = 31.5
    for i in range(12):
        petal(d, c, c, i * 30 + 15, 10, 27, 13, GOLD_D, GOLD, SEED)
    for i in range(12):
        petal(d, c, c, i * 30, 10, 29.5, 12, GOLD_L, GOLD_H, GOLD_D)
    d.ellipse([c - 16, c - 16, c + 16, c + 16], fill=SEED, outline=GOLD_D, width=1)
    for i in range(20):  # seeds
        x, y = polar(c, c, 13.5, i * 18)
        d.point((round(x), round(y)), fill=SEED_L if i % 2 else GOLD)
    # The amethyst: a six sided cut stone, facets round a bright table.
    outer = [polar(c, c, r, a) for a, r in ((0, 14), (60, 11), (120, 11), (180, 14), (240, 11), (300, 11))]
    table = [polar(c, c, r, a) for a, r in ((0, 7), (60, 5.5), (120, 5.5), (180, 7), (240, 5.5), (300, 5.5))]
    shades = (AMETHYST, VIOLET, VIOLET_D, VIOLET, AMETHYST_L, WHITE)
    for i in range(6):
        j = (i + 1) % 6
        d.polygon([outer[i], outer[j], table[j], table[i]], fill=shades[i])
    d.polygon(table, fill=VIOLET_L)
    d.polygon([table[5], table[0], (c, c)], fill=AMETHYST_L)
    d.polygon([table[4], table[5], (c, c)], fill=AMETHYST)
    d.line(outer + [outer[0]], fill=INK)
    for x, y in ((28, 28), (29, 28), (28, 29), (28, 27), (27, 28)):  # glint
        d.point((x, y), fill=WHITE)
    save(outline(image), "emblem.png")


# A shard pointing outward (the pip's top); the adapters turn it about the ring.
SHARD = [(8, 1), (13, 8), (11, 17), (8, 21), (5, 17), (3, 8)]


def pips():
    image, d = canvas(17, 23)
    tip, right, low_r, foot, low_l, left = SHARD
    d.polygon([tip, left, low_l, foot, (8, 9)], fill=AMETHYST)
    d.polygon([tip, (8, 9), foot, low_r, right], fill=VIOLET_L)
    d.polygon([tip, left, (8, 9)], fill=AMETHYST_L)
    d.line([tip, (8, 9), foot], fill=WHITE)
    d.line([left, (8, 9), right], fill=AMETHYST_L)
    d.line(SHARD + [tip], fill=GOLD_L)
    save(outline(image), "pip.png")
    up, d = canvas(17, 23)
    d.polygon(SHARD, fill=VIOLET, outline=GOLD)
    d.line([tip, foot], fill=VIOLET_L)
    save(outline(up), "pip_up.png")


def chime(kill):
    """A bell: a struck note, its fifth a moment later, and from the third kill more of the chord on top."""
    rate = 44100
    seconds = .9 + .12 * kill
    root = 587.33 * 2 ** ((0, 2, 4, 7, 9)[kill - 1] / 12)
    notes = [(0.0, root, 1.0), (.07, root * 1.5, .7)]
    if kill >= 3:
        notes.append((.14, root * 2, .55))
    if kill >= 4:
        notes.append((.21, root * 2.5, .45))
    if kill >= 5:
        notes += [(.28, root * 3, .4), (.36, root * 4, .3), (0.0, root / 2, .5)]
    # (ratio, level, decay per second): inharmonic upper partials make it a bell.
    partials = ((1, 1.0, 4.5), (2.0, .35, 7.0), (2.76, .28, 10.0), (5.4, .12, 16.0))
    samples = [0.0] * int(rate * seconds)
    rng = random.Random(kill)
    for start, freq, gain in notes:
        first = int(start * rate)
        for ratio, level, decay in partials:
            f = freq * ratio
            if f > rate * .45:
                continue
            phase = rng.random() * .3
            for n in range(first, len(samples)):
                t = (n - first) / rate
                envelope = min(1.0, t / .004) * math.exp(-decay * t)
                samples[n] += gain * level * envelope * math.sin(2 * math.pi * f * t + phase)
    fade = int(rate * .08)
    for i in range(fade):
        samples[-1 - i] *= i / fade
    peak = max(abs(s) for s in samples)
    return rate, [int(s / peak * .89 * 32767) for s in samples]


def sounds():
    SOUNDS.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as temp:
        for kill in range(1, 6):
            rate, data = chime(kill)
            source = Path(temp) / f"{kill}.wav"
            with wave.open(str(source), "wb") as out:
                out.setnchannels(1)
                out.setsampwidth(2)
                out.setframerate(rate)
                out.writeframes(struct.pack(f"<{len(data)}h", *data))
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(source), "-map_metadata", "-1",
                            "-c:a", "libvorbis", "-q:a", "4", str(SOUNDS / f"amethyst-bloom-kill-{kill}.ogg")], check=True)


if __name__ == "__main__":
    frame()
    ring()
    emblem()
    pips()
    sounds()
