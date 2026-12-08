envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:04:32Z

component=plan-marshall:phase-3-outline
category=improvement
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=retrospective
confidence=high

# Record per-file outline assessments on deep-lane plans

## Context

Plan-25 ran the deep planning lane and wrote an 8-deliverable outline with 18 mutation paths and 9 read paths. It
recorded no per-file assessments. Because the assessment store was empty, the 3-outline Q-Gate reported
`assessment-coverage` and `missing-coverage` as `not_run_validators`. At the retrospective, `outline-vs-shipped` found
`assessments_store_present: false`, and all 25 realized paths fell into `touched_but_unassessed`. So the include and
exclude comparisons had a denominator of 0 and checked nothing.

## Root cause

The deep-lane outline wrote the declared file lists in the outline text only. It never wrote the per-file assessments
that the coverage validators and the outline-vs-shipped aspect read. With an empty store, both checks quietly evaluate
an empty population instead of failing.

## Proposed action

Make the deep-lane outline record one assessment per declared path (certain include or read, with the reason). Fail the
outline Q-Gate, or at least warn, when a deep-lane outline with declared files leaves the store empty, instead of
listing the two validators as not run.

## Evidence

- Q-Gate 3-outline leaf: `not_run_validators[2]: assessment-coverage,missing-coverage`, "the assessment store for this
  plan is empty".
- aspect: outline_vs_shipped: `assessments_store_present: false`, `assessments_read: 0`, `touched_but_unassessed`
  25 of 25.
- status.metadata.planning_lane: deep.
