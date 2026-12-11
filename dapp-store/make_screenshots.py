"""Builds the dApp Store screenshots from the app's own screen renders in docs/screens.

Each one is a short serif caption over reved's forest green, with the screen below it in a phone
frame that runs off the bottom edge. Run from the repository root: python3 dapp-store/make_screenshots.py
"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 1080, 2402
FOREST = (11, 58, 36)
MINT = (143, 217, 173)
WHITE = (240, 247, 242)
FONT = "app/src/main/res/font/"

# (file, render, caption line 1, caption line 2, rows of the render to skip at the top).
# The store/ renders are tall and have no nav, so the phone can open on the verdict itself.
SHOTS = [
    ("screenshot-1-warning", "07_warning", "A pause", "before you pay.", 0),
    ("screenshot-2-token", "store/token", "A new coin,", "seen through.", 800),
    ("screenshot-3-fake-profits", "store/profits", "Profits checked", "against real prices.", 560),
    ("screenshot-4-vault", "11_vault_waiting", "Savings that", "can’t be rushed.", 0),
    ("screenshot-5-checked-for-you", "store/automatic", "Your chats, checked", "as they arrive.", 888),
    ("screenshot-6-seeker", "store/fake_skr", "Made for", "Seeker.", 800),
    ("screenshot-7-breach-alerts", "store/alerts", "After a breach,", "the scam that follows.", 256),
    ("screenshot-8-home", "02_home", "Quiet when", "nothing is wrong.", 0),
]


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, img.width - 1, img.height + radius), radius, fill=255)
    out = img.copy()
    out.putalpha(mask)
    return out


def make(name, screen, line1, line2, skip=0):
    canvas = Image.new("RGB", (W, H), FOREST)
    draw = ImageDraw.Draw(canvas)
    roman = ImageFont.truetype(FONT + "instrument_serif_regular.ttf", 104)
    italic = ImageFont.truetype(FONT + "instrument_serif_italic.ttf", 104)
    for i, (text, font, colour) in enumerate([(line1, roman, WHITE), (line2, italic, MINT)]):
        w = draw.textlength(text, font=font)
        draw.text(((W - w) / 2, 150 + i * 112), text, font=font, fill=colour)

    # The phone: the screen render in a dark bezel, bleeding off the bottom.
    pw = 860
    shot = Image.open(f"docs/screens/{screen}.png").convert("RGB")
    shot = shot.crop((0, skip, shot.width, shot.height))
    shot = shot.resize((pw, round(shot.height * pw / shot.width)), Image.LANCZOS)
    bezel = 14
    top = 470
    frame = Image.new("RGB", (pw + bezel * 2, H - top + 80), (2, 9, 5))
    frame = rounded(frame, 70)
    # A thin lighter rim, so the frame reads as a phone and not a flat slab.
    ImageDraw.Draw(frame).rounded_rectangle((1, 1, frame.width - 2, frame.height + 70), 70, outline=(96, 136, 112), width=3)
    screen_mask = Image.new("L", (pw, shot.height), 0)
    ImageDraw.Draw(screen_mask).rounded_rectangle((0, 0, pw - 1, shot.height + 60), 58, fill=255)
    frame.paste(shot, (bezel, bezel), screen_mask)

    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle(((W - frame.width) / 2, top + 30, (W + frame.width) / 2, H + 100), 70, fill=(0, 0, 0, 110))
    shadow = shadow.filter(ImageFilter.GaussianBlur(40))
    canvas.paste(shadow, (0, 0), shadow)
    # A soft mint glow, so a dark screen still parts from the dark green page.
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(glow).rounded_rectangle(((W - frame.width) / 2 - 6, top - 6, (W + frame.width) / 2 + 6, H + 100), 76, fill=(143, 217, 173, 70))
    glow = glow.filter(ImageFilter.GaussianBlur(28))
    canvas.paste(glow, (0, 0), glow)
    canvas.paste(frame, ((W - frame.width) // 2, top), frame)
    canvas.save(f"dapp-store/media/{name}.png", optimize=True)


if __name__ == "__main__":
    for s in SHOTS:
        make(*s)
