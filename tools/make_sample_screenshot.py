"""Draws the sample "profits" screenshot bundled with the app (assets/sample_profits.png).

It copies the look of a generic futures-trading screen, with no real platform's name or logo,
and shows a SOL position that could never have happened: an entry price of 182.40 on
8 Dec 2026, when SOL traded around 65. Run: python3 tools/make_sample_screenshot.py
"""
from PIL import Image, ImageDraw, ImageFont

W, H = 1080, 1500
BG, CARD, MUTED, TEXT, GREEN = (14, 17, 22), (24, 28, 36), (132, 142, 156), (234, 236, 239), (14, 203, 129)
F = "/usr/share/fonts/opentype/inter/Inter-{}.otf"
def font(w, s): return ImageFont.truetype(F.format(w), s)

img = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(img)
d.text((60, 70), "Positions (1)", font=font("SemiBold", 44), fill=TEXT)
d.text((60, 140), "SAMPLE  ·  made by reved to show a fake profit screen", font=font("Regular", 28), fill=MUTED)

d.rounded_rectangle((40, 220, W - 40, 1380), radius=28, fill=CARD)
d.text((80, 260), "SOLUSDT Perpetual", font=font("Bold", 50), fill=TEXT)
d.rounded_rectangle((80, 335, 300, 385), radius=10, fill=(40, 46, 58))
d.text((100, 342), "Cross 20x", font=font("Medium", 30), fill=GREEN)

d.text((80, 440), "Unrealized PNL (USDT)", font=font("Regular", 30), fill=MUTED)
d.text((80, 485), "+4,812.33", font=font("Bold", 64), fill=GREEN)
d.text((640, 440), "ROI", font=font("Regular", 30), fill=MUTED)
d.text((640, 485), "+695.72%", font=font("Bold", 64), fill=GREEN)

cols = [80, 420, 760]
rows = [
    [("Size (USDT)", "13,728.00"), ("Margin (USDT)", "686.40"), ("Margin Ratio", "3.21%")],
    [("Entry Price", "182.40"), ("Mark Price", "245.85"), ("Liq. Price", "174.92")],
]
y = 640
for row in rows:
    for x, (label, value) in zip(cols, row):
        d.text((x, y), label, font=font("Regular", 30), fill=MUTED)
        d.text((x, y + 46), value, font=font("SemiBold", 42), fill=TEXT)
    y += 170

d.line((80, 990, W - 80, 990), fill=(44, 50, 62), width=2)
d.text((80, 1030), "Opened", font=font("Regular", 30), fill=MUTED)
d.text((80, 1076), "2026-12-08 21:14:07", font=font("Medium", 36), fill=TEXT)
d.rounded_rectangle((80, 1200, 510, 1300), radius=18, fill=(40, 46, 58))
d.text((205, 1228), "Close", font=font("SemiBold", 38), fill=TEXT)
d.rounded_rectangle((570, 1200, W - 80, 1300), radius=18, fill=GREEN)
d.text((650, 1228), "Withdraw profit", font=font("SemiBold", 38), fill=BG)

img.save("app/src/main/assets/sample_profits.png", optimize=True)
