#!/usr/bin/env python3
"""Writes app/src/main/res/drawable/splash_icon.xml: the Northstar logo above two mountain ranges, shown while Northstar starts.

    python3 tools/splash/make_splash.py

Android 12+ shows only the circle in the middle of the icon: 288 x 288 dp, visible radius 96 dp. Everything stays inside it
(checked below), the ranges fade out towards both sides.
"""
import re
from math import hypot
from pathlib import Path

RES = Path(__file__).resolve().parents[2] / "app/src/main/res/drawable"
SIZE, VISIBLE = 288, 96
NIGHT = "#04141B"                                 # NorthstarColors.Night
NEAR_COLOR, FAR_COLOR = "F7FBFC", "4C9DB3"
LOGO_SCALE, LOGO_Y = 1.55, 101                    # the logo's center is at (54, 54) in northstar_logo.xml
NEAR = [
    (67, 197), (73, 190), (77, 193), (88, 165), (93, 169), (104, 142), (111, 157), (116, 153), (128, 178), (134, 174), (147, 192),
    (158, 176), (163, 181), (178, 153), (184, 160), (193, 136), (203, 160), (208, 156), (216, 186), (219, 184), (222, 196),
]
FAR = [
    (62, 190), (74, 172), (80, 177), (94, 160), (120, 182), (147, 159), (154, 166), (160, 161), (176, 180), (206, 158), (214, 170),
    (219, 166), (228, 186),
]


def path(points):
    return "M" + " L".join(f"{x},{y}" for x, y in points)


def ridge(points, color, width):
    left, right = points[0][0], points[-1][0]
    stops = ((0, "00"), (.16, "FF"), (.84, "FF"), (1, "00"))
    return [
        f'    <path android:strokeWidth="{width}" android:strokeLineJoin="round" android:strokeLineCap="round"',
        f'        android:pathData="{path(points)}">',
        '        <aapt:attr name="android:strokeColor">',
        f'            <gradient android:type="linear" android:startX="{left}" android:startY="0" android:endX="{right}" android:endY="0">',
        *(f'                <item android:offset="{at}" android:color="#{alpha}{color}" />' for at, alpha in stops),
        "            </gradient>",
        "        </aapt:attr>",
        "    </path>",
    ]


def main():
    center = SIZE / 2
    reach = [hypot(x - center, y - center) for x, y in NEAR + FAR] + [abs(LOGO_Y - 31 * LOGO_SCALE - center)]
    assert max(reach) < VISIBLE, "outside of the circle Android shows"
    # The logo as it is: every path of northstar_logo.xml
    logo = re.findall(r"<path .*?/>", (RES / "northstar_logo.xml").read_text(encoding="utf-8"), re.S)
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Start screen: the logo above two mountain ranges. Written by tools/splash/make_splash.py -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"',
        '    xmlns:tools="http://schemas.android.com/tools" tools:ignore="VectorRaster"',
        f'    android:width="{SIZE}dp" android:height="{SIZE}dp" android:viewportWidth="{SIZE}" android:viewportHeight="{SIZE}">',
        *ridge(FAR, FAR_COLOR, 2),
        "    <!-- the near range hides the far one -->",
        f'    <path android:fillColor="{NIGHT}" android:pathData="{path(NEAR)} Z" />',
        *ridge(NEAR, NEAR_COLOR, 3),
        f'    <group android:scaleX="{LOGO_SCALE}" android:scaleY="{LOGO_SCALE}"',
        f'        android:translateX="{center - 54 * LOGO_SCALE:.1f}" android:translateY="{LOGO_Y - 54 * LOGO_SCALE:.1f}">',
        *("        " + re.sub(r"\s+", " ", p) for p in logo),
        "    </group>",
        "</vector>",
        "",
    ]
    (RES / "splash_icon.xml").write_text("\n".join(lines), encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
