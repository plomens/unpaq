#!/usr/bin/env python3
"""Generate the Unpaq launcher icon foregrounds (432px, drawable-nodpi).

The box now fills the
adaptive safe zone instead of sitting small in the middle, in the same bright
neon language as the 1.1.112 Home icon: thick gradient strokes, a filled bolt
with a white facet, three gems riding the rim, and a baked two-pass glow.
Variants: default / lava / mint / violet / mono (white, no glow).
Run from the repo root:  python3 tools/make-unpaq-icon.py
"""
import io
import math
import pathlib
import cairosvg
from PIL import Image, ImageEnhance, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/res/drawable-nodpi"
DESIGN = ROOT / "design"
PX = 432

PALETTES = {
    "ic_launcher_foreground": (["#A5F3FC", "#818CF8", "#F0ABFC"], ["#ECFEFF", "#67E8F9", "#C084FC"]),
    "ic_launcher_foreground_lava": (["#FDE68A", "#FB923C", "#F43F5E"], ["#FFF7ED", "#FDBA74", "#FB7185"]),
    "ic_launcher_foreground_mint": (["#A7F3D0", "#4ADE80", "#22D3EE"], ["#ECFDF5", "#6EE7B7", "#2DD4BF"]),
    "ic_launcher_foreground_violet": (["#DDD6FE", "#C084FC", "#F472B6"], ["#FAF5FF", "#F0ABFC", "#F9A8D4"]),
}
GEMS = [("#FFCE86", "#F97316"), ("#A5F3FC", "#38BDF8"), ("#6EE7B7", "#22C55E")]
BOLT = "M57.5 52 L46 68.5 L52.5 68.5 L50 79.5 L63.5 62 L57 62 Z"
BOLT_FACET = "M57.5 52 L46 68.5 L50.5 68.5 L56 59 Z"
MINI_BOLT = "M55.8 26.8 L51.8 33.2 L54.2 33.2 L53.2 37.6 L58.2 31.2 L55.6 31.2 Z"

def pentagon(cx, cy, r):
    pts = []
    for i in range(5):
        a = math.radians(-90 + i * 72)
        pts.append(f"{cx + r * math.cos(a):.1f},{cy + r * math.sin(a):.1f}")
    return " ".join(pts)

def gem_svg(cx, cy, r, gid, mono):
    if mono:
        hole = (f"M{cx - 1.8},{cy + 0.5} a1.8,1.8 0 1,0 3.6,0 a1.8,1.8 0 1,0 -3.6,0 Z")
        pts = pentagon(cx, cy, r)
        return (f'<path d="M{pts.replace(" ", " L")} Z {hole}" fill="#FFFFFF" fill-rule="evenodd"/>')
    c1, c2 = GEMS[gid]
    inner = ""
    if gid == 1:
        inner = f'<path d="{MINI_BOLT}" fill="#FFFFFF"/>'
    else:
        inner = f'<circle cx="{cx}" cy="{cy + 0.5}" r="1.8" fill="#FFFFFF" opacity="0.92"/>'
    return (f'<polygon points="{pentagon(cx, cy, r)}" fill="url(#g{gid})" '
            f'stroke="#0A1122" stroke-width="1.3" stroke-linejoin="round"/>{inner}')

def fg_svg(name, stops, bolt_stops, mono=False):
    if mono:
        fg, bolt = "#FFFFFF", "#FFFFFF"
        body_fill, bolt_stroke, facet = "none", "none", ""
        gem_defs, sh_op = "", "0"
        gems = gem_svg(38, 34.5, 7, 0, True) + gem_svg(54, 32, 6.5, 1, True) + gem_svg(70, 34.5, 7, 2, True)
    else:
        f1, f2, f3 = stops; b1, b2, b3 = bolt_stops
        g1, g2 = GEMS[0]; h1, h2 = GEMS[1]; i1, i2 = GEMS[2]
        gem_defs = f"""<linearGradient id="g0" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="{g1}"/><stop offset="100%" stop-color="{g2}"/></linearGradient>
<linearGradient id="g1" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="{h1}"/><stop offset="100%" stop-color="{h2}"/></linearGradient>
<linearGradient id="g2" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="{i1}"/><stop offset="100%" stop-color="{i2}"/></linearGradient>"""
        fg, bolt = "url(#fg)", "url(#bolt)"
        body_fill, bolt_stroke = "url(#body)", "#0A1122"
        facet = f'<path d="{BOLT_FACET}" fill="#FFFFFF" opacity="0.5"/>'
        sh_op = "0.32"
        gems = gem_svg(38, 34.5, 7, 0, False) + gem_svg(54, 32, 6.5, 1, False) + gem_svg(70, 34.5, 7, 2, False)
    defs = "" if mono else f"""<defs>
<linearGradient id="fg" gradientUnits="userSpaceOnUse" x1="14" y1="18" x2="94" y2="96">
<stop offset="0%" stop-color="{stops[0]}"/><stop offset="52%" stop-color="{stops[1]}"/><stop offset="100%" stop-color="{stops[2]}"/>
</linearGradient>
<linearGradient id="body" x1="0" y1="0" x2="0" y2="1">
<stop offset="0%" stop-color="#2F447E"/><stop offset="100%" stop-color="#101B36"/>
</linearGradient>
<linearGradient id="bolt" x1="0" y1="0" x2="0.7" y2="1">
<stop offset="0%" stop-color="{bolt_stops[0]}"/><stop offset="55%" stop-color="{bolt_stops[1]}"/><stop offset="100%" stop-color="{bolt_stops[2]}"/>
</linearGradient>
<clipPath id="bodyClip"><rect x="25.5" y="37" width="57" height="56" rx="10.5"/></clipPath>
{gem_defs}
</defs>"""
    gloss = "" if mono else '<polygon points="27,37 46,37 34,93 25.5,93 25.5,55" fill="#FFFFFF" opacity="0.09"/>'
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
{defs}
<g fill="none" stroke="#000000" stroke-opacity="{sh_op}" stroke-width="5" stroke-linecap="round" transform="translate(0 2)">
<polyline points="26,38 18,29"/><polyline points="82,38 90,29"/>
</g>
<rect x="25.5" y="39" width="57" height="56" rx="10.5" fill="#000000" opacity="{sh_op}"/>
<g clip-path="url(#bodyClip)">{gloss}</g>
<rect x="25.5" y="37" width="57" height="56" rx="10.5" fill="{body_fill}" stroke="{fg}" stroke-width="6.5"/>
<polyline points="26,38 18,29" fill="none" stroke="{fg}" stroke-width="5" stroke-linecap="round"/>
<polyline points="82,38 90,29" fill="none" stroke="{fg}" stroke-width="5" stroke-linecap="round"/>
<path d="{BOLT}" fill="#000000" opacity="{sh_op}" transform="translate(0 1.8)"/>
<path d="{BOLT}" fill="{bolt}" stroke="{bolt_stroke}" stroke-width="1.6" stroke-linejoin="round"/>
{facet}
{gems}
<path d="M14 58 L15 60.8 L17.8 61.8 L15 62.8 L14 65.6 L13 62.8 L10.2 61.8 L13 60.8 Z" fill="#FFFFFF" opacity="0.85"/>
<path d="M94 47 L94.8 49.2 L97 50 L94.8 50.8 L94 53 L93.2 50.8 L91 50 L93.2 49.2 Z" fill="#FFFFFF" opacity="0.6"/>
</svg>
"""

def add_glow(png, px):
    img = Image.open(io.BytesIO(png)).convert("RGBA")
    out = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    for radius, alpha_scale, bright, sat in ((px * 0.05, 0.85, 1.55, 1.4), (px * 0.018, 0.6, 1.8, 1.25)):
        blurred = img.filter(ImageFilter.GaussianBlur(max(1.5, radius)))
        rgb = ImageEnhance.Color(blurred.convert("RGB")).enhance(sat)
        rgb = ImageEnhance.Brightness(rgb).enhance(bright)
        a = blurred.split()[3].point(lambda v: int(v * alpha_scale))
        out.alpha_composite(Image.merge("RGBA", (*rgb.split(), a)))
    out.alpha_composite(img)
    buf = io.BytesIO(); out.save(buf, "PNG")
    return buf.getvalue()

def main():
    OUT.mkdir(parents=True, exist_ok=True); DESIGN.mkdir(parents=True, exist_ok=True)
    default_png = None
    for name, (stops, bstops) in PALETTES.items():
        svg = fg_svg(name, stops, bstops)
        if name == "ic_launcher_foreground":
            (DESIGN / "repack-icon.svg").write_text(svg.replace('viewBox="0 0 108 108"', 'viewBox="0 0 108 108" width="432" height="432"'))
        png = add_glow(cairosvg.svg2png(bytestring=svg.encode(), output_width=PX, output_height=PX), PX)
        (OUT / f"{name}.png").write_bytes(png)
        if name == "ic_launcher_foreground":
            default_png = png
    mono = fg_svg("ic_launcher_foreground_mono", [], [], mono=True)
    (OUT / "ic_launcher_foreground_mono.png").write_bytes(
        cairosvg.svg2png(bytestring=mono.encode(), output_width=PX, output_height=PX))
    (DESIGN / "out").mkdir(parents=True, exist_ok=True)
    Image.open(io.BytesIO(default_png)).save(DESIGN / "out/repack-432.png")
    print("unpaq icon v4 written: box enlarged to safe zone, glow baked, 4 variants + mono")

if __name__ == "__main__":
    main()
