#!/usr/bin/env python3
import argparse
from pathlib import Path

from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

CORE = Path(__file__).resolve().parent.parent / "core/src/main"
GLYPHS = {
    0xE30D: "sun", 0xE32B: "moon", 0xE302: "partly-day", 0xE32E: "partly-night", 0xE33D: "cloudy",
    0xE313: "fog-day", 0xE346: "fog-night", 0xE308: "showers-day", 0xE333: "showers-night",
    0xE30A: "flurries-day", 0xE327: "flurries-night", 0xE318: "rain", 0xE31A: "snow", 0xE3AD: "sleet", 0xE31D: "thunder",
    0xE34C: "sunrise", 0xE34D: "sunset", 0xE34B: "wind", 0xE373: "humidity", 0xE371: "rain-today", 0xE36B: "uv", 0xE372: "pressure",
    0xE38D: "moon-new", 0xE390: "moon-waxing-crescent", 0xE394: "moon-first-quarter", 0xE398: "moon-waxing-gibbous",
    0xE39B: "moon-full", 0xE39E: "moon-waning-gibbous", 0xE3A2: "moon-last-quarter", 0xE3A5: "moon-waning-crescent",
    0xF012C: "check", 0xF0156: "close", 0xF0140: "down", 0xF0142: "right", 0xF0143: "up", 0xF0208: "visibility",
}

ADVANCE = 1600
SIDE = 1800


def read_icons(text):
    icons = {}
    for line in text.splitlines():
        if line.startswith("= "):
            rows = icons.setdefault(line[2:], [])
        elif line:
            rows.append(line)
    return icons


def draw(rows, cell, left, top):
    pen = TTGlyphPen(None)
    for y, row in enumerate(rows):
        x = 0
        while x < len(row):
            end = x
            while end < len(row) and row[end] != ".":
                end += 1
            if end > x:
                x0, x1 = round(left + x * cell), round(left + end * cell)
                y0, y1 = round(top - y * cell), round(top - (y + 1) * cell)
                pen.moveTo((x0, y0))
                pen.lineTo((x1, y0))
                pen.lineTo((x1, y1))
                pen.lineTo((x0, y1))
                pen.closePath()
            x = end + 1
    return pen.glyph()


def main():
    argparse.ArgumentParser(
        description="Make nerd_symbols_pixel.ttf: nerd_symbols.ttf with the glyphs of assets/pixel-icons.txt drawn over its own. Needs fontTools."
    ).parse_args()
    icons = read_icons((CORE / "assets/pixel-icons.txt").read_text())
    font = TTFont(CORE / "res/font/nerd_symbols.ttf")
    glyf, hmtx, cmap = font["glyf"], font["hmtx"], font.getBestCmap()
    sun = glyf[cmap[0xE30D]]
    middle = (sun.yMax + sun.yMin) / 2
    for code, name in GLYPHS.items():
        rows = icons[name]
        glyph_name = cmap.get(code)
        if glyph_name is None:
            glyph_name = f"u{code:X}"
            font.setGlyphOrder(font.getGlyphOrder() + [glyph_name])
            for table in font["cmap"].tables:
                if table.format == 12:
                    table.cmap[code] = glyph_name
        glyph = draw(rows, SIDE / len(rows), (ADVANCE - SIDE) / 2, middle + SIDE / 2)
        glyf[glyph_name] = glyph
        glyph.recalcBounds(glyf)
        hmtx[glyph_name] = (ADVANCE, glyph.xMin)
    for record in font["name"].names:
        if record.nameID in (1, 4, 6, 16):
            record.string = "SymbolsPixel" if record.nameID == 6 else "Symbols Pixel"
    font.save(CORE / "res/font/nerd_symbols_pixel.ttf")


if __name__ == "__main__":
    main()
