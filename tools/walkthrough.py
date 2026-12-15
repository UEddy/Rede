"""Makes a walkthrough video of the app from its screen renders: a finger taps through each screen.

The renders and the position of each button come from the screenshot tests:
  ./gradlew :app:recordRoborazziDebug --tests 'app.reved.ScreenshotTest'
writes docs/screens/*.png and app/build/walkthrough/*.json. Then:
  python3 tools/walkthrough.py OUT.mp4
"""
import json
import math
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFont

W, H, FPS = 1080, 1920, 30
FOREST, WHITE, MINT = (11, 58, 36), (255, 255, 255), (140, 220, 170)
SRC_W, SRC_H = 1233, 2742
SH = 1540
SCALE = SH / SRC_H
SW = round(SRC_W * SCALE)
X0, Y0 = (W - SW) // 2, 300
RADIUS = 46
FONT = "app/src/main/res/font/"
roman = ImageFont.truetype(FONT + "instrument_serif_regular.ttf", 84)
italic = ImageFont.truetype(FONT + "instrument_serif_italic.ttf", 84)

_screens: dict[str, Image.Image] = {}


def screen(name: str) -> Image.Image:
    if name not in _screens:
        _screens[name] = Image.open(f"docs/screens/{name}.png").convert("RGB").resize((SW, SH), Image.LANCZOS)
    return _screens[name]


def target(name: str, label: str) -> tuple[float, float]:
    for n in json.load(open(f"app/build/walkthrough/{name}.json")):
        if n["text"].startswith(label) and n["r"] > n["l"]:
            return X0 + (n["l"] + n["r"]) / 2 * SCALE, Y0 + (n["t"] + n["b"]) / 2 * SCALE
    raise SystemExit(f"No '{label}' on {name}")


mask = Image.new("L", (SW, SH), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, SW - 1, SH - 1), RADIUS, fill=255)

backdrop = Image.new("RGB", (W, H), FOREST)
d = ImageDraw.Draw(backdrop)
for i in range(18, 0, -1):  # a soft shadow under the phone
    d.rounded_rectangle((X0 - i, Y0 - i + 10, X0 + SW + i, Y0 + SH + i + 10), RADIUS + i, fill=tuple(max(0, c - (19 - i)) for c in FOREST))
d.rounded_rectangle((X0 - 14, Y0 - 14, X0 + SW + 14, Y0 + SH + 14), RADIUS + 14, fill=(8, 14, 11))


def ease(t: float) -> float:
    t = min(max(t, 0.0), 1.0)
    return t * t * (3 - 2 * t)


class Video:
    def __init__(self, out: str):
        self.ff = subprocess.Popen(
            ["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS),
             "-i", "-", "-c:v", "libx264", "-preset", "medium", "-crf", "20", "-pix_fmt", "yuv420p", "-movflags", "+faststart", out],
            stdin=subprocess.PIPE,
        )
        self.name = None
        self.caption = ("", "")
        self.finger = (W * 0.82, H * 0.93)
        self.finger_alpha = 0.0

    # Drawing

    def phone(self, view: Image.Image) -> Image.Image:
        frame = backdrop.copy()
        frame.paste(view, (X0, Y0), mask)
        return frame

    def text(self, frame: Image.Image, caption: tuple[str, str], alpha: float):
        if alpha <= 0:
            return
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        dr = ImageDraw.Draw(layer)
        a = round(255 * alpha)
        for i, (line, font, colour) in enumerate([(caption[0], roman, WHITE), (caption[1], italic, MINT)]):
            w = dr.textlength(line, font=font)
            dr.text(((W - w) / 2, 70 + i * 92), line, font=font, fill=colour + (a,))
        frame.paste(layer, (0, 0), layer)

    def draw_finger(self, frame: Image.Image, press: float = 0.0, ripple: float = -1.0):
        if self.finger_alpha <= 0:
            return
        x, y = self.finger
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        dr = ImageDraw.Draw(layer)
        a = self.finger_alpha
        if 0 <= ripple <= 1:
            r = 30 + 70 * ripple
            dr.ellipse((x - r, y - r, x + r, y + r), outline=(255, 255, 255, round(200 * (1 - ripple) * a)), width=5)
        r = 32 * (1 - 0.18 * press)
        dr.ellipse((x - r - 3, y - r - 3, x + r + 3, y + r + 3), fill=(0, 0, 0, round(60 * a)))
        dr.ellipse((x - r, y - r, x + r, y + r), fill=(255, 255, 255, round((150 + 60 * press) * a)), outline=(30, 40, 35, round(160 * a)), width=3)
        frame.paste(layer, (0, 0), layer)

    def emit(self, frame: Image.Image):
        self.ff.stdin.write(frame.tobytes())

    def still(self, press: float = 0.0, ripple: float = -1.0) -> Image.Image:
        frame = self.phone(screen(self.name))
        self.text(frame, self.caption, 1)
        self.draw_finger(frame, press, ripple)
        return frame

    # Steps

    def hold(self, seconds: float):
        for _ in range(round(seconds * FPS)):
            self.emit(self.still())

    def start(self, name: str, caption: tuple[str, str]):
        self.name, self.caption = name, ("", "")
        n = round(0.6 * FPS)
        for i in range(n):
            frame = self.phone(screen(name))
            self.text(frame, caption, ease(i / n))
            self.emit(frame)
        self.caption = caption

    def tap(self, label: str, move: float = 0.6):
        tx, ty = target(self.name, label)
        sx, sy = self.finger
        n = round(move * FPS)
        appear = self.finger_alpha
        for i in range(n):
            t = ease((i + 1) / n)
            # A slight arc, like a hand moving across the glass.
            self.finger = (sx + (tx - sx) * t, sy + (ty - sy) * t - math.sin(math.pi * t) * 40)
            self.finger_alpha = min(1.0, appear + (i + 1) / n * 2)
            self.emit(self.still())
        n = round(0.32 * FPS)
        for i in range(n):
            t = i / (n - 1)
            press = math.sin(math.pi * min(t * 1.6, 1))
            self.emit(self.still(press=press, ripple=t))

    def go(self, name: str, caption: tuple[str, str] | None = None, mode: str = "push", back: bool = False):
        old, new = screen(self.name), screen(name)
        old_caption, new_caption = self.caption, caption or self.caption
        n = round((0.42 if mode == "push" else 0.3) * FPS)
        for i in range(n):
            t = ease((i + 1) / n)
            if mode == "push":
                view = Image.new("RGB", (SW, SH))
                shift = round(SW * t) * (-1 if back else 1)
                view.paste(old, (-shift, 0))
                view.paste(new, (SW - shift if not back else -SW - shift, 0))
            else:
                view = Image.blend(old, new, t)
            frame = self.phone(view)
            if new_caption != old_caption:
                self.text(frame, old_caption, 1 - min(1, t * 2))
                self.text(frame, new_caption, max(0, t * 2 - 1))
            else:
                self.text(frame, new_caption, 1)
            self.draw_finger(frame)
            self.emit(frame)
        self.name, self.caption = name, new_caption

    def finish(self):
        n = round(0.8 * FPS)
        last = self.still()
        end = Image.new("RGB", (W, H), FOREST)
        dr = ImageDraw.Draw(end)
        big = ImageFont.truetype(FONT + "instrument_serif_regular.ttf", 200)
        w = dr.textlength("Rede", font=big)
        dr.text(((W - w) / 2, H / 2 - 170), "Rede", font=big, fill=WHITE)
        line = "Real-time scam protection for Solana Seeker."
        size = 70
        while True:
            small = ImageFont.truetype(FONT + "instrument_serif_italic.ttf", size)
            w = dr.textlength(line, font=small)
            if w <= W - 120:
                break
            size -= 2
        dr.text(((W - w) / 2, H / 2 + 60), line, font=small, fill=MINT)
        for i in range(n):
            self.emit(Image.blend(last, end, ease((i + 1) / n)))
        for _ in range(round(1.6 * FPS)):
            self.emit(end)
        self.ff.stdin.close()
        self.ff.wait()


def main(out: str):
    v = Video(out)
    v.start("00_agree", ("Open Rede.", "Agree once."))
    v.hold(1.0)
    v.tap("I’ve read")
    v.tap("Agree and continue", move=0.5)
    v.go("01_welcome", ("Sign in", "with your wallet."))
    v.hold(1.0)
    v.tap("Sign in with your wallet")
    v.go("02_home", ("Home: your guard", "and what’s at stake."), mode="fade")
    v.hold(1.4)
    v.tap("PRESSURE GUARD")
    v.go("06_guard_setup", ("Set up the guard", "in a few taps."))
    v.hold(1.0)
    v.tap("Allow step 2")
    v.hold(0.5)
    v.tap("Back")
    v.go("05_home_remote_access", ("A remote-control app", "is spotted at once."), back=True)
    v.hold(1.6)
    v.go("07_warning", ("On a call, you", "open your wallet."), mode="fade")
    v.hold(2.0)
    v.tap("Lock my wallets for 10 minutes")
    v.go("09_warning_cool_off", ("Lock it,", "and wait it out."), mode="fade")
    v.hold(1.6)
    v.go("08_warning_chat", ("A pushy message,", "then a wallet."), mode="fade")
    v.hold(2.0)
    v.tap("Check what they sent me")
    v.go("17_check_token", ("The coin,", "checked on CoinGecko."))
    v.hold(2.0)
    v.tap("Profits screenshot")
    v.go("04_check_screenshot_start", ("Shown someone’s", "profits?"), mode="fade")
    v.hold(0.8)
    v.tap("Sample")
    v.go("04_check_screenshot", ("Prices that", "never happened."), mode="fade")
    v.hold(2.2)
    v.tap("Website or token")
    v.go("03_check_site", ("A trading site,", "seen for what it is."), mode="fade")
    v.hold(2.0)
    v.go("18_check_automatic", ("Links in your chats,", "checked for you."), mode="fade")
    v.hold(1.8)
    v.tap("Vault")
    v.go("10_vault_start", ("Savings that", "can’t be rushed."), mode="fade")
    v.hold(1.2)
    v.tap("2 min, to try it")
    v.tap("Make my vault", move=0.5)
    v.go("11_vault_waiting", ("Every withdrawal", "waits on Solana."), mode="fade")
    v.hold(2.2)
    v.go("12_vault_trusted_person", ("Ada sees it,", "and can cancel it."), mode="fade")
    v.hold(1.2)
    v.tap("Cancel this withdrawal")
    v.hold(0.6)
    v.tap("Home")
    v.go("13_home_week_and_alerts", ("Your week,", "and breach alerts."), mode="fade")
    v.hold(1.4)
    v.tap("Breach alert")
    v.go("14_breach_alerts", ("Leaks that touch", "your wallets."))
    v.hold(1.6)
    v.tap("Back")
    v.go("15_home_seeker", ("On a Seeker:", "your Genesis Token and SKR."), back=True)
    v.hold(1.8)
    v.go("16_fake_skr", ("A fake SKR,", "caught in your wallet."), mode="fade")
    v.hold(1.4)
    v.tap("How to hide it")
    v.hold(0.8)
    v.finish()


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "walkthrough.mp4")
