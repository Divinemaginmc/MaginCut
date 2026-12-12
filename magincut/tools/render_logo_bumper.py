#!/usr/bin/env python3
"""Rebuild the bundled silent studio reveal. Requires Pillow and ffmpeg with libx264."""
from pathlib import Path
import math
import os
import subprocess

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'src/crates/magincut-android/android/app/src/main/assets/studio'
FONTS = ROOT / 'src/crates/concat-text/fonts'
FPS = 30
SECONDS = 2.6
MINT = (97, 237, 186)
INK = (17, 39, 34)
BLADES = [
    [(5, 22.6), (10.3, 9.4), (14, 9.4), (18.1, 15.7), (15.7, 19.2), (12.3, 14), (8.9, 22.6)],
    [(14.6, 22.6), (23.1, 9.4), (27, 9.4), (22.5, 22.6), (18.7, 22.6), (21.2, 15.4), (16.6, 22.6)],
]


def ease(value):
    return 1 - (1 - min(1, max(0, value))) ** 3


def matte(width, height):
    image = Image.new('RGB', (width, height))
    short = min(width, height)
    pixels = image.load()
    for y in range(height):
        for x in range(width):
            d = ((x - width * .53) ** 2 + (y - height * .44) ** 2) / (short * .47) ** 2
            glow = math.exp(-1.8 * d)
            vignette = max(0, 1 - (x / width * 2 - 1) ** 4) * max(0, 1 - (y / height * 2 - 1) ** 4)
            pixels[x, y] = tuple(round((base + glow * light) * vignette) for base, light in [(7, 17), (10, 48), (12, 38)])
    return image


def mark(p, t):
    size = 384  # downsample the vector and its mask together for antialiased edges
    u = size / 32
    mask = Image.new('L', (size, size))
    ImageDraw.Draw(mask).rounded_rectangle((1, 1, size - 2, size - 2), 8 * u, fill=255)
    tile = Image.new('RGB', (size, size), MINT)
    draw = ImageDraw.Draw(tile)
    for index, blade in enumerate(BLADES):
        move = 1 - ease((t - (.22 + index * .1)) / .57)
        side = -1 if index == 0 else 1
        draw.polygon([((x + side * 25 * move) * u, (y - side * 10 * move) * u) for x, y in blade], fill=INK)
    if .47 < t < 1.31:
        x = (-26 + (t - .47) / .84 * 76) * u
        shine = Image.new('RGBA', tile.size)
        pen = ImageDraw.Draw(shine)
        for i in range(-52, 53):
            v = x + i
            pen.line((v, 0, v - 175, size), fill=(255, 255, 255, int(108 * (1 - abs(i) / 53))))
        tile.paste(shine, (0, 0), shine)
    tile.putalpha(mask.point(lambda v: round(v * p)))
    return tile


def text(draw, center, value, face, color, tracking=0):
    if not tracking:
        draw.text(center, value, font=face, fill=color, anchor='mm')
        return
    positions = [face.getlength(c) for c in value]
    x = center[0] - (sum(positions) + (len(value) - 1) * tracking) / 2
    for c, w in zip(value, positions):
        draw.text((x, center[1]), c, font=face, fill=color, anchor='lm')
        x += w + tracking


def render(shape, width, height):
    short = min(width, height)
    base = matte(width, height)
    title = ImageFont.truetype(str(FONTS / 'SpaceGrotesk-Bold.ttf'), round(short * .101))
    small = ImageFont.truetype(str(FONTS / 'Inter-SemiBold.ttf'), round(short * .021))
    output = OUTPUT / f'logo_reveal_{shape}.mp4'
    command = [os.environ.get('FFMPEG', 'ffmpeg'), '-hide_banner', '-loglevel', 'error', '-y',
               '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{width}x{height}', '-r', str(FPS), '-i', 'pipe:0',
               '-an', '-c:v', 'libx264', '-preset', 'medium', '-crf', '20', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', str(output)]
    with subprocess.Popen(command, stdin=subprocess.PIPE) as encoder:
        for i in range(round(SECONDS * FPS)):
            t = i / FPS
            fade = min(ease(t / .49), ease((SECONDS - t) / .29))
            canvas = Image.blend(Image.new('RGB', base.size), base, fade)
            p = ease((t - .12) / .62)
            typography = ease((t - .55) / .65) * fade
            tile_width = max(1, round(short * .182 * (.76 + .24 * p)))
            tile = mark(p * fade, t).resize((tile_width, tile_width), Image.Resampling.LANCZOS)
            cx, cy = width / 2, height / 2 - short * .109 + (1 - p) * short * .03
            canvas.paste(tile, (round(cx - tile_width / 2), round(cy - tile_width / 2)), tile)
            layer = Image.new('RGBA', base.size)
            pen = ImageDraw.Draw(layer)
            word_y = height / 2 + short * (.081 + .03 * (1 - typography))
            alpha = int(255 * typography)
            text(pen, (cx, word_y), 'MaginCut', title, (246, 249, 250, alpha))
            text(pen, (cx, word_y + short * .085), 'MOTION STUDIO', small, (*MINT, alpha), short * .0075)
            canvas.paste(layer, (0, 0), layer)
            encoder.stdin.write(canvas.tobytes())
        encoder.stdin.close()
        if encoder.wait() != 0:
            raise RuntimeError(f'ffmpeg failed creating {output}')


if __name__ == '__main__':
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for dimensions in [('portrait', 720, 1280), ('landscape', 1280, 720), ('square', 720, 720)]:
        render(*dimensions)
