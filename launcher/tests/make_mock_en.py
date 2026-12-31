#!/usr/bin/env python3
"""Labeled English mock renders for launcher v0.3 (NOT phone screenshots).

Generates:
  ../../evidence/mock-home-en-v03.png        (home, before ISO import)
  ../../evidence/mock-diagnostics-en-v03.png (Settings > Diagnostics panel)
  ../../evidence/mock-controls-en-v03.png    (DualShock 2 touch overlay)

The generic self-made cover artwork is reused as the home background.
Diagnostics values in the mock are the honest fallback state (runtime not
installed / sections not reported), clearly labeled as a mock. The overlay
mock draws every DualShock 2 element at the same relative positions as
TouchControlsView (landscape, centre kept clear); symbols are drawn here
as own vector shapes, no Sony artwork.
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
LAUNCHER = HERE.parent
EVIDENCE = LAUNCHER.parent / "evidence"
COVER = LAUNCHER / "app/src/main/res/drawable/cover.png"

W, H, BAR = 1600, 900, 64
ACCENT = (216, 30, 40)
WHITE = (255, 255, 255)
GRAY = (204, 204, 204)
AMBER = (255, 196, 107)
PANEL = (20, 20, 22)
BORDER = (42, 42, 46)

FD = "/usr/share/fonts/truetype/dejavu/"
def font(name, size):
    return ImageFont.truetype(FD + name, size)

B = lambda s: font("DejaVuSans-Bold.ttf", s)
R = lambda s: font("DejaVuSans.ttf", s)
M = lambda s: font("DejaVuSansMono.ttf", s)


def canvas(label):
    img = Image.new("RGB", (W, H + BAR), (10, 10, 12))
    d = ImageDraw.Draw(img, "RGBA")
    d.rectangle([0, 0, W, BAR], fill=(255, 196, 107))
    d.text((24, BAR // 2), label, font=B(26), fill=(0, 0, 0), anchor="lm")
    return img, d


def button(d, x, y, w, h, text, fill, size=30):
    d.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=fill)
    d.text((x + w / 2, y + h / 2), text, font=B(size), fill=WHITE, anchor="mm")


def mock_home():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.3 English UI - before ISO import")
    cover = Image.open(COVER).convert("RGB").resize((W, H))
    img.paste(cover, (0, BAR))
    d = ImageDraw.Draw(img, "RGBA")
    # Bottom scrim, like the app.
    for i in range(340):
        a = int(230 * i / 340)
        d.line([(0, BAR + H - 340 + i), (W, BAR + H - 340 + i)], fill=(0, 0, 0, a))
    # Top-left logo.
    d.rounded_rectangle([56, BAR + 44, 146, BAR + 108], radius=6, fill=ACCENT)
    d.text((101, BAR + 76), "T5", font=B(36), fill=WHITE, anchor="mm")
    d.text((166, BAR + 76), "T E K K E N   5   N A T I V E", font=B(30),
           fill=WHITE, anchor="lm")
    # Settings gear, top right.
    button(d, W - 150, BAR + 36, 94, 76, "\u2699", (17, 17, 17, 204), 40)
    # Bottom-left block.
    x = 72
    d.text((x, BAR + H - 300), "Tekken 5 \u00b7 PlayStation 2 \u00b7 USA (SLUS-21059)",
           font=R(26), fill=GRAY)
    d.text((x, BAR + H - 262), "TEKKEN 5", font=B(104), fill=WHITE)
    d.text((x, BAR + H - 128),
           "\u25a0 No game yet \u00b7 Import ISO USA (SLUS-21059) \u00b7 v0.3",
           font=B(28), fill=AMBER)
    labels = [("\u25b6  Play", 300, ACCENT), ("Saves", 210, (0, 0, 0, 140)),
              ("Import ISO", 280, (0, 0, 0, 140)), ("Cheats", 210, (0, 0, 0, 140)),
              ("Settings", 240, (0, 0, 0, 140))]
    bx = x
    for text, w, fill in labels:
        button(d, bx, BAR + H - 92, w, 72, text, fill, 30)
        bx += w + 18
    # Credit + YouTube, bottom right (above the menu row, like the app).
    button(d, W - 680, BAR + H - 216, 230, 64, "\u25b6 YouTube", (17, 17, 17, 204), 27)
    d.text((W - 430, BAR + H - 184), "Created by Satirr Dev", font=B(24),
           fill=(221, 221, 221), anchor="lm")
    out = EVIDENCE / "mock-home-en-v03.png"
    img.save(out)
    print(out)


def panel(d, x, y, w, h, title):
    d.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=PANEL,
                        outline=BORDER, width=2)
    d.text((x + 36, y + 30), title, font=B(34), fill=WHITE)
    d.rectangle([x + 36, y + 82, x + 196, y + 88], fill=ACCENT)


def mock_diagnostics():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.3 Settings / Diagnostics (example fallback state)")
    top = BAR
    d.rectangle([0, top, W, top + H], fill=(10, 10, 12, 255))
    # Settings header.
    button(d, 40, top + 28, 84, 72, "\u2190", (0, 0, 0, 0), 40)
    d.text((150, top + 64), "Settings", font=B(48), fill=(255, 75, 75), anchor="lm")
    button(d, W - 360, top + 28, 300, 72, "Done", ACCENT, 32)
    d.rectangle([0, top + 124, W, top + 128], fill=ACCENT)
    # Graphics / Controls columns (abbreviated context above Diagnostics).
    panel(d, 48, top + 152, 728, 284, "GRAPHICS")
    panel(d, 824, top + 152, 728, 284, "CONTROLS")
    gfx = ["Internal resolution        1x", "Video mode        NTSC 60Hz",
           "V-Sync        on", "FPS counter        on", "Mute        off"]
    ctl = ["DualShock 2 layout preview (multi-touch):",
           "D-pad + left stick, Triangle/Circle/",
           "Cross/Square + right stick, L1/L2/R1/R2,",
           "Select/Start. Square=LP, Triangle=RP,",
           "Cross=LK, Circle=RK. Double-tap stick = L3/R3."]
    for i, line in enumerate(gfx):
        d.text((84, top + 262 + i * 34), line, font=R(26), fill=WHITE)
    for i, line in enumerate(ctl):
        d.text((860, top + 262 + i * 34), line, font=R(24), fill=GRAY)
    # Diagnostics panel (full width, below the two columns in the app).
    panel(d, 48, top + 458, W - 96, 414, "DIAGNOSTICS")
    lines = [
        "LAUNCHER / RUNTIME (v0.3)",
        "Runtime status: libtekken5runtime.so not installed in this build",
        "Frame count: 0   ISO: not imported yet",
        "JIT (EE)    Not reported by this runtime build.",
        "NEON        Not reported by this runtime build.",
        "RENDERER    Not reported by this runtime build.",
        "AUDIO       Not reported by this runtime build.",
        "NATIVE DIAGNOSTICS (FULL REPORT)",
        "Diagnostics unavailable in this runtime build.",
    ]
    for i, line in enumerate(lines):
        d.text((84, top + 548 + i * 32), line, font=M(25), fill=(221, 221, 221))
    button(d, 1080, top + 548 + 8 * 32 - 8, 400, 54, "Refresh diagnostics",
           (28, 28, 32), 26)
    d.text((84, top + 548 + 9 * 32 + 2),
           "Example fallback state; real values come from the native report.",
           font=R(23), fill=(160, 160, 160))
    out = EVIDENCE / "mock-diagnostics-en-v03.png"
    img.save(out)
    print(out)


def mock_controls():
    """DualShock 2 overlay at TouchControlsView relative positions."""
    import math
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.3 DualShock 2 touch overlay (before ISO import)")
    top = BAR
    # Dark runtime surface with a clear centre.
    for i in range(H):
        v = int(26 + 18 * i / H)
        d.line([(0, top + i), (W, top + i)], fill=(v, v, v + 4))
    d.text((W // 2, top + 300), "WAITING FOR ISO", font=B(44),
           fill=(150, 150, 150), anchor="mm")
    d.text((W // 2, top + 356), "Runtime surface - centre kept clear",
           font=R(26), fill=(120, 120, 120), anchor="mm")
    # Top bar like RuntimeActivity (back + status), triggers below it.
    button(d, 32, top + 20, 84, 64, "\u2190", (17, 17, 17, 220), 36)
    d.text((140, top + 52), "Waiting for Tekken 5 PS2 USA ISO (SLUS-21059)",
           font=B(27), fill=WHITE, anchor="lm")
    button(d, W - 300, top + 20, 268, 64, "Import ISO", ACCENT, 28)
    alpha_fill = (34, 34, 38, 170)
    def trig(x, label):
        d.rounded_rectangle([x, top + 140, x + 168, top + 208], radius=14,
                            fill=alpha_fill, outline=(255, 255, 255, 170), width=3)
        d.text((x + 84, top + 174), label, font=B(32), fill=WHITE, anchor="mm")
    trig(48, "L2"); trig(232, "L1"); trig(W - 400, "R1"); trig(W - 216, "R2")
    # D-pad left (plus shape, four arms).
    dx, dy, arm, half = 220, top + 486, 106, 38
    for (x0, y0, x1, y1, glyph) in [
            (dx - half, dy - arm, dx + half, dy - half + 8, "\u25b2"),
            (dx - half, dy + half - 8, dx + half, dy + arm, "\u25bc"),
            (dx - arm, dy - half, dx - half + 8, dy + half, "\u25c0"),
            (dx + half - 8, dy - half, dx + arm, dy + half, "\u25b6"),
            (dx - half, dy - half, dx + half, dy + half, None)]:
        d.rounded_rectangle([x0, y0, x1, y1], radius=12, fill=alpha_fill,
                            outline=(255, 255, 255, 170), width=3)
        if glyph:
            d.text(((x0 + x1) / 2, (y0 + y1) / 2), glyph, font=B(30),
                   fill=WHITE, anchor="mm")
    # Face diamond right: Triangle/Circle/Cross/Square, own vector symbols.
    cx, cy, off, r = W - 220, top + 486, 108, 60
    def face(x, y, kind, color):
        d.ellipse([x - r, y - r, x + r, y + r], fill=alpha_fill,
                  outline=(255, 255, 255, 170), width=3)
        s = 30
        if kind == "triangle":
            d.polygon([(x, y - s), (x + s * 0.92, y + s * 0.72),
                       (x - s * 0.92, y + s * 0.72)], outline=color, width=7)
        elif kind == "circle":
            d.ellipse([x - s * 0.88, y - s * 0.88, x + s * 0.88, y + s * 0.88],
                      outline=color, width=7)
        elif kind == "cross":
            dd = s * 0.78
            d.line([(x - dd, y - dd), (x + dd, y + dd)], fill=color, width=8)
            d.line([(x + dd, y - dd), (x - dd, y + dd)], fill=color, width=8)
        else:
            dd = s * 0.82
            d.rectangle([x - dd, y - dd, x + dd, y + dd], outline=color, width=7)
    face(cx, cy - off, "triangle", (46, 204, 113))
    face(cx + off, cy, "circle", (255, 82, 82))
    face(cx, cy + off, "cross", (77, 163, 255))
    face(cx - off, cy, "square", (255, 122, 198))
    # Analog sticks lower-inner, knobs centred, L3/R3 hints below.
    def stick(x, y, label):
        d.ellipse([x - 84, y - 84, x + 84, y + 84], fill=alpha_fill,
                  outline=(255, 255, 255, 170), width=3)
        d.line([(x - 67, y), (x + 67, y)], fill=(255, 255, 255, 80), width=2)
        d.line([(x, y - 67), (x, y + 67)], fill=(255, 255, 255, 80), width=2)
        d.ellipse([x - 48, y - 48, x + 48, y + 48], fill=(58, 58, 64, 210),
                  outline=WHITE, width=3)
        d.text((x, y + 112), label, font=B(24), fill=(220, 220, 220), anchor="mm")
    stick(int(W * 0.30), top + 738, "L3")
    stick(int(W * 0.70), top + 738, "R3")
    # Select/Start small pills, middle.
    for x, label in [(W // 2 - 144, "SELECT"), (W // 2 + 16, "START")]:
        d.rounded_rectangle([x, top + 586, x + 128, top + 638], radius=26,
                            fill=alpha_fill, outline=(255, 255, 255, 170), width=3)
        d.text((x + 64, top + 612), label, font=B(23), fill=WHITE, anchor="mm")
    out = EVIDENCE / "mock-controls-en-v03.png"
    img.save(out)
    print(out)


if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    mock_home()
    mock_diagnostics()
    mock_controls()
