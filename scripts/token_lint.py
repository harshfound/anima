#!/usr/bin/env python3
"""Token lint gate: raw design values must not increase.

Counts, per feature area, the literals that route around the design
tokens in core/designsystem/theme (AnimaColors / AnimaRadius /
AnimaSpacing / AnimaTypography / AnimaMotionTokens / AnimaAlpha):

  hardcoded_color   Color(0x...) literals
  white_alpha       Color.White.copy(...) call sites
  raw_radius        RoundedCornerShape(N.dp) literals
  sub_floor_font    fontSize literals below the 11sp type floor

Counts are compared with scripts/token_lint_baseline.json. The gate
fails only when a count INCREASES; decreases always pass. When you
remove literals, refresh the baseline in the same change:

    python3 scripts/token_lint.py --update-baseline

The theme token files themselves are exempt: they are where raw values
are supposed to live. No dependencies beyond the standard library.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE_ROOT = ROOT / "app" / "src" / "main" / "java" / "com" / "anima" / "app"
BASELINE_PATH = Path(__file__).resolve().parent / "token_lint_baseline.json"
EXEMPT_DIRS = {SOURCE_ROOT / "core" / "designsystem" / "theme"}

PATTERNS = {
    "hardcoded_color": re.compile(r"Color\(0x[0-9A-Fa-f]+\)"),
    "white_alpha": re.compile(r"Color\.White\.copy\("),
    "raw_radius": re.compile(r"RoundedCornerShape\(\s*[0-9]+(?:\.[0-9]+)?\.dp\s*\)"),
    "sub_floor_font": re.compile(r"fontSize\s*=\s*(?:[0-9]+(?:\.[0-9]+)?)\.sp"),
}
TYPE_FLOOR_SP = 11.0


def area_of(path: Path) -> str:
    rel = path.relative_to(SOURCE_ROOT)
    parts = rel.parts
    if parts[0] == "feature" and len(parts) > 1:
        return f"feature/{parts[1]}"
    if parts[0] == "core" and len(parts) > 1:
        return f"core/{parts[1]}"
    return parts[0]


def count_literals() -> dict[str, dict[str, int]]:
    counts: dict[str, dict[str, int]] = {}
    for path in sorted(SOURCE_ROOT.rglob("*.kt")):
        if any(parent in EXEMPT_DIRS for parent in path.parents):
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        area = counts.setdefault(area_of(path), {rule: 0 for rule in PATTERNS})
        for rule, pattern in PATTERNS.items():
            if rule == "sub_floor_font":
                area[rule] += sum(
                    1
                    for match in pattern.finditer(text)
                    if float(match.group(0).split("=")[1].strip().removesuffix(".sp"))
                    < TYPE_FLOOR_SP
                )
            else:
                area[rule] += len(pattern.findall(text))
    return {area: counts[area] for area in sorted(counts)}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--update-baseline",
        action="store_true",
        help="rewrite the baseline from current counts (use after removing literals)",
    )
    args = parser.parse_args()

    current = count_literals()

    if args.update_baseline:
        BASELINE_PATH.write_text(json.dumps(current, indent=2) + "\n", encoding="utf-8")
        print(f"Baseline updated: {BASELINE_PATH.relative_to(ROOT)}")
        return 0

    if not BASELINE_PATH.exists():
        print("No baseline found. Generate one with --update-baseline.", file=sys.stderr)
        return 2
    baseline = json.loads(BASELINE_PATH.read_text(encoding="utf-8"))

    failures = []
    improvements = []
    for area in sorted(set(baseline) | set(current)):
        for rule in PATTERNS:
            before = baseline.get(area, {}).get(rule, 0)
            now = current.get(area, {}).get(rule, 0)
            if now > before:
                failures.append(f"  {area} {rule}: {before} -> {now} (+{now - before})")
            elif now < before:
                improvements.append(f"  {area} {rule}: {before} -> {now} ({now - before})")

    if improvements:
        print("Token debt decreased (refresh baseline to lock it in):")
        print("\n".join(improvements))
    if failures:
        print("Token lint FAILED - raw design literals increased:", file=sys.stderr)
        print("\n".join(failures), file=sys.stderr)
        print(
            "Use the tokens in core/designsystem/theme instead "
            "(AnimaColors, AnimaRadius, AnimaSpacing, AnimaTypography, AnimaAlpha).",
            file=sys.stderr,
        )
        return 1
    print("Token lint passed: no raw-literal count increased.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
