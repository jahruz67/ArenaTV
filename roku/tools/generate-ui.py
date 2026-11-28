#!/usr/bin/env python3
"""Generate SceneGraph UI shapes; standard library only, no downloaded artwork."""
from pathlib import Path
import math
import struct
import zlib
import argparse
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.project_config import load_config

def write_png(name, width, height, pixel):
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            rows.extend(pixel(x + .5, y + .5))
    def chunk(kind, value):
        return struct.pack('>I', len(value)) + kind + value + struct.pack('>I', zlib.crc32(kind + value) & 0xffffffff)
    data = b'\x89PNG\r\n\x1a\n'
    data += chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0))
    data += chunk(b'IDAT', zlib.compress(bytes(rows), 9))
    data += chunk(b'IEND', b'')
    (OUT / name).write_bytes(data)

def coverage(x, y, width, height, radius, inset=0):
    qx = abs(x - width / 2) - (width / 2 - radius)
    qy = abs(y - height / 2) - (height / 2 - radius)
    distance = math.hypot(max(qx, 0), max(qy, 0)) + min(max(qx, qy), 0) - radius + inset
    return max(0., min(1., .5 - distance))

def shape(name, width, height, radius, color, border=None, thickness=1):
    def pixel(x, y):
        outer = coverage(x, y, width, height, radius)
        if border:
            inner = coverage(x, y, width, height, radius, thickness)
            if color is None:
                return (*border, round(255 * (outer - inner)))
            return tuple(round(color[i] * inner + border[i] * (outer - inner)) for i in range(3)) + (round(255 * outer),)
        return (*color, round(255 * outer))
    write_png(name, width, height, pixel)

def card_mask(x, y):
    outside = 1 - coverage(x, y, 320, 236, 12)
    border = coverage(x, y, 320, 236, 12) - coverage(x, y, 320, 236, 12, 1)
    alpha = outside + border
    if alpha == 0:
        return (0, 0, 0, 0)
    return tuple(round((BG[i] * outside + BORDER[i] * border) / alpha) for i in range(3)) + (round(255 * alpha),)

def generate(output, settings):
    global OUT, BG, SURFACE, BORDER, FOCUS
    OUT = Path(output)
    OUT.mkdir(parents=True, exist_ok=True)
    def rgb(key):
        value = settings['theme.' + key].removeprefix('#')
        return tuple(int(value[i:i+2], 16) for i in (0, 2, 4))
    BG, SURFACE, BORDER, FOCUS = (rgb(key) for key in ('background', 'surface', 'border', 'focusRing'))
    shape('pill.png', 132, 44, 22, (255, 255, 255))
    shape('pill-focus.png', 132, 44, 22, None, FOCUS, 2)
    shape('badge.png', 104, 28, 6, (255, 255, 255))
    shape('dot.png', 10, 10, 5, (255, 255, 255))
    shape('card.png', 320, 236, 12, SURFACE, BORDER)
    shape('card-focus.png', 320, 236, 12, None, FOCUS, 3)

    write_png('card-mask.png', 320, 236, card_mask)
    write_png('card-shade.png', 320, 180, lambda x, y: (*BG, round(190 * (y / 180) ** 2 + 30 * (1 - y / 180))))
    write_png('hero-shade.png', 1152, 252, lambda x, y: (*BG, round(255 * max(.23 + .45 * (y / 252) ** 2, .98 - .75 * (x / 1152) ** 2))))
    write_png('hero-mask.png', 1152, 252, lambda x, y: (*BG, round(255 * (1 - coverage(x, y, 1152, 252, 16)))))
    print(f'Generated {len(list(OUT.glob("*.png")))} UI textures in {OUT}')

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=Path(__file__).resolve().parents[1] / 'images/ui')
    args = parser.parse_args()
    generate(args.output, load_config())
