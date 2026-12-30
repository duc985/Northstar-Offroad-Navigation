#!/usr/bin/env python3
"""Writes app/src/main/res/drawable/splash_icon.xml: the compass rose on contour lines, shown while Northstar starts.

    pip install numpy matplotlib
    python3 tools/splash/make_splash.py

Android 12+ shows only the circle in the middle of the icon: 288 x 288 dp, visible radius 96 dp. The contour lines fade
out before its edge. They belong to invented hills, not to a real place.
"""
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np

OUT = Path(__file__).resolve().parents[2] / "app/src/main/res/drawable/splash_icon.xml"
SIZE, VISIBLE = 288, 96
CENTER = SIZE / 2
NIGHT = "04141B"                                  # NorthstarColors.Night
LINE, INDEX_LINE = "#3A879D", "#5FB4CB"           # every fifth contour line is stronger, as on a map
LONG, DIAGONAL, NORTH = ("#D8E8ED", "#6E94A1"), ("#7FA9B6", "#3B6573"), ("#FF5A4D", "#B3261E")   # light and dark half
ROSE_SCALE = 2.3
HILLS = [                                         # x, y, height, width, length, turned by
    (-52, -40, 1.15, 44, 30, .5), (48, -52, .95, 34, 40, -.4), (62, 38, 1.1, 42, 28, .7),
    (-38, 56, .9, 48, 30, -.3), (0, 0, .45, 60, 60, 0), (-88, 14, .6, 26, 34, 0),
]


def smooth(points, closed):
    """Path through the points (Catmull-Rom as cubic curves), so that few of them are enough."""
    n = len(points)
    at = (lambda i: points[i % n]) if closed else (lambda i: points[min(max(i, 0), n - 1)])
    text = lambda p: f"{p[0] + CENTER:.1f},{p[1] + CENTER:.1f}"
    path = "M" + text(points[0])
    for i in range(n if closed else n - 1):
        a, b, c, d = at(i - 1), at(i), at(i + 1), at(i + 2)
        path += f" C{text(b + (c - a) / 6)} {text(c - (d - b) / 6)} {text(c)}"
    return path


def contours():
    """(path, is index line) for each contour line."""
    axis = np.linspace(-VISIBLE - 2, VISIBLE + 2, 150)
    x, y = np.meshgrid(axis, axis)
    height = .05 * np.sin(x / 15 + 1) * np.cos(y / 19)
    for cx, cy, h, sx, sy, turn in HILLS:
        u = (x - cx) * np.cos(turn) + (y - cy) * np.sin(turn)
        v = -(x - cx) * np.sin(turn) + (y - cy) * np.cos(turn)
        height += h * np.exp(-(u / sx) ** 2 - (v / sy) ** 2)
    for level, line in enumerate(plt.contour(x, y, height, levels=np.arange(.2, 1.7, .115)).get_paths()):
        for part in line.to_polygons(closed_only=False):
            if len(part) < 12:
                continue
            closed = np.allclose(part[0], part[-1])
            points = part[::7] if len(part) > 60 else part[::2]
            if not closed:
                points = np.vstack([points, part[-1]])
            elif np.allclose(points[0], points[-1]):
                points = points[:-1]
            yield smooth(points, closed), level % 5 == 0


def rose():
    """(path, color): the rose of drawable/northstar_logo.xml, its north point in red."""
    def triangles(shapes):
        point = lambda x, y: f"{CENTER + (x - 54) * ROSE_SCALE:.2f},{CENTER + (y - 54) * ROSE_SCALE:.2f}"
        return " ".join("M" + " L".join(point(*p) for p in shape) + " Z" for shape in shapes)

    def turned(shape):                            # the same shape for all four directions, north first
        shapes = [shape]
        for _ in range(3):
            shapes.append([(108 - y, x) for x, y in shapes[-1]])
        return shapes

    middle = (54, 54)
    diagonal_light = turned([(67.43, 40.57), (54, 49), middle])
    diagonal_dark = turned([(67.43, 40.57), middle, (59, 54)])
    light = turned([(54, 23), (49.76, 49.76), middle])
    dark = turned([(54, 23), middle, (58.24, 49.76)])
    yield triangles(diagonal_light), DIAGONAL[0]
    yield triangles(diagonal_dark), DIAGONAL[1]
    yield triangles(light[1:]), LONG[0]
    yield triangles(dark[1:]), LONG[1]
    yield triangles(light[:1]), NORTH[0]
    yield triangles(dark[:1]), NORTH[1]


def main():
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Start screen: compass rose on contour lines of invented hills. Written by tools/splash/make_splash.py -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    xmlns:aapt="http://schemas.android.com/aapt" xmlns:tools="http://schemas.android.com/tools"',
        f'    android:width="{SIZE}dp" android:height="{SIZE}dp" android:viewportWidth="{SIZE}" android:viewportHeight="{SIZE}"',
        '    tools:ignore="VectorPath,VectorRaster">',
    ]
    for path, index in sorted(contours(), key=lambda c: c[1]):
        color, width = (INDEX_LINE, 1.4) if index else (LINE, 0.9)
        lines.append(f'    <path android:strokeColor="{color}" android:strokeWidth="{width}" android:strokeLineJoin="round"')
        lines.append(f'        android:pathData="{path}" />')
    lines += [
        "    <!-- hides the lines behind the rose and fades them out towards the edge of the visible circle -->",
        f'    <path android:pathData="M40,40 H{SIZE - 40} V{SIZE - 40} H40 Z">',
        '        <aapt:attr name="android:fillColor">',
        f'            <gradient android:type="radial" android:centerX="{CENTER:.0f}" android:centerY="{CENTER:.0f}" android:gradientRadius="{VISIBLE}">',
    ]
    for offset, alpha in ((0, "FF"), (.45, "E0"), (.66, "26"), (.8, "33"), (.97, "FF"), (1, "FF")):
        lines.append(f'                <item android:offset="{offset}" android:color="#{alpha}{NIGHT}" />')
    lines += ["            </gradient>", "        </aapt:attr>", "    </path>"]
    for path, color in rose():
        lines.append(f'    <path android:fillColor="{color}" android:pathData="{path}" />')
    OUT.write_text("\n".join(lines + ["</vector>", ""]), encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
