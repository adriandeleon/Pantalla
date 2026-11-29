#!/usr/bin/env python3
"""Renders the Pantalla icon (same geometry as pantalla.svg) and writes every format the app and
installers use: pantalla.png (1024), pantalla.ico (Windows), pantalla.icns (macOS) and the
window-icon PNGs in src/main/resources/pantalla/. Needs Pillow. Run: python3 render.py"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

S = 4                      # supersampling factor
N = 1024 * S
HERE = Path(__file__).parent
RES = HERE.parent.parent / "src/main/resources/pantalla"

def hexrgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))

def gradient(size, c1, c2, diagonal):
    w, h = size
    g = Image.new("RGB", size)
    px = g.load()
    a, b = hexrgb(c1), hexrgb(c2)
    for y in range(h):
        for x in range(0, w, 1):
            t = ((x / w + y / h) / 2) if diagonal else y / h
            px[x, y] = tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))
    return g

def paste_rounded(img, box, radius, fill_img):
    x0, y0, x1, y1 = [v * S for v in box]
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((x0, y0, x1, y1), radius * S, fill=255)
    layer = fill_img.resize((x1 - x0, y1 - y0)) if fill_img.size != (x1 - x0, y1 - y0) else fill_img
    full = Image.new("RGBA", img.size)
    full.paste(layer, (x0, y0))
    img.paste(full, (0, 0), mask)

def render():
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # background tile
    paste_rounded(img, (32, 32, 992, 992), 216, gradient((240, 240), "#6366F1", "#7C3AED", True))
    d = ImageDraw.Draw(img)
    white = (255, 255, 255, 255)
    # monitor
    d.rounded_rectangle([v * S for v in (168, 216, 856, 680)], 56 * S, fill=white)
    paste_rounded(img, (212, 260, 812, 636), 24, gradient((150, 94), "#1E1B4B", "#312E81", False))
    d.rectangle([v * S for v in (468, 676, 556, 752)], fill=white)
    d.rounded_rectangle([v * S for v in (340, 744, 684, 796)], 26 * S, fill=white)
    # brightness symbol
    amber = hexrgb("#FBBF24") + (255,)
    cx, cy, r = 512 * S, 448 * S, 76 * S
    d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=amber)
    w = 30 * S
    for i in range(8):
        a = math.radians(i * 45)
        p1 = (cx + math.cos(a) * 108 * S, cy + math.sin(a) * 108 * S)
        p2 = (cx + math.cos(a) * 146 * S, cy + math.sin(a) * 146 * S)
        d.line([p1, p2], fill=amber, width=w)
        for px, py in (p1, p2):     # round caps
            d.ellipse((px - w / 2, py - w / 2, px + w / 2, py + w / 2), fill=amber)
    return img.resize((1024, 1024), Image.LANCZOS)

icon = render()
icon.save(HERE / "pantalla.png")
icon.save(HERE / "pantalla.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
icon.save(HERE / "pantalla.icns")
RES.mkdir(parents=True, exist_ok=True)
for size in (16, 32, 48, 64, 128, 256):
    icon.resize((size, size), Image.LANCZOS).save(RES / f"icon-{size}.png")
print("wrote", ", ".join(p.name for p in sorted(HERE.glob("pantalla.*"))), "and", len(list(RES.glob("icon-*.png"))), "window icons")
