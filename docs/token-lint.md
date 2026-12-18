# Token lint gate

Design tokens live in `core/designsystem/theme/` (`AnimaColors`,
`AnimaAlpha`, `AnimaRadius`, `AnimaSpacing`, `AnimaTypography`,
`AnimaMotionTokens`). Raw literals that route around them —
`Color(0x...)`, `Color.White.copy(...)`, `RoundedCornerShape(N.dp)`,
and `fontSize` below the 11sp floor — are counted per feature area by
`scripts/token_lint.py` against `scripts/token_lint_baseline.json`.

```bash
python3 scripts/token_lint.py                    # fail if any count increased
python3 scripts/token_lint.py --update-baseline  # after removing literals
```

The gate is a ratchet: decreases always pass, increases fail. Refresh
the baseline in the same change that removes literals so the debt
cannot creep back. It is intentionally a standalone script (no Gradle
task) so it can run in CI or locally with only python3.
