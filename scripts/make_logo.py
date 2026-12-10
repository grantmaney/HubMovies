"""
Draws Reaper's app icon and TV banner (original art, made here). Run: python scripts/make_logo.py

The mark is a scythe (white curved handle with a grip, amber crescent blade) on the app's graphite;
the banner adds "Reaper" in Instrument Serif, the app's display face. The in-app LogoMark
(ui/components/HubUi.kt) draws the same shapes.
Writes:
  app/src/main/res/mipmap-*/ic_launcher.png    48-192 px (the TV's app list and the PC window)
  app/src/main/res/drawable-xhdpi/tv_banner.png 640x360 (the Google TV apps row)
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
SERIF = RES / "font/instrument_serif.ttf"

INK = (11, 14, 19)
SURFACE = (26, 31, 43)
TEXT = (238, 241, 246)
AMBER = (242, 179, 61)
S = 4  # supersampling


def qb(p0, c, p1, n=160):
    """Points along a quadratic curve."""
    return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * c[0] + t * t * p1[0],
             (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * c[1] + t * t * p1[1]) for t in (k / n for k in range(n + 1))]


def stamp(d, pts, w, fill):
    """A round-ended stroke along [pts] (smooth at any curve)."""
    r = w / 2
    for p in pts:
        d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=fill)


def mark(img, x, y, size):
    """The scythe in a [size] square at (x, y), on a 100-unit grid (LogoMark in HubUi.kt matches):
    a white, gently curved handle with a grip, and an amber crescent blade."""
    d = ImageDraw.Draw(img)
    u = size / 100
    P = lambda a, b: (x + a * u, y + b * u)
    stamp(d, qb(P(70, 6), P(46, 52), P(54, 96)), 10 * u, TEXT)
    stamp(d, qb(P(55, 58), P(62, 57), P(70, 60), 30), 8 * u, TEXT)
    d.polygon(qb(P(72, 8), P(22, -10), P(2, 64)) + qb(P(2, 64), P(18, 18), P(68, 22)), fill=AMBER)


def background(w, h, radius=0):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    grad = Image.new("RGBA", (w, h))
    gd = ImageDraw.Draw(grad)
    for yy in range(h):
        k = yy / max(1, h - 1)
        c = tuple(round(SURFACE[i] + (INK[i] - SURFACE[i]) * k) for i in range(3))
        gd.line([(0, yy), (w, yy)], fill=c + (255,))
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, h - 1], radius=radius, fill=255)
    img.paste(grad, (0, 0), mask)
    return img


def icon(px):
    n = px * S
    img = background(n, n, radius=int(n * 0.22))
    m = n * 0.66
    mark(img, (n - m) / 2, (n - m) / 2 - n * 0.01, m)
    return img.resize((px, px), Image.LANCZOS)


def banner():
    w, h = 640 * S, 360 * S
    img = background(w, h)
    d = ImageDraw.Draw(img)
    m = h * 0.44
    word = ImageFont.truetype(str(SERIF), int(h * 0.30))
    text = "Reaper"
    ww = d.textlength(text, font=word)
    gap = -m * 0.02  # the scythe's box has room on its right; pull the word in a little
    x = (w - (m + gap + ww)) / 2
    mark(img, x, (h - m) / 2, m)
    # Center the word's cap height on the banner's middle.
    top, bottom = word.getbbox("R")[1], word.getbbox("R")[3]
    d.text((x + m + gap, h / 2 - (top + bottom) / 2), text, font=word, fill=TEXT)
    return img.convert("RGB").resize((640, 360), Image.LANCZOS)


if __name__ == "__main__":
    for folder, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        icon(px).save(RES / f"mipmap-{folder}/ic_launcher.png", optimize=True)
    banner().save(RES / "drawable-xhdpi/tv_banner.png", optimize=True)
    print("icons and banner written")
