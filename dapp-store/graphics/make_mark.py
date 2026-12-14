"""Rede's mark: a shield made of three leaves. Draws the shapes in a 108-unit box (the adaptive
icon's grid) and writes them into the launcher and notification icons, the app's Mark.kt and the
store graphics. Prints the path data as JSON.

Needs shapely. Run from the repository root: python3 dapp-store/graphics/make_mark.py
"""
import json
import sys

from shapely.geometry import LineString, Polygon
from shapely.affinity import scale


def cubic(p0, p1, p2, p3, n=48):
    out = []
    for i in range(n + 1):
        t = i / n
        a, b, c, d = (1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t ** 2, t ** 3
        out.append((a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0], a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1]))
    return out


def mirror(pts):
    return [(108 - x, y) for x, y in pts]


BOTTOM = (54, 87)
# Three leaves from one stem. The side leaves' outer edges trace a shield. Their tips bend outward
# and a little over, so the shield's top corners end in soft curls, and every point is rounded.
outer = cubic(BOTTOM, (32, 80), (17, 60), (22, 24), 96)
inner = cubic((22, 24), (38, 27), (52, 52), BOTTOM, 96)
left_leaf = Polygon(outer + inner[1:-1]).buffer(0)


def curl(x, y, top=44, out=0.026, over=0.014):
    """Bends the leaf's top outward and down, more the higher it is."""
    d = max(0.0, top - y)
    return (x - out * d * d, y + over * d * d)


left_leaf = Polygon([curl(x, y) for x, y in left_leaf.exterior.coords]).buffer(0)
left_leaf = left_leaf.buffer(-2.8, join_style=1).buffer(2.8, join_style=1)  # round the tip and the base
right_leaf = scale(left_leaf, xfact=-1, yfact=1, origin=(54, 0))

# The centre leaf runs from the stem up past the side leaves' tips, with a rounded tip.
centre_left = cubic(BOTTOM, (37, 70), (40, 33), (54, 17), 96)
centre = Polygon(centre_left + mirror(centre_left)[::-1][1:]).buffer(0)
centre = centre.buffer(-3.0, join_style=1).buffer(3.0, join_style=1)
# A midrib down the centre leaf, cut through so it shows in one colour too.
rib = LineString(cubic((54, 79), (53.4, 64), (53.4, 46), (54, 32), 32)).buffer(0.55, cap_style=1)

GAP = 2.4
cut = centre.buffer(GAP, join_style=1)
parts = []
for leaf in (left_leaf, right_leaf):
    g = leaf.difference(cut)
    # Keep the leaf itself, not slivers by the stem; round the corners the cut leaves.
    g = max(getattr(g, "geoms", [g]), key=lambda x: x.area)
    parts.append(g.buffer(-1.7, join_style=1).buffer(1.7, join_style=1).simplify(0.02))
shield = left_leaf.union(right_leaf)

def ring(coords):
    xs = list(coords)
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in xs[:-1]) + " Z"


def path(poly):
    """Outline, then any holes: fill with the even-odd rule."""
    return " ".join([ring(poly.exterior.coords)] + [ring(i.coords) for i in poly.interiors])


centre = centre.simplify(0.02)
centre_cut = centre.difference(rib).simplify(0.02)
mark = {"left": path(parts[0]), "right": path(parts[1]), "centre": path(centre_cut), "centre_solid": path(centre), "bounds": [round(v, 2) for v in shield.union(centre).bounds]}
json.dump(mark, sys.stdout)

L, R, C = mark["left"], mark["right"], mark["centre"]
RES = "app/src/main/res/drawable/"


def vector(paths, size, box, group):
    body = "".join(
        f'\n        <path\n            android:fillColor="{col}"\n            android:fillType="evenOdd"\n            android:pathData="{d}" />'
        for d, col in paths
    )
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Written by dapp-store/graphics/make_mark.py: Rede's mark, a shield of three leaves. -->\n"
        f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{size}dp"\n    android:height="{size}dp"\n'
        f'    android:viewportWidth="{box}"\n    android:viewportHeight="{box}">\n    <group {group}>{body}\n    </group>\n</vector>\n'
    )


# Launcher: scaled so the top corners stay inside the adaptive icon's 66 dp safe circle.
launcher = 'android:pivotX="54" android:pivotY="54" android:scaleX="0.78" android:scaleY="0.78" android:translateY="1"'
open(RES + "ic_launcher_foreground.xml", "w").write(vector([(L, "#4FA77A"), (R, "#8FD9AD"), (C, "#BDEFCF")], 108, 108, launcher))
open(RES + "ic_launcher_monochrome.xml", "w").write(vector([(L, "#FFFFFF"), (R, "#FFFFFF"), (C, "#FFFFFF")], 108, 108, launcher))
# Notifications: the mark alone, filling a 24 dp status-bar icon.
open(RES + "ic_guard.xml", "w").write(vector([(L, "#FFFFFFFF"), (R, "#FFFFFFFF"), (C, "#FFFFFFFF")], 24, 72, 'android:translateX="-18" android:translateY="-17"'))

kt = f'''package app.reved.ui.components

// Written by dapp-store/graphics/make_mark.py. Edit the script, not this file.

/** Rede's mark, a shield of three leaves, as path data in the adaptive icon's 108-unit grid. */
object Mark {{
    /** The mark's box in that grid: left, top, right, bottom. */
    val bounds = floatArrayOf({", ".join(f"{v}f" for v in mark["bounds"])})
    const val LEFT = "{L}"
    const val RIGHT = "{R}"
    /** The centre leaf with its midrib cut out (fill even-odd). */
    const val CENTRE = "{C}"
}}
'''
open("app/src/main/java/app/reved/ui/components/Mark.kt", "w").write(kt)

# Store graphics: the three paths inside graphics.html's <g id="lotus">.
import re
G = "dapp-store/graphics/graphics.html"
html = open(G).read()
lotus = (
    '<g id="lotus">\n      <!-- Rede\'s mark, a shield of three leaves: written by make_mark.py. -->\n'
    f'      <path fill="#4FA77A" d="{L}"/>\n      <path fill="#8FD9AD" d="{R}"/>\n'
    f'      <path fill="#BDEFCF" fill-rule="evenodd" d="{C}"/>\n    </g>'
)
open(G, "w").write(re.sub(r'<g id="lotus">.*?</g>', lambda _: lotus, html, count=1, flags=re.S))
