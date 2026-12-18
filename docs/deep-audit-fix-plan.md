# Deep Audit Fix Plan — branch `fix/deep-audit-product-pass`

Source: deep audit master + parts 01–06 (2026-12-18). Goal: fix every
identified major issue that can be fixed safely in one pass, highest
quality code, no regressions. Items needing product decisions or large
new subsystems are listed under Deferred with reasons, not silently dropped.

## Phase 1 — Stop the bleeding (S0/P0)
- Player: absolute startup deadline + candidate cap; stall timeouts
  12s/22s → 5s/8s; trickle cannot reset timer forever; parallel metadata
  hydration; unvalidated-network must not suppress failover forever;
  cooldown must not strand playback; staged loading labels + escape.
- Defaults: auto-skip intro OFF (offer pill, countdown+cancel+undo when
  enabled, Ep1 protected), autoplay cancel in Up Next, balanced quality
  on metered (720p cap), Wi-Fi-only downloads default ON, batch download
  small pre-select + MB estimate.
- Security: remove hardcoded TMDB key from source; backup must not export
  secrets.
- Accessibility floor: TextMuted contrast, 48dp targets, subtitle
  clearance, reduced-motion handling, dim artwork not text.

## Phase 2 — Product logic (P1)
- Home: Continue Watching inside first screenful (state-dependent hero),
  manual hero (no auto-rotate), dedupe rails, delete Most Popular,
  preference-aware Watch + unreleased guard, empty/error/stale states,
  per-card blur removed, hero preload current+next only, nav labels fixed.
- Details: CTA state machine (unreleased/resume/next/completed/movie),
  spoiler protection default, sticky CTA dp threshold tied to hero CTA,
  unreleased tap explains instead of download picker, airing date/time +
  notify affordance, cast up, duplicate Info/Download/Trailer reduced,
  batch MB estimate.
- Feedback: one system, Undo on reversible actions, Toasts → banner,
  error card remedies (Retry / Switch source / category / Extensions),
  layer-named errors.
- Naming: one library name user-facing.

## Phase 3 — System (P1/P2)
- Token scales: colour roles, radii, spacing, type floor 11sp, durations;
  semantic colours deduplicated (one gold, one airing green); lint gate
  script with baseline ratchet.
- Copy: remove eyebrow pills, "Optimal stream" claim, generic claims.

## Deferred (needs decision / large subsystem, tracked not dropped)
- Play-tap activation flow ending in verified playback (needs UX decision
  on repo/add-on consent copy).
- AniList/MAL sync, search alias index, follow→notify scheduling,
  in-app update check, share deep links (new subsystems; separate PRs).
- Full About-dialog deletion in Details (needs content migration audit).
