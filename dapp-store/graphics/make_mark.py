"""reved's mark: a shield made of three leaves. Draws the shapes in a 108-unit box (the adaptive
icon's grid) and writes them into the launcher and notification icons, the app's Mark.kt and the
store graphics. Prints the path data as JSON.

Needs shapely. Run from the repository root: python3 dapp-store/graphics/make_mark.py
"""
import json
import sys

from shapely.geometry import Polygon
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
# Three leaves from one stem. The side leaves' outer edges trace a shield: pointed tips at its
# top corners, sides that round into the point at the bottom. Their inner edges curve back like a
# leaf's, so a notch opens between each side leaf and the centre one, as in the first lotus.
outer = cubic(BOTTOM, (36, 78), (21, 60), (22, 24))
inner = cubic((22, 24), (40, 30), (51, 52), BOTTOM)
left_leaf = Polygon(outer + inner[1:-1])
right_leaf = Polygon(mirror(outer) + mirror(inner)[1:-1])

# The centre leaf runs from the stem up past the side leaves' tips.
centre_left = cubic(BOTTOM, (38, 70), (41, 34), (54, 17))
centre = Polygon(centre_left + mirror(centre_left)[::-1][1:])
# A midrib down the centre leaf, cut through so it shows in one colour too.
rib = Polygon(cubic((54, 80), (53.2, 66), (53.2, 46), (54, 31), 24) + cubic((54, 31), (54.8, 46), (54.8, 66), (54, 80), 24)[1:-1]).buffer(0.55)

GAP = 2.4
cut = centre.buffer(GAP, join_style=1)
parts = []
for leaf in (left_leaf, right_leaf):
    g = leaf.difference(cut)
    # Keep the leaf itself, not slivers by the stem; soften the cut corners a touch.
    g = max(getattr(g, "geoms", [g]), key=lambda x: x.area)
    parts.append(g.buffer(-0.5).buffer(0.5).simplify(0.03))
shield = left_leaf.union(right_leaf)

def ring(coords):
    xs = list(coords)
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in xs[:-1]) + " Z"


def path(poly):
    """Outline, then any holes: fill with the even-odd rule."""
    return " ".join([ring(poly.exterior.coords)] + [ring(i.coords) for i in poly.interiors])


centre = centre.simplify(0.03)
centre_cut = centre.difference(rib).simplify(0.03)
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
        "<!-- Written by dapp-store/graphics/make_mark.py: reved's mark, a shield of three leaves. -->\n"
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

/** reved's mark, a shield of three leaves, as path data in the adaptive icon's 108-unit grid. */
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
