"""BarkBark Assistant's icon, drawn the BarkBark suite's way (C:\\work\\barkbark suite assets):
an orange tile, a white ticked checkbox cut in a ring around the paw badge, the badge on top.

    python tools/make_icon.py                 # writes docs/ and app/src/main/res/mipmap-*/
    python tools/make_icon.py --preview DIR   # also writes DIR/preview.png (launcher masks, small sizes)

Two forms come out of the one glyph (the same split as BarkBark Shopping List's make_icon.py):

  - The suite's standard icon (rounded tile, badge in the top-left corner), for the README, a
    GitHub release and a store listing: docs/logo.png and docs/icons/icon-<N>.png.

  - Android's adaptive launcher icon. A launcher masks the icon to its own shape, which would clip
    a badge in the tile's corner. So the tile is the background layer (the colour, full bleed) and
    the foreground layer holds the standard icon without its tile, FG_SHARE of the layer wide and
    centred: the badge and glyph then lie inside the 66dp circle no launcher clips, and the badge
    keeps its size and place relative to the glyph.
    The monochrome layer (Android 13+ themed icons) is the cut glyph with the bare paw in the hole.
"""
import importlib.util
import os
import sys

from PIL import Image, ImageChops, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
ASSETS = os.environ.get('BARKBARK_ASSETS', r'C:\work\barkbark suite assets')

COLOR = (232, 113, 10)       # #E8710A, the app's tile colour; also res/values/colors.xml and the UI accent
GLYPH_SHARE = 0.74           # the glyph's long side, as a share of the icon's side
STORE_SIZES = (48, 96, 192, 256, 512)

# Adaptive icon: 108dp layers, the launcher shows the middle 72dp and never clips the middle
# 66dp circle. With the standard icon 55dp wide the badge's far edge is 33dp from the centre.
FG_SHARE = 55 / 108
DENSITIES = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}


def _load(name, *parts):
    spec = importlib.util.spec_from_file_location(name, os.path.join(ASSETS, *parts))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


paw_badge = _load('paw_badge', 'paw_badge.py')
make_app_icon = _load('make_app_icon', 'apps', 'make_app_icon.py')

# The glyph in its own coordinates (x right, y down): a rounded checkbox outline and a bold tick
# that breaks out of its top-right side. The box's top-left corner may go under the badge; the
# tick, which is what reads, stays clear of it.
SQUARE = (0.06, 0.16, 0.78, 0.88)        # left, top, right, bottom of the box's stroke centre
SQUARE_RADIUS = 0.15
SQUARE_STROKE = 0.085
TICK = ((0.25, 0.47), (0.43, 0.65), (0.94, 0.14))
TICK_STROKE = 0.115
GAP = 0.055                               # clear space between the tick and the box outline
BOX = (SQUARE[0] - SQUARE_STROKE / 2, TICK[2][1] - TICK_STROKE / 2,
       TICK[2][0] + TICK_STROKE / 2, SQUARE[3] + SQUARE_STROKE / 2)


def glyph(n):
    """The white glyph on an n x n transparent layer, its box centred, long side GLYPH_SHARE of n."""
    ss = 2 if n < 1024 else 1          # drawn larger and scaled down, for smooth edges
    m = n * ss
    bw, bh = BOX[2] - BOX[0], BOX[3] - BOX[1]
    k = GLYPH_SHARE * m / max(bw, bh)
    ox = (m - bw * k) / 2 - BOX[0] * k
    oy = (m - bh * k) / 2 - BOX[1] * k

    def pt(p):
        return (ox + p[0] * k, oy + p[1] * k)

    def polyline(d, points, width, fill):
        """A polyline with round ends and joints."""
        pts = [pt(p) for p in points]
        d.line(pts, fill=fill, width=int(round(width * k)), joint='curve')
        r = width * k / 2
        for x, y in pts:
            d.ellipse([x - r, y - r, x + r, y + r], fill=fill)

    # The box outline as a mask, with a band around the tick erased so the tick stands apart.
    box = Image.new('L', (m, m), 0)
    ImageDraw.Draw(box).rounded_rectangle(
        [pt(SQUARE[:2]), pt(SQUARE[2:])], radius=SQUARE_RADIUS * k,
        outline=255, width=int(round(SQUARE_STROKE * k)))
    band = Image.new('L', (m, m), 0)
    polyline(ImageDraw.Draw(band), TICK, TICK_STROKE + 2 * GAP, 255)
    box = ImageChops.subtract(box, band)

    tick = Image.new('L', (m, m), 0)
    polyline(ImageDraw.Draw(tick), TICK, TICK_STROKE, 255)

    alpha = ImageChops.lighter(box, tick)
    img = Image.new('RGBA', (m, m), (255, 255, 255, 0))
    img.putalpha(alpha)
    return img.resize((n, n), Image.LANCZOS) if ss > 1 else img


def bare(size):
    """The standard icon without its tile: the cut glyph and the badge, size x size."""
    n = size * make_app_icon.SCALE
    return paw_badge.stamp(paw_badge.cut(glyph(n)).resize((size, size), Image.LANCZOS))


def mono(size):
    """The same in one colour (only its alpha is used): the cut glyph, and the paw in the hole."""
    n = size * make_app_icon.SCALE
    img = paw_badge.cut(glyph(n)).resize((size, size), Image.LANCZOS)
    diameter = size * paw_badge.BADGE_RATIO
    mark = paw_badge.paw(int(diameter * paw_badge.PAW_RATIO * paw_badge.SCALE))
    side = int(round(diameter * paw_badge.PAW_RATIO))
    mark = mark.resize((side, side), Image.LANCZOS)
    mark.putalpha(mark.getchannel('A').point(lambda a: 255 if a > 127 else a * 2))
    mark.paste((255, 255, 255), (0, 0, side, side), mark.getchannel('A'))
    centre = size * (paw_badge.INSET_RATIO + paw_badge.BADGE_RATIO / 2)
    img.alpha_composite(mark, (int(round(centre - side / 2)), int(round(centre - side / 2))))
    return img


def layer(px, draw):
    """An adaptive-icon layer, px x px, with draw(size) centred at FG_SHARE of its width."""
    size = int(round(px * FG_SHARE))
    img = Image.new('RGBA', (px, px), (0, 0, 0, 0))
    img.alpha_composite(draw(size), ((px - size) // 2, (px - size) // 2))
    return img


def build():
    out = []
    icons = os.path.join(ROOT, 'docs', 'icons')
    os.makedirs(icons, exist_ok=True)
    for s in STORE_SIZES:
        path = os.path.join(icons, 'icon-%d.png' % s)
        make_app_icon.icon(s, glyph, COLOR).save(path)
        out.append(path)
    logo = os.path.join(ROOT, 'docs', 'logo.png')
    make_app_icon.icon(256, glyph, COLOR).save(logo)
    out.append(logo)
    res = os.path.join(ROOT, 'app', 'src', 'main', 'res')
    for density, px in DENSITIES.items():
        folder = os.path.join(res, 'mipmap-' + density)
        os.makedirs(folder, exist_ok=True)
        for name, draw in (('ic_launcher_foreground.png', bare), ('ic_launcher_monochrome.png', mono)):
            path = os.path.join(folder, name)
            layer(px, draw).save(path)
            out.append(path)
    return out


def preview(folder):
    """One sheet: the adaptive icon under three launcher masks and themed, then the standard
    icon at small sizes. For checking by eye; not part of the app."""
    os.makedirs(folder, exist_ok=True)
    px, cell, pad = 432, 288, 24
    crop = (px - cell) // 2              # the 72dp a launcher shows, out of 108dp
    fg = layer(px, bare).crop((crop, crop, crop + cell, crop + cell))
    mo = layer(px, mono).crop((crop, crop, crop + cell, crop + cell))
    big = cell * 4

    def masked(radius_share, back, front):
        mask = Image.new('L', (big, big), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, big - 1, big - 1], radius=radius_share * big, fill=255)
        tile = Image.new('RGBA', (cell, cell), back + (255,))
        tile.alpha_composite(front)
        tile.putalpha(mask.resize((cell, cell), Image.LANCZOS))
        return tile

    themed = Image.new('RGBA', (cell, cell), (0, 0, 0, 0))
    themed.paste((208, 228, 255, 255), (0, 0), mo.getchannel('A'))
    cells = [masked(0.5, COLOR, fg), masked(0.32, COLOR, fg), masked(0.18, COLOR, fg),
             masked(0.5, (38, 50, 66), themed)]
    small = [make_app_icon.icon(s, glyph, COLOR) for s in (192, 96, 48, 32, 24)]
    width = pad + len(cells) * (cell + pad)
    sheet = Image.new('RGBA', (width, pad * 3 + cell + 192), (24, 24, 24, 255))
    for i, im in enumerate(cells):
        sheet.alpha_composite(im, (pad + i * (cell + pad), pad))
    x = pad
    for im in small:
        sheet.alpha_composite(im, (x, pad * 2 + cell + (192 - im.height)))
        x += im.width + pad
    path = os.path.join(folder, 'preview.png')
    sheet.save(path)
    return path


if __name__ == '__main__':
    for p in build():
        print(os.path.relpath(p, ROOT))
    if len(sys.argv) == 3 and sys.argv[1] == '--preview':
        print(preview(sys.argv[2]))
