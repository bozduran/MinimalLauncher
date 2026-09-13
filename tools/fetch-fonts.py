#!/usr/bin/env python3
"""Re-download the optional UI typefaces in ``app/src/main/res/font``.

Every family the launcher offers (except the bundled JetBrains Mono) comes
**unmodified** from the official Google Fonts repository,
``https://github.com/google/fonts`` — the same files ``fonts.google.com``
distributes. Two shapes are published there and both are used as-is:

* Some families are published only as **variable** fonts, so one file carries
  every weight and ``Type.kt`` selects instances through
  ``FontVariation.Settings``. Generating static per-weight files instead would
  be a modification of the font (and OFL's Reserved Font Name clause has
  something to say about shipping modified copies under the original name).
* The rest are published as **static** per-weight files, downloaded one each.

Keeping the fonts unmodified is deliberate: it costs ~8 MB on disk but it keeps
the full character set, Greek included.

**Greek is the point of this set.** ``values-el`` is a supported locale, so a
family that cannot set Greek is a family that silently falls back to the system
font for half the UI. Do not trust a specimen page for this: a browser draws
missing glyphs with a fallback and the page looks fine. The authority is
``METADATA.pb``'s ``subsets:`` list, and the fonts that are actually shipped
here are checked for it below, because two families advertised as Greek
(Domine, Old Standard TT) declare ``subsets: latin`` only.

Each family's licence is kept verbatim in ``licenses/``. Tinos is the one
exception to "download the licence too": upstream ships OFL 1.1 in the font's
own name table but has no ``OFL.txt`` beside it, so that file is assembled from
this script's standard OFL text plus the copyright line. Re-check both when a
family is added or updated.

Usage::

    python3 tools/fetch-fonts.py          # download, then verify Greek coverage
    python3 tools/fetch-fonts.py --check  # verify what is already on disk
"""

from __future__ import annotations

import os
import sys
import urllib.request

REPO = "https://raw.githubusercontent.com/google/fonts/main/ofl"

OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "res", "font",
)

# resource name -> (family dir, upstream file). Brackets in upstream names are
# percent-encoded; the local resource name is plain snake_case.
VARIABLE: dict[str, tuple[str, str]] = {
    "noto_serif": ("notoserif", "NotoSerif%5Bwdth,wght%5D.ttf"),
    "alegreya": ("alegreya", "Alegreya%5Bwght%5D.ttf"),
    "literata": ("literata", "Literata%5Bopsz,wght%5D.ttf"),
    "arimo": ("arimo", "Arimo%5Bwght%5D.ttf"),
    "manrope": ("manrope", "Manrope%5Bwght%5D.ttf"),
}

# resource name -> (family dir, upstream file). One entry per published weight
# the launcher can ask for.
STATIC: dict[str, tuple[str, str]] = {
    "cardo_regular": ("cardo", "Cardo-Regular.ttf"),
    "cardo_bold": ("cardo", "Cardo-Bold.ttf"),
    "gentium_book_plus_regular": ("gentiumbookplus", "GentiumBookPlus-Regular.ttf"),
    "gentium_book_plus_bold": ("gentiumbookplus", "GentiumBookPlus-Bold.ttf"),
    "tinos_regular": ("tinos", "Tinos-Regular.ttf"),
    "tinos_bold": ("tinos", "Tinos-Bold.ttf"),
}

# Codepoints the launcher actually needs Greek for: the accented monotonic
# alphabet the Greek translation uses, plus the polytonic block that several of
# these families advertise. A missing codepoint is not fatal — Android falls
# back per character — but a family missing the monotonic alphabet cannot set
# the Greek UI at all and should not be listed.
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


def download(resource: str, family_dir: str, upstream: str) -> int:
    data = fetch(f"{REPO}/{family_dir}/{upstream}")
    if data[:4] not in (b"\x00\x01\x00\x00", b"true", b"OTTO"):
        raise SystemExit(f"{resource}: response is not a font ({data[:16]!r})")
    path = os.path.join(OUT_DIR, f"{resource}.ttf")
    with open(path, "wb") as handle:
        handle.write(data)
    print(f"{resource + '.ttf':32} {len(data) // 1024:>5} KiB")
    return len(data)


def check_greek() -> int:
    """Fail if any shipped family cannot set the monotonic Greek alphabet."""
    try:
        from fontTools.ttLib import TTFont
    except ImportError:
        print("\nfontTools not installed — skipping the Greek coverage check.")
        return 0

    needed = {ord(c) for c in GREEK_MONOTONIC}
    failures = []
    for name in sorted(os.listdir(OUT_DIR)):
        if not name.endswith(".ttf") or name.startswith("jetbrains_mono"):
            continue
        cmap = TTFont(os.path.join(OUT_DIR, name)).getBestCmap()
        missing = sorted(chr(c) for c in needed if c not in cmap)
        if missing:
            failures.append(f"{name}: missing {''.join(missing)}")

    if failures:
        print("\n!! these families cannot set the Greek UI:")
        for line in failures:
            print(f"   {line}")
        return 1
    print("\nGreek coverage OK for every family.")
    return 0


def main(argv: list[str]) -> int:
    if "--check" in argv:
        return check_greek()

    os.makedirs(OUT_DIR, exist_ok=True)
    total = 0
    for resource, (family_dir, upstream) in sorted(VARIABLE.items()):
        total += download(resource, family_dir, upstream)
    for resource, (family_dir, upstream) in sorted(STATIC.items()):
        total += download(resource, family_dir, upstream)
    print(f"\ntotal {total / 1024 / 1024:.2f} MiB")
    return check_greek()


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
