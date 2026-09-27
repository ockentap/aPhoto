#!/usr/bin/env python3
"""aPhoto launcher-icon candidates: SVG -> browser render -> comparison sheet.

One generator produces every output that has to agree (the sheet, the Android vectors, the legacy
PNG mipmaps) so the art cannot drift between them.

Rendering needs playwright and a Chromium/Chrome binary (set CHROME_PATH if it is not on PATH);
the sheet itself is composed with PIL.

Run:  python3 make_icons.py sheet            # candidate sheet -> $APHOTO_ICON_OUT/sheet.png
      python3 make_icons.py resources A      # write the Android resources for candidate A
"""
import math
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
OUT = Path(os.environ.get("APHOTO_ICON_OUT", "/tmp/aphoto-icons"))
BG_TOP = "#101A24"
BG_BOT = "#080A0D"
AMBER = "#FFC46B"
CREAM = "#F2E7D5"
SLATE = "#0B0F14"

VIEW = 432.0            # design canvas
SAFE_R = 132.0          # radius 33 of the 108-viewport safe circle, at this scale
MASKED_LAYER_SAFE = 33.0


# ----------------------------------------------------------------- path helpers
def pt(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def fmt(v):
    s = ("%.2f" % v).rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def roundrect(x1, y1, x2, y2, r):
    return (f"M {fmt(x1 + r)},{fmt(y1)} H {fmt(x2 - r)} A {fmt(r)},{fmt(r)} 0 0 1 {fmt(x2)},{fmt(y1 + r)} "
            f"V {fmt(y2 - r)} A {fmt(r)},{fmt(r)} 0 0 1 {fmt(x2 - r)},{fmt(y2)} H {fmt(x1 + r)} "
            f"A {fmt(r)},{fmt(r)} 0 0 1 {fmt(x1)},{fmt(y2 - r)} V {fmt(y1 + r)} "
            f"A {fmt(r)},{fmt(r)} 0 0 1 {fmt(x1 + r)},{fmt(y1)} Z")


def circle(cx, cy, r):
    return (f"M {fmt(cx - r)},{fmt(cy)} A {fmt(r)},{fmt(r)} 0 1 0 {fmt(cx + r)},{fmt(cy)} "
            f"A {fmt(r)},{fmt(r)} 0 1 0 {fmt(cx - r)},{fmt(cy)} Z")


def polyline(points, close=False):
    d = "M " + " L ".join(f"{fmt(x)},{fmt(y)}" for x, y in points)
    return d + (" Z" if close else "")


def arcs(cx, cy, radii, a0, a1, spread=0.0):
    """Concentric ridge arcs, each shortened a little so the print has gaps like a real one."""
    out = []
    n = len(radii)
    for i, r in enumerate(radii):
        lo = a0 + (spread * i / max(n - 1, 1))
        hi = a1 - (spread * i / max(n - 1, 1))
        x0, y0 = pt(cx, cy, r, lo)
        x1, y1 = pt(cx, cy, r, hi)
        large = 1 if abs(hi - lo) > 180 else 0
        sweep = 1 if hi > lo else 0
        out.append(f"M {fmt(x0)},{fmt(y0)} A {fmt(r)},{fmt(r)} 0 {large} {sweep} {fmt(x1)},{fmt(y1)}")
    return out


class Art:
    def __init__(self):
        self.paths = []       # (d, stroke|None, stroke_width|None, fill|None)
        self.box = [1e9, 1e9, -1e9, -1e9]

    def _grow(self, x, y, pad=0.0):
        self.box[0] = min(self.box[0], x - pad)
        self.box[1] = min(self.box[1], y - pad)
        self.box[2] = max(self.box[2], x + pad)
        self.box[3] = max(self.box[3], y + pad)

    def stroke(self, d, color, w, box=None):
        self.paths.append((d, color, w, None))
        for x, y in (box or []):
            self._grow(x, y, w / 2.0)
        return self

    def fill(self, d, color, box=None):
        self.paths.append((d, None, None, color))
        for x, y in (box or []):
            self._grow(x, y)
        return self

    def half_diagonal(self):
        w = self.box[2] - self.box[0]
        h = self.box[3] - self.box[1]
        return math.hypot(w / 2.0, h / 2.0)


# ----------------------------------------------------------------- candidates
def frame(a, x1=-36.0, y1=-28.0, x2=36.0, y2=28.0, sw=7.0, col=AMBER):
    a.stroke(roundrect(x1, y1, x2, y2, 9), col, sw, [(x1, y1), (x2, y2)])
    return (x1, y1, x2, y2)


def sun(a, cx=-20.0, cy=-13.0, r=6.5, col=AMBER):
    a.fill(circle(cx, cy, r), col, [(cx - r, cy - r), (cx + r, cy + r)])


def ridge_print(a, cx, cy, radii, col=CREAM, sw=5.0, a0=180.0, a1=360.0, spread=14.0, core=True):
    for d in arcs(cx, cy, radii, a0, a1, spread):
        a.stroke(d, col, sw, [(cx - max(radii), cy - max(radii)), (cx + max(radii), cy + max(radii))])
    if core:
        r = radii[0]
        x, y = pt(cx, cy, r, 304)
        a.fill(circle(x, y, sw * 0.75), col, [(x - sw, y - sw), (x + sw, y + sw)])


def cand_a():
    """A landscape photo glyph: frame, sun, mountain."""
    a = Art()
    frame(a)
    sun(a)
    a.stroke(polyline([(-31, 21), (-4, -7), (12, 9), (23, 0), (31, 8)]), AMBER, 7.0,
             [(-31, 21), (-4, -7), (31, 8)])
    return a


def cand_b():
    """The frame holds a fingerprint instead of a landscape."""
    a = Art()
    frame(a)
    sun(a, cx=-24.0, cy=-17.0, r=5.5)
    ridge_print(a, 4.0, 8.0, [9.0, 16.0, 23.0], sw=4.6, a0=178.0, a1=362.0, spread=10.0)
    return a


def cand_c():
    """A framed photo with a padlock shackle over it: this photo is locked."""
    a = Art()
    a.stroke(f"M -19,-24 A 19,19 0 0 1 19,-24", AMBER, 8.0, [(-19, -43), (19, -43), (0, -24)])
    frame(a, -33.0, -22.0, 33.0, 30.0, sw=7.5)
    sun(a, cx=-17.0, cy=-4.0, r=6.0)
    a.stroke(polyline([(-27, 23), (-2, -1), (13, 13), (27, 0)]), AMBER, 6.5,
             [(-27, 23), (-2, -1), (27, 0)])
    return a


def cand_d():
    """A portrait photo card with a fingerprint stamped across its lower edge."""
    a = Art()
    frame(a, -30.0, -32.0, 30.0, 26.0, sw=7.0)
    sun(a, cx=-15.0, cy=-18.0, r=5.5)
    a.stroke(polyline([(-25, 19), (-3, -1), (11, 11), (25, 1)]), AMBER, 6.0, [(-25, 19), (-3, -1), (25, 1)])
    ridge_print(a, -2.0, 16.0, [8.5, 15.0, 21.5], sw=4.6, a0=176.0, a1=364.0, spread=10.0, core=False)
    return a


def cand_e():
    """A photo glyph sitting at the core of a fingerprint."""
    a = Art()
    ridge_print(a, 0.0, 6.0, [13.0, 22.0, 31.0], sw=5.4, a0=178.0, a1=362.0, spread=13.0, core=False)
    frame(a, -17.0, -14.0, 17.0, 14.0, sw=5.0)
    sun(a, cx=-9.5, cy=-6.0, r=3.2)
    a.stroke(polyline([(-13, 10), (-1.5, -1.5), (5.5, 5.5), (13, -1)]), AMBER, 4.2,
             [(-13, 10), (-1.5, -1.5), (13, -1)])
    return a


def cand_f():
    """The frame holds a bold fingerprint (few, thick ridges) instead of a landscape."""
    a = Art()
    frame(a, sw=8.0)
    sun(a, cx=-23.0, cy=-16.0, r=6.0)
    ridge_print(a, 0.0, 12.0, [11.0, 20.0, 29.0], sw=7.0, a0=186.0, a1=354.0, spread=8.0)
    return a


def cand_g():
    """The landscape glyph, with two thick ridges sitting under it like a signature."""
    a = Art()
    frame(a, sw=8.0)
    sun(a, cx=-22.0, cy=-15.0, r=6.0)
    a.stroke(polyline([(-30, 12), (-7, -12), (7, 0), (18, -11)]), AMBER, 7.0,
             [(-30, 12), (-7, -12), (18, -11)])
    ridge_print(a, 0.0, 24.0, [15.0, 24.0], sw=7.5, a0=196.0, a1=344.0, spread=0.0, core=False)
    return a


def cand_h():
    """Just a lock, and a photo behind it: one sun inside a bold padlock body."""
    a = Art()
    a.stroke("M -20,-14 A 20,20 0 0 1 20,-14", AMBER, 10.0, [(-20, -34), (20, -34), (0, -14)])
    a.stroke(roundrect(-32, -12, 32, 30, 13), AMBER, 9.0, [(-32, -12), (32, 30)])
    sun(a, cx=0.0, cy=7.0, r=8.5)
    return a


def cand_i():
    """Print with a core: staggered ridges, unequal widths and a dot, so it cannot read as a rainbow."""
    a = Art()
    frame(a, sw=8.0)
    ridges = [(29.0, 3.0, 188.0, 352.0), (22.0, 3.0, 202.0, 338.0), (15.0, 2.6, 216.0, 324.0)]
    for r, w, a0, a1 in ridges:
        for d in arcs(0.0, 24.0, [r], a0, a1):
            a.stroke(d, CREAM, w + 2.6, [(0, 24 - r), (0, 24 + r)])
    a.fill(circle(0.0, 22.0, 3.6), CREAM, [(-4, 18), (4, 26)])
    a.stroke("M -8,34 L -8,28", CREAM, 3.0, [(-8, 34)])
    a.stroke("M 8,34 L 8,28", CREAM, 3.0, [(8, 34)])
    return a


def cand_j():
    """The frame holds a bold keyhole: unambiguously locked, no ambiguity at 48px."""
    a = Art()
    frame(a, sw=8.0)
    a.fill(circle(0.0, 2.0, 8.0), AMBER, [(-8, -6), (8, 10)])
    a.fill(polyline([(-5.0, 6.0), (5.0, 6.0), (8.0, 24.0), (-8.0, 24.0)], close=True), AMBER,
            [(-8, 6), (8, 24)])
    return a


CANDIDATES = [
    ("A", "landscape photo glyph", cand_a),
    ("B", "fingerprint in the frame", cand_b),
    ("C", "photo under a padlock", cand_c),
    ("D", "photo card + fingerprint", cand_d),
    ("E", "photo inside a fingerprint", cand_e),
    ("F", "bold print in the frame", cand_f),
    ("G", "landscape + print below", cand_g),
    ("H", "bold lock, sun inside", cand_h),
    ("I", "print with a core dot", cand_i),
    ("J", "keyhole in the frame", cand_j),
]
DESC = {c[0]: c[1] for c in CANDIDATES}
ART = {c[0]: c[2]() for c in CANDIDATES}


# ----------------------------------------------------------------- svg / vector
def svg_for(letter, art, width=VIEW, art_radius=SAFE_R, rounded_bg=True):
    k = art_radius / art.half_diagonal()
    bg = (f'<rect x="0" y="0" width="{VIEW}" height="{VIEW}" rx="{96 if rounded_bg else 0}" fill="url(#bg)"/>')
    body = []
    for d, stroke, sw, fill in art.paths:
        s = f'<path d="{d}"'
        if fill:
            s += f' fill="{fill}"'
        else:
            s += ' fill="none"'
        if stroke:
            s += f' stroke="{stroke}" stroke-width="{fmt(sw)}" stroke-linecap="round" stroke-linejoin="round"'
        body.append(s + "/>")
    g = f'<g transform="translate({VIEW / 2},{VIEW / 2}) scale({k:.5f})">' + "".join(body) + "</g>"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{width}" '
            f'viewBox="0 0 {VIEW} {VIEW}">'
            f'<defs><linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">'
            f'<stop offset="0" stop-color="{BG_TOP}"/><stop offset="1" stop-color="{BG_BOT}"/>'
            f'</linearGradient></defs>{bg}{g}</svg>')


def vector_xml(art, art_radius=MASKED_LAYER_SAFE, translate=54.0, viewport=108.0):
    """Adaptive-icon foreground: art centred in a 108 viewport, clipped to the 66dp safe circle."""
    k = art_radius / art.half_diagonal()
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           f'    android:width="{fmt(viewport)}dp"',
           f'    android:height="{fmt(viewport)}dp"',
           f'    android:viewportWidth="{fmt(viewport)}"',
           f'    android:viewportHeight="{fmt(viewport)}">',
           '    <group',
           f'        android:translateX="{fmt(translate)}"',
           f'        android:translateY="{fmt(translate)}"',
           f'        android:scaleX="{k:.5f}"',
           f'        android:scaleY="{k:.5f}">']
    for d, stroke, sw, fill in art.paths:
        attrs = [f'android:pathData="{d}"',
                 f'android:fillColor="{fill}"' if fill else 'android:fillColor="#00000000"']
        if stroke:
            attrs += [f'android:strokeColor="{stroke}"',
                      f'android:strokeWidth="{fmt(sw)}"',
                      'android:strokeLineCap="round"',
                      'android:strokeLineJoin="round"']
        out.append('        <path')
        for at in attrs:
            out.append('            ' + at)
        out.append('            />')
    out += ['    </group>', '</vector>', '']
    return "\n".join(out)


# ----------------------------------------------------------------- render
def render(svg_text, path, size):
    svg_file = OUT / (path.stem + ".svg")
    svg_file.write_text(svg_text)
    script = OUT / "_shot.py"
    script.write_text(f'''
import os
import sys
from playwright.sync_api import sync_playwright
BROWSER = os.environ.get("CHROME_PATH", "chromium")
with sync_playwright() as p:
    b = p.chromium.launch(executable_path=BROWSER, headless=True,
        args=["--no-sandbox", "--disable-setuid-sandbox", "--disable-blink-features=AutomationControlled"])
    pg = b.new_page(viewport={{"width": {size}, "height": {size}}}, device_scale_factor=1)
    pg.goto("file://{svg_file}", wait_until="load")
    pg.wait_for_timeout(250)
    pg.query_selector("svg").screenshot(path="{path}")
    b.close()
''')
    subprocess.run([sys.executable, str(script)], check=True, capture_output=True)
    return path


def sheet(letters=None, name="sheet.png"):
    from PIL import Image, ImageDraw, ImageFont

    OUT.mkdir(parents=True, exist_ok=True)
    picks = [c for c in CANDIDATES if letters is None or c[0] in letters]
    big = [render(svg_for(c[0], ART[c[0]]), OUT / f"{c[0]}_432.png", 432) for c in picks]

    row_h = 236
    canvas = Image.new("RGB", (1000, row_h * len(big) + 44), (245, 245, 247))
    draw = ImageDraw.Draw(canvas)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 30)
        small = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 20)
    except Exception:
        font = ImageFont.load_default()
        small = font

    for i, (letter, desc, _) in enumerate(picks):
        y = i * row_h + 6
        icon = Image.open(big[i]).convert("RGB")
        # rendered square + circle-masked (what the launcher mask actually shows)
        masked = Image.new("RGB", icon.size, (245, 245, 247))
        mask = Image.new("L", icon.size, 0)
        ImageDraw.Draw(mask).ellipse((2, 2, icon.size[0] - 3, icon.size[1] - 3), fill=255)
        masked.paste(icon, (0, 0), mask)
        canvas.paste(icon.resize((200, 200), Image.LANCZOS), (20, y + 18))
        canvas.paste(masked.resize((200, 200), Image.LANCZOS), (232, y + 18))
        canvas.paste(icon.resize((96, 96), Image.LANCZOS), (444, y + 70))
        canvas.paste(icon.resize((48, 48), Image.LANCZOS), (552, y + 94))
        canvas.paste(masked.resize((48, 48), Image.LANCZOS), (612, y + 94))
        draw.text((676, y + 60), letter, font=font, fill=(20, 20, 20))
        draw.text((676, y + 100), desc, font=small, fill=(90, 90, 90))
        draw.text((20, y + 222), "icon        mask", font=small, fill=(140, 140, 140))
        draw.text((552, y + 150), "48px  48 masked", font=small, fill=(140, 140, 140))
    out = OUT / name
    canvas.save(out)
    print("sheet:", out)


def resources(letter):
    """Everything that ships, for the chosen candidate."""
    from PIL import Image

    art = ART[letter]
    res = ROOT / "app/src/main/res"
    (res / "drawable").mkdir(parents=True, exist_ok=True)

    (res / "drawable/ic_launcher_foreground.xml").write_text(vector_xml(art, MASKED_LAYER_SAFE))
    (res / "drawable/ic_mark.xml").write_text(vector_xml(art, 46.0))   # in-app mark: fills the box

    (res / "drawable/ic_launcher_background.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
        f'    <gradient android:type="linear" android:angle="270"\n'
        f'        android:startColor="{BG_TOP}" android:endColor="{BG_BOT}" />\n'
        '</shape>\n')

    (res / "mipmap-anydpi-v26").mkdir(parents=True, exist_ok=True)
    (res / "mipmap-anydpi-v26/ic_launcher.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '</adaptive-icon>\n')

    master = render(svg_for(letter, art), OUT / f"{letter}_432.png", 432)
    icon = Image.open(master).convert("RGBA")
    for name, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
        d = res / f"mipmap-{name}"
        d.mkdir(parents=True, exist_ok=True)
        icon.resize((px, px), Image.LANCZOS).save(d / "ic_launcher.png")
    icon.resize((512, 512), Image.LANCZOS).save(DOCS / "icon-512.png")

    # circle-masked preview to look at before building
    preview = Image.new("RGBA", icon.size, (245, 245, 247, 255))
    m = Image.new("L", icon.size, 0)
    ImageDraw_ellipse(m)
    preview.paste(icon, (0, 0), m)
    preview.convert("RGB").resize((200, 200), Image.LANCZOS).save(OUT / "preview_masked.png")
    (DOCS / f"icon-final.svg").write_text(svg_for(letter, art))
    print("resources written for", letter)


def ImageDraw_ellipse(mask):
    from PIL import ImageDraw
    ImageDraw.Draw(mask).ellipse((2, 2, mask.size[0] - 3, mask.size[1] - 3), fill=255)


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "sheet"
    if mode == "sheet":
        sheet()
    elif mode == "sheet2":
        sheet(letters=["A", "F", "G", "H"], name="sheet2.png")
    elif mode == "sheet3":
        sheet(letters=["F", "I", "J", "H"], name="sheet3.png")
    else:
        resources(sys.argv[2])
