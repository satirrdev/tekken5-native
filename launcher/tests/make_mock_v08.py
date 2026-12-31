#!/usr/bin/env python3
"""Labeled English mock renders for shell v0.8 (NOT phone screenshots).

Generates:
  ../../evidence/mock-settings-shell-en-v08.png
      (Settings GRAPHICS + BIOS slot + EE cycle scale, ARMSX2 shell)
  ../../evidence/mock-diagnostics-shell-en-v08.png
      (Diagnostics session/thermal/core-not-installed + About)

Values are illustrative. The ARMSX2 core is not installed in the
shell build yet; the mocks say so, exactly like the real UI.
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
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.8 shell Settings (illustrative)")
    top = header(d, "Settings")
    panel(d, 48, top + 152, 728, H - 176, "GRAPHICS")
    x, w, y = 84, 656, top + 262
    spinner_row(d, x, y, w, "Renderer", "Auto"); y += 68
    spinner_row(d, x, y, w, "Internal resolution", "Auto"); y += 68
    spinner_row(d, x, y, w, "Frame skip", "Auto"); y += 68
    spinner_row(d, x, y, w, "Performance mode", "Balanced"); y += 68
    spinner_row(d, x, y, w, "EE cycle scale", "100%", highlight=True); y += 76
    note = ("Renderer, frame skip, performance mode and EE cycle scale "
            "are forwarded to the ARMSX2 core when Play is pressed. "
            "Settings are never changed automatically between sessions.")
    for line in wrap(note, R(23), w, d):
        d.text((x, y), line, font=R(23), fill=(187, 187, 187)); y += 32
    y += 14
    d.text((x, y), "BIOS", font=B(28), fill=WHITE); y += 44
    bios = ("No BIOS imported yet. The ARMSX2 core needs a PS2 BIOS "
            "file from your own console; import it here. The app does "
            "not bundle or download a BIOS.")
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
           "Core not installed in this shell build yet."]
    for i, line in enumerate(ctl):
        d.text((860, top + 262 + i * 38), line, font=R(25), fill=GRAY)
    out = EVIDENCE / "mock-settings-shell-en-v08.png"
    img.save(out)
    print(out)


def mock_diagnostics():
    img, d = canvas("MOCK RENDER - NOT A PHONE SCREENSHOT - v0.8 shell Diagnostics (illustrative)")
    top = header(d, "Settings")
    panel(d, 48, top + 152, W - 96, H - 176, "DIAGNOSTICS")
    lines = [
        "SHELL / ARMSX2 CORE (v0.8)",
        "Core status: ARMSX2 core not installed in this shell build yet",
        "GPU (launcher probe): Mali-G57 (family Mali, tier low)",
        "Core library: libarmsx2core.so not installed in this shell build yet",
        "BIOS: not imported yet (import it in Settings > BIOS)",
        "ISO: tekken5.iso - USA (SLUS-21059)",
        "",
        "PERFORMANCE",
        "Settings: Renderer Auto - Internal Auto - Frame skip Auto",
        "  - Performance Balanced - EE cycle scale 100%",
        "Play session: #2 (persistent counter 2, survives app restart)",
        "Session settings (effective at Play): renderer=Auto;internal=Auto;",
        "  frame_skip=Auto;performance=Balanced;ee_cycle_scale=100%",
        "Thermal status: now light (1), at session start none (0)",
        "Session fps samples: first 10.0 fps, last 9.8 fps, min 9.5, max 10.2",
        "Previous session: #1, average guest frame rate 10.0 fps",
        "Settings changed since previous session: none",
        "",
        "ABOUT: ARMSX2/PCSX2 free software under GPL v3;",
        "license texts ship with the core build.",
        "COPY LOG / SAVE LOG export this whole report.",
    ]
    y = top + 252
    for line in lines:
        fnt = B(26) if line in ("PERFORMANCE", "SHELL / ARMSX2 CORE (v0.8)") else M(23)
        d.text((84, y), line, font=fnt, fill=(221, 221, 221))
        y += 31
    out = EVIDENCE / "mock-diagnostics-shell-en-v08.png"
    img.save(out)
    print(out)


if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    mock_settings()
    mock_diagnostics()
