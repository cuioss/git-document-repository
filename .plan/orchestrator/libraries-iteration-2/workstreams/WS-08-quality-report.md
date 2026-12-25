# WS-08: Findings of the quality report

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

`doc/quality-report/` (#230 `9742172c`) is a review of code, tests, documents and security at `7169aa74`: 13 findings of severity high, 95
medium, 247 low, 40 without a defect. The operator took the high ones into this epic on 2026-12-25; the medium ones are planned afterwards,
grouped by their shared cause; a low one is fixed only where a plan rewrites the same place.

## Scope

- In scope: the high findings (PLAN-33 to PLAN-35), then plans for the medium ones. Each plan marks what it fixed in the report.
- Out of scope: new features; the report's questions to the owner that no staged plan needs.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-33-working-tree-commits | staged | CORE-C-1, -2, -3; `git-core` only, beside PLAN-24 |
| PLAN-34-versions-and-four-eyes | staged | SEC-B-1 (with -9, -10), FORMS-A-9, SEC-B-3, FORMS-A-1; after PLAN-24 |
| PLAN-35-one-bad-input-stops-nobody | staged | SEC-D-1, STORE-D-1, FORMS-B-1, NEW-FORMS-B-1, FORMS-B-2, DIR-A-1; after PLAN-34 |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
