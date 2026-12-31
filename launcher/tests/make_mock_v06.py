#!/usr/bin/env python3
"""Labeled English mock renders for launcher v0.6 stage 6 (NOT phone screenshots).

Generates:
  ../../evidence/mock-settings-perf-en-v06.png    (Settings GRAPHICS panel
                                                   with Frame skip /
                                                   Performance mode)
  ../../evidence/mock-diagnostics-perf-en-v06.png (Settings > Diagnostics
                                                   PERFORMANCE section)

Values are illustrative, taken from the user's v0.5 phone log shape
(guest frame 68, presents 60, swaps 60, GS dropped 7) plus a made-up
10.0 s wall-clock session so the average math is visible. Real values
come from the native report + the launcher Play-session record.
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
EVIDENCE = HERE.parent.parent / "evidence"

W, H, BAR = 1600, 1120, 64
ACCENT = (216, 30, 40)
WHITE = (255, 255, 255)
GRAY = (204, 204, 204)
PANEL = (20, 20, 22)
BORDER = (42, 42, 46)
FIELD = (28, 28, 32)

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
    d.text((24, BAR // 2), label, font=B(25), fill=(0, 0, 0), anchor="lm")
    return img, d


def button(d, x, y, w, h, text, fill, size=30):
    d.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=fill)
    d.text((x + w / 2, y + h / 2), text, font=B(size), fill=WHITE, anchor="mm")


def header(d, title):
    top = BAR
    d.rectangle([0, top, W, top + H], fill=(10, 10, 12, 255))
    button(d, 40, top + 28, 84, 72, "\u2190", (0, 0, 0, 0), 40)
    d.text((150, top + 64), title, font=B(48), fill=(255, 75, 75), anchor="lm")
    button(d, W - 360, top + 28, 300, 72, "Done", ACCENT, 32)
    d.rectangle([0, top + 124, W, top + 128], fill=ACCENT)
    return top


def panel(d, x, y, w, h, title):
    d.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=PANEL,
                        outline=BORDER, width=2)
    d.text((x + 36, y + 30), title, font=B(34), fill=WHITE)
    d.rectangle([x + 36, y + 82, x + 196, y + 88], fill=ACCENT)


def spinner_row(d, x, y, w, label, value, highlight=False):
    d.text((x, y + 26), label, font=R(27), fill=WHITE, anchor="lm")
    fx = x + w - 330
    d.rounded_rectangle([fx, y, fx + 330, y + 52], radius=6, fill=FIELD,
                        outline=ACCENT if highlight else BORDER,
                        width=3 if highlight else 2)
    d.text((fx + 20, y + 26), value, font=R(27), fill=WHITE, anchor="lm")
    d.text((fx + 300, y + 26), "\u25bc", font=R(22), fill=GRAY, anchor="mm")


def switch_row(d, x, y, w, label, on):
    d.text((x, y + 26), label, font=R(27), fill=WHITE, anchor="lm")
    fx = x + w - 110
    d.rounded_rectangle([fx, y + 6, fx + 96, y + 46], radius=20,
                        fill=ACCENT if on else (70, 70, 76))
    knob = fx + 72 if on else fx + 24
    d.ellipse([knob - 17, y + 9, knob + 17, y + 43], fill=WHITE)


def wrap(text, fnt, max_w, d):
    words, lines, cur = text.split(), [], ""
    for word in words:
        trial = (cur + " " + word).strip()
        if d.textlength(trial, font=fnt) <= max_w:
            cur = trial
        else:
            lines.append(cur); cur = word
    if cur:
        lines.append(cur)
    return lines


def mock_settings():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.6 Settings performance (illustrative values)")
    top = header(d, "Settings")
    # GRAPHICS column (left, like the app) with the two new rows.
    panel(d, 48, top + 152, 728, H - 176, "GRAPHICS")
    x, w, y = 84, 656, top + 262
    spinner_row(d, x, y, w, "Internal resolution", "1x"); y += 68
    spinner_row(d, x, y, w, "Video mode", "NTSC 60Hz"); y += 68
    switch_row(d, x, y, w, "V-Sync", True); y += 68
    switch_row(d, x, y, w, "FPS counter", True); y += 68
    spinner_row(d, x, y, w, "Frame skip", "Off", highlight=True); y += 68
    spinner_row(d, x, y, w, "Performance mode", "Balanced", highlight=True); y += 68
    switch_row(d, x, y, w, "Mute", False); y += 76
    note = ("Frame skip only skips presenting some guest frames; the game "
            "itself still runs at full guest timing (Off = v0.5 behaviour, "
            "Auto = skip a present when the renderer falls behind, 1/2 = "
            "present every 2nd/3rd guest frame). Performance mode Fast "
            "favours speed over smoothness in the presenter and may tear; "
            "Balanced is the v0.5 pacing. Neither setting changes guest timing.")
    for line in wrap(note, R(23), w, d):
        d.text((x, y), line, font=R(23), fill=(187, 187, 187)); y += 32
    # CONTROLS column context (abbreviated, unchanged in v0.6).
    panel(d, 824, top + 152, 728, H - 176, "CONTROLS")
    ctl = ["DualShock 2 touch layout preview (multi-touch):",
           "D-pad + left analog stick, Triangle/Circle/",
           "Cross/Square + right analog stick, L1/L2/R1/R2,",
           "Select/Start. Square=LP, Triangle=RP,",
           "Cross=LK, Circle=RK. Double-tap stick = L3/R3.",
           "",
           "(unchanged in v0.6)"]
    for i, line in enumerate(ctl):
        d.text((860, top + 262 + i * 38), line, font=R(25), fill=GRAY)
    out = EVIDENCE / "mock-settings-perf-en-v06.png"
    img.save(out)
    print(out)


def mock_diagnostics():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.6 Diagnostics PERFORMANCE (illustrative values)")
    top = header(d, "Settings")
    panel(d, 48, top + 152, W - 96, H - 176, "DIAGNOSTICS")
    lines = [
        "LAUNCHER / RUNTIME (v0.6)",
        "Runtime status: Running Tekken 5 USA (SLUS-21059)",
        "Frame count: 68",
        "",
        "BOOT",
        "VBlank delivered: 68   GIF calls: 168   (native lines verbatim)",
        "",
        "PERFORMANCE",
        "Settings: Frame skip Off \u00b7 Performance mode Balanced (defaults = v0.5)",
        "Play session (wall-clock): 10.0 s in the last Play session",
        "Guest frames this session: 68 (native guest frame counter)",
        "Average guest frame rate: 6.8 fps (guest frames / wall-clock,",
        "  includes boot/loading; session average, not a benchmark)",
        "Presents (native): presents: 60 swaps: 60 status redraws: 8 ...",
        "  presents include status frames; guest frame count is 68",
        "GS observer (native): GS observer (GLES3): frames 68,",
        "  fallback frames 61, dropped 7",
        "  dropped = finished guest frames discarded, GS queue (max 3) full;",
        "  guest emulation itself is unaffected",
        "Native performance lines (verbatim):",
        "  fallback_subset 2866883 ... (example native line, shown in full)",
        "",
        "JIT (EE) / NEON / RENDERER / AUDIO sections follow, then the",
        "full native report verbatim. COPY LOG / SAVE LOG as before.",
    ]
    y = top + 252
    for line in lines:
        fnt = B(26) if line in ("PERFORMANCE", "BOOT", "LAUNCHER / RUNTIME (v0.6)") else M(24)
        d.text((84, y), line, font=fnt, fill=(221, 221, 221))
        y += 31
    out = EVIDENCE / "mock-diagnostics-perf-en-v06.png"
    img.save(out)
    print(out)


if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    mock_settings()
    mock_diagnostics()
