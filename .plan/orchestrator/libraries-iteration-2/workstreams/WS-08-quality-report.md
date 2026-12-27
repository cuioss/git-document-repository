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
| PLAN-33, 34, 36 to 42 | shipped | landings/ of each |
| PLAN-35-one-bad-input-stops-nobody | shipped | #262, landings/PLAN-35.md |
| PLAN-43-rollover-closing-and-listing | shipped | #268, landings/PLAN-43.md; the majors of PLAN-37 |
| PLAN-44-unreadable-person-entry | shipped | #266, landings/PLAN-44.md; DIR-A-1 |
| PLAN-45-transfer-deadline-and-clone-owner | running | SEC-A-1 (part of `git-core`), SEC-A-2 |
| PLAN-46-refused-matches-and-anchor-notes | staged | the majors of PLAN-35; after PLAN-43 |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
