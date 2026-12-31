#!/usr/bin/env python3
"""Labeled English mock renders for shell v0.9 (NOT phone screenshots).

Generates:
  ../../evidence/mock-settings-shell-en-v09.png
      (Settings GRAPHICS + BIOS slot + EE cycle scale, ARMSX2 shell)
  ../../evidence/mock-diagnostics-shell-en-v09.png
      (Diagnostics session/thermal/core-not-installed + About)

Values are illustrative. v0.9: our launcher is the entry point,
the ARMSX2 core (libemucore.so) runs behind it in shell mode.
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
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.9 shell Settings (illustrative)")
    top = header(d, "Settings")
    panel(d, 48, top + 152, 728, H - 176, "GRAPHICS")
    x, w, y = 84, 656, top + 262
    spinner_row(d, x, y, w, "Renderer", "Auto"); y += 68
    spinner_row(d, x, y, w, "Internal resolution", "Auto"); y += 68
    spinner_row(d, x, y, w, "Fast boot (skip BIOS startup)", "On"); y += 68
    spinner_row(d, x, y, w, "EE cycle scale", "100%", highlight=True); y += 68
    spinner_row(d, x, y, w, "FPS counter", "On"); y += 76
    note = ("Every setting above is forwarded to the ARMSX2 core "
            "when Play is pressed and applied to its real config. "
            "Settings are never changed automatically between sessions.")
    for line in wrap(note, R(23), w, d):
        d.text((x, y), line, font=R(23), fill=(187, 187, 187)); y += 32
    y += 14
    d.text((x, y), "BIOS", font=B(28), fill=WHITE); y += 44
    bios = ("Built-in BIOS - OpenPS2BIOS 0.8 (experimental, MIT) "
            "will be used at Play. Import your own BIOS dump for the "
            "reliable option; it takes priority. No Sony BIOS bundled.")
    for line in wrap(bios, R(23), w, d):
        d.text((x, y), line, font=R(23), fill=(187, 187, 187)); y += 32
    y += 8
    button(d, x, y, w, 56, "Import BIOS", FIELD, 27)
    panel(d, 824, top + 152, 728, H - 176, "CONTROLS")
    ctl = ["DualShock 2 touch layout preview (multi-touch):",
           "D-pad + left analog stick, Triangle/Circle/",
           "Cross/Square + right analog stick, L1/L2/R1/R2,",
           "Select/Start. Square=LP, Triangle=RP,",
           "Cross=LK, Circle=RK. Double-tap stick = L3/R3.",
           "",
           "ABOUT: shell by Satirr Dev; emulation by the",
           "ARMSX2 core, based on PCSX2 (GPL v3).",
           "Core: libemucore.so in the :core process,",
           "behind this launcher (shell mode)."]
    for i, line in enumerate(ctl):
        d.text((860, top + 262 + i * 38), line, font=R(25), fill=GRAY)
    out = EVIDENCE / "mock-settings-shell-en-v09.png"
    img.save(out)
    print(out)


def mock_diagnostics():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.9 shell Diagnostics (illustrative)")
    top = header(d, "Settings")
    panel(d, 48, top + 152, W - 96, H - 176, "DIAGNOSTICS")
    lines = [
        "TEKKEN 5 NATIVE v0.9 - LAUNCHER + ARMSX2 CORE",
        "Core status: ARMSX2 core installed (libemucore.so, :core process)",
        "Entry point: our launcher; core in shell mode, no ARMSX2 frontend",
        "GPU (launcher probe): Mali-G57 (family Mali, tier low)",
        "BIOS: built-in OpenPS2BIOS 0.8 (experimental); none imported yet",
        "ISO: tekken5.iso - USA (SLUS-21059)",
        "",
        "SETTINGS FORWARDED TO THE CORE AT PLAY",
        "Renderer Auto - Internal Auto - Fast boot on - EE 100%",
        "PLAY SESSION",
        "Session #2 (persistent counter, survives app restart)",
        "Session duration (wall-clock): 12m 30s in the last Play session",
        "Thermal status: now light (1), at session start none (0)",
        "Settings changed since previous session: none",
        "CORE LOG (logs/emulog.txt, tail, verbatim) ...",
        "",
        "ABOUT: ARMSX2/PCSX2 free software under GPL v3;",
        "license texts ship with the core build.",
        "COPY LOG / SAVE LOG export this whole report.",
    ]
    y = top + 252
    for line in lines:
        fnt = B(26) if line in ("PLAY SESSION", "TEKKEN 5 NATIVE v0.9 - LAUNCHER + ARMSX2 CORE", "SETTINGS FORWARDED TO THE CORE AT PLAY") else M(23)
        d.text((84, y), line, font=fnt, fill=(221, 221, 221))
        y += 31
    out = EVIDENCE / "mock-diagnostics-shell-en-v09.png"
    img.save(out)
    print(out)


def mock_home():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.9 launcher home (illustrative)")
    top = BAR
    d.rectangle([0, top, W, top + H], fill=(16, 10, 12, 255))
    d.rectangle([0, top + H - 420, W, top + H], fill=(0, 0, 0, 230))
    d.rounded_rectangle([48, top + 40, 150, top + 104], radius=6, fill=ACCENT)
    d.text((99, top + 72), "T5", font=B(36), fill=WHITE, anchor="mm")
    d.text((170, top + 72), "T E K K E N  5  N A T I V E", font=B(30), fill=WHITE, anchor="lm")
    button(d, W - 150, top + 36, 100, 72, "\u2699", (17, 17, 17), 36)
    y = top + H - 380
    d.text((64, y), "Tekken 5 \u00b7 PlayStation 2 \u00b7 USA (SLUS-21059)", font=R(26), fill=GRAY)
    d.text((64, y + 44), "TEKKEN 5", font=B(92), fill=WHITE)
    d.text((64, y + 160), "\u25a0 Game ready \u00b7 tekken5.iso \u00b7 USA (SLUS-21059) \u00b7 v0.9",
           font=B(27), fill=(125, 255, 138))
    d.text((64, y + 204), "\u25a0 Built-in BIOS \u00b7 OpenPS2BIOS (experimental) \u00b7 tap to import your own BIOS",
           font=B(25), fill=GRAY)
    x = 64
    for label, wdt, fill in [("\u25b6  Play", 300, ACCENT), ("Saves", 210, FIELD),
                             ("Import ISO", 280, FIELD), ("Cheats", 210, FIELD),
                             ("Settings", 240, FIELD)]:
        button(d, x, y + 252, wdt, 92, label, fill, 30)
        x += wdt + 20
    button(d, W - 560, top + H - 560, 220, 72, "\u25b6 YouTube", (17, 17, 17), 27)
    d.text((W - 320, top + H - 524), "Created by Satirr Dev", font=B(25), fill=GRAY, anchor="lm")
    out = EVIDENCE / "mock-home-launcher-en-v09.png"
    img.save(out)
    print(out)


if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    mock_home()
    mock_settings()
    mock_diagnostics()
