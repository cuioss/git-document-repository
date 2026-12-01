envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:21:48Z

# architecture-refresh committed descriptors of untouched modules and conflicted with a sibling plan

Source: plan-retrospective (finalize), plan-24-git-core-hardening. Aspects: chat history (operator decision after create-pr), invariant-summary (main_sha drift). Suggested component: plan-marshall:phase-6-finalize (architecture-refresh step). Category: improvement. Confidence: high.

## Context

This plan changed only `git-core`, `git-testing` and documents. Its finalize `architecture-refresh` step still committed regenerated descriptors (commit 57b286d): `_project.json` and the `enriched.json` of `git-forms`, `git-store` and `git-timestamp`. Plan 25 merged changes to those same descriptors while this plan was in finalize. PR #94 then conflicted with `main` on all four files. The operator had to choose "Drop my refresh commit", and the head moved once more. The step record says "tier 1 skipped: no affected modules", yet the commit still touched modules outside the plan.

## Root cause

The refresh regenerates and commits project-wide descriptors against the plan's base, not against current `main`. In an epic where sibling plans land in parallel, those files are a shared hotspot that every plan rewrites.

## Proposed action

- Limit the refresh commit to the descriptors of the modules in the plan's footprint, or skip the commit when no affected module changed.
- If project-wide files must change, refresh them against current `origin/main` right before push, not against the plan's base.
- For the epic: leave descriptor regeneration of untouched modules to the orchestrator's landing, not to each plan.

## Evidence

- Chat: operator decision "PR #94 conflicts with main on 4 architecture descriptor files ... Plan 25 merged those same descriptors ... Drop my refresh commit".
- status.json: architecture-refresh "descriptors refreshed and committed, tier 1 skipped: no affected modules".
- invariant-summary: main_sha drift 4-plan -> 5-execute (0f52e81 -> 100cbde).
