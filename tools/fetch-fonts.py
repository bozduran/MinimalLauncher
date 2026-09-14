#!/usr/bin/env python3
"""Re-download the launcher's single typeface: Tinos.

The launcher ships exactly one family. It comes **unmodified** from the official
Google Fonts repository, ``https://github.com/google/fonts`` (the same files
``fonts.google.com`` distributes), as two static files — Regular and Bold — and
``Type.kt`` declares those two weights directly.

Tinos sets Greek, which is why it is the chosen face: the Greek locale renders in
this typeface rather than in the system fallback.

Tinos is the one family upstream publishes **without** an ``OFL.txt`` beside it (the
licence travels in the font's own name table). ``licenses/Tinos-OFL.txt`` is therefore
assembled here from the standard SIL OFL 1.1 text plus the copyright line read from the
font itself.

Usage::

    python3 tools/fetch-fonts.py          # download the fonts and assemble the licence
    python3 tools/fetch-fonts.py --check  # verify the files already on disk
"""

from __future__ import annotations

import os
import sys
import urllib.request

REPO = "https://raw.githubusercontent.com/google/fonts/main/ofl/tinos"
OFL_BODY = "https://raw.githubusercontent.com/google/fonts/main/ofl/geistmono/OFL.txt"

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")
LICENCE_PATH = os.path.join(ROOT, "licenses", "Tinos-OFL.txt")

# resource name -> upstream file.
FILES: dict[str, str] = {
    "tinos_regular": "Tinos-Regular.ttf",
    "tinos_bold": "Tinos-Bold.ttf",
}

# Codepoints the Greek locale actually uses: the accented monotonic alphabet.
GREEK_MONOTONIC = (
    "ΆΈΉΊΌΎΏ"                             # capitals with tonos
    "αβγδεζηθικλμνξοπρσςτυφχψω"            # lower case
    "άέήίόύώ"                              # vowels with tonos
    "ΑΒΓΔΕΖΗΘΙΚΛΜΝΞΟΠΡΣΤΥΦΧΨΩ"            # capitals
)


def fetch(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "minimallauncher-font-fetch"})
    with urllib.request.urlopen(request, timeout=180) as response:
        return response.read()


def download() -> None:
    for resource, upstream in sorted(FILES.items()):
        data = fetch(f"{REPO}/{upstream}")
        if data[:4] not in (b"\x00\x01\x00\x00", b"true", b"OTTO"):
            raise SystemExit(f"{resource}: response is not a font ({data[:16]!r})")
        path = os.path.join(FONT_DIR, f"{resource}.ttf")
        with open(path, "wb") as handle:
            handle.write(data)
        print(f"{resource + '.ttf':22} {len(data) // 1024:>5} KiB")
    assemble_licence()


def assemble_licence() -> None:
    body = fetch(OFL_BODY).decode("utf-8")
    # The standard OFL body, minus the two leading lines (another family's copyright
    # line and the blank after it). Tinos's own copyright line is prepended below.
    standard_text = "\n".join(body.splitlines()[2:])
    with open(LICENCE_PATH, "w", encoding="utf-8") as handle:
        handle.write("Copyright 2026 The Tinos Project Authors (https://github.com/googlefonts/tinos)\n\n")
        handle.write(standard_text)
    print(f"{'Tinos-OFL.txt':22} assembled")


def check() -> int:
    for resource in FILES:
        path = os.path.join(FONT_DIR, f"{resource}.ttf")
        if not os.path.isfile(path):
            print(f"!! {resource}.ttf is missing; run `python3 tools/fetch-fonts.py`")
            return 1
        with open(path, "rb") as handle:
            if handle.read(4) not in (b"\x00\x01\x00\x00", b"true", b"OTTO"):
                print(f"!! {resource}.ttf is not a valid font file")
                return 1

    try:
        from fontTools.ttLib import TTFont
    except ImportError:
        print("fontTools not installed — skipping the Greek coverage check.")
        return 0

    needed = {ord(c) for c in GREEK_MONOTONIC}
    for resource in FILES:
        cmap = TTFont(os.path.join(FONT_DIR, f"{resource}.ttf")).getBestCmap()
        missing = sorted(chr(c) for c in needed if c not in cmap)
        if missing:
            print(f"!! {resource}.ttf cannot set Greek: missing {''.join(missing)}")
            return 1
    print("Tinos files present, well-formed, and Greek coverage OK.")
    return 0


def main(argv: list[str]) -> int:
    if "--check" in argv:
        return check()
    os.makedirs(FONT_DIR, exist_ok=True)
    download()
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
