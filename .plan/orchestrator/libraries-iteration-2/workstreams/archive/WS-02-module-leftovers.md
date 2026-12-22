# WS-02: Module leftovers — one container plan per module

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

Carry every open finding and owner decision of `libraries-initial-implementation` (HO-1 to HO-21, its Open Defects) into one plan per module, as its HO-5 decided.

## Scope

- In scope: Main and test sources of the six modules, their design and guide sections touched by the changes, `AGENTS.md`'s module paragraph.
- Out of scope: New features; the documentation rewrite (WS-01).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-02-core-leftovers | staged | `git-core`, `git-testing` (after PLAN-01) |
| PLAN-03-store-leftovers | staged | `git-store` (after PLAN-02 and PLAN-22) |
| PLAN-04-forms-leftovers | staged | `git-forms` (after PLAN-03) |
| PLAN-05-timestamp-leftovers | staged | `git-timestamp` (after PLAN-01) |
| PLAN-06-directory-leftovers | staged | `git-directory`, the `PersonDirectory` interface of `git-store` (after PLAN-03) |
| PLAN-17-callback-failure-policy | staged | `git-store`, `git-directory`, `git-forms` `CloneReader` (after PLAN-04, PLAN-06) |
| PLAN-21-binary-content | staged | `git-core`, `git-store`: streamed binary content (after PLAN-17, before PLAN-07 and PLAN-11; owner, 2026-12-08) |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
