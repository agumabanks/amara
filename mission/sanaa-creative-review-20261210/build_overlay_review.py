#!/usr/bin/env python3
"""Measured OPPO UI simulations. Never claims the review artwork was posted."""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw
import render_review as art

def build(root):
    out = root / 'final'
    board = Image.new('RGB', (1104, 840), '#e9e9e3')
    art.text(board, 'OPPO / MEASURED EXPANDED-CAPTION SIMULATION', (20, 17), 27, art.INK)
    art.text(board, 'Actual closing artwork; UI positions measured on the published original. No new post.',
             (20, 56), 21, art.INK, 'Medium')
    for i, concept in enumerate('ABC'):
        im = Image.open(out / f'{concept}-closing.png').convert('RGBA')
        ui = Image.new('RGBA', im.size, (0, 0, 0, 0))
        d = ImageDraw.Draw(ui)
        d.rounded_rectangle((195, 29, 1028, 147), 35, fill=(0, 0, 0, 115))
        art.text(ui, 'Search', (246, 65), 36, 'white', 'Medium')
        # Account/expanded caption starts at device y625; playback origin is y64.
        # (625 - 64) * 1080/720 = 841.5 source pixels.
        for y in range(842, 1920):
            d.line((0, y, 1080, y), fill=(0, 0, 0, round(75 + 80*(y-842)/1078)))
        art.text(ui, '@sanaamedia', (41, 867), 37, 'white')
        art.text(ui, 'Blue doctors kit', (41, 945), 39, 'white', 'Medium')
        art.text(ui, 'Skoolies', (41, 1008), 37, 'white', 'Medium')
        art.text(ui, '80,000/= per piece', (41, 1071), 37, 'white', 'Medium')
        art.text(ui, 'WhatsApp +256709771810', (41, 1134), 35, 'white', 'Medium')
        art.text(ui, 'Expanded caption continues…', (41, 1285), 34, 'white', 'Medium')
        art.text(ui, 'Measured occupied area', (41, 1360), 30, 'white', 'Medium')
        for y in (890, 1100, 1305, 1510, 1730):
            d.ellipse((936, y, 1012, y+76), outline='white', width=4)
        d.line((0, 841, 880, 841), fill=art.GREEN, width=3)
        im.alpha_composite(ui)
        im.convert('RGB').resize((348, 619), Image.Resampling.LANCZOS).save(out/f'{concept}-overlay-simulation.png')
        board.paste(im.convert('RGB').resize((348, 619), Image.Resampling.LANCZOS), (12+i*368, 120))
        art.text(board, concept+' / STEADY CLOSE', (14+i*368, 763), 23, art.INK)
    art.text(board, 'Product, name, full amount, unit and full WhatsApp stay above the caption boundary.',
             (18, 806), 21, art.INK, 'Medium')
    board.save(out/'expanded-caption-clearance.png')

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('root', type=Path)
    build(parser.parse_args().root)
