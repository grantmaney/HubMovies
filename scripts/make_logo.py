"""
Draws Hub Movies' app icon and TV banner (original art, made here). Run: python scripts/make_logo.py

Sports LIVE's sibling (its scripts/make_logo.py): the same white play button on graphite, with
an amber dot where Sports LIVE has its red "on air" dot, and "Hub Movies" in plain white (no
colored tag: white "Hub" + an orange pill would look like another site's logo).
Writes:
  app/src/main/res/mipmap-*/ic_launcher.png    48-192 px (the TV's app list and the PC window)
  app/src/main/res/drawable-xhdpi/tv_banner.png 640x360 (the Google TV apps row)
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
FONT = RES / "font/manrope.ttf"

INK = (11, 14, 19)
SURFACE = (26, 31, 43)
TEXT = (238, 241, 246)
AMBER = (242, 179, 61)
S = 4  # supersampling


def mark(img, x, y, size):
    """The mark in a [size] square at (x, y): a soft-cornered play button and an amber dot."""
    d = ImageDraw.Draw(img)
    h = size * 0.62
    cx, cy = x + size * 0.47, y + size * 0.55
    tri = Image.new("L", img.size, 0)
    td = ImageDraw.Draw(tri)
    pts = [(cx - h * 0.40, cy - h / 2), (cx - h * 0.40, cy + h / 2), (cx + h * 0.48, cy)]
    td.polygon(pts, fill=255)
    td.line(pts + [pts[0]], fill=255, width=int(h * 0.16), joint="curve")
    for p in pts:
        r = h * 0.08
        td.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=255)
    img.paste(TEXT + (255,) if img.mode == "RGBA" else TEXT, (0, 0), tri)
    dx, dy, r = x + size * 0.80, y + size * 0.20, size * 0.11
    d.ellipse([dx - r, dy - r, dx + r, dy + r], fill=AMBER)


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
    mark(img, (n - m) / 2, (n - m) / 2, m)
    return img.resize((px, px), Image.LANCZOS)


def font(weight, size):
    f = ImageFont.truetype(str(FONT), size)
    try:
        f.set_variation_by_axes([weight])
    except Exception:
        pass
    return f


def banner():
    w, h = 640 * S, 360 * S
    img = background(w, h)
    d = ImageDraw.Draw(img)
    m = h * 0.36
    word = font(800, int(h * 0.17))
    text = "Hub Movies"
    ww = d.textlength(text, font=word)
    gap = h * 0.07
    x = (w - (m + gap + ww)) / 2
    mark(img, x, (h - m) / 2, m)
    # Center the word's cap height on the banner's middle.
    top, bottom = word.getbbox("H")[1], word.getbbox("H")[3]
    d.text((x + m + gap, h / 2 - (top + bottom) / 2), text, font=word, fill=TEXT)
    return img.convert("RGB").resize((640, 360), Image.LANCZOS)


if __name__ == "__main__":
    for folder, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        icon(px).save(RES / f"mipmap-{folder}/ic_launcher.png", optimize=True)
    banner().save(RES / "drawable-xhdpi/tv_banner.png", optimize=True)
    print("icons and banner written")
