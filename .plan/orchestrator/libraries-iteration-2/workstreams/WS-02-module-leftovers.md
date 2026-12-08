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
| PLAN-02-core-leftovers | staged | `git-core`, `git-testing` |
| PLAN-03-store-leftovers | staged | `git-store` |
| PLAN-04-forms-leftovers | staged | `git-forms` |
| PLAN-05-timestamp-leftovers | staged | `git-timestamp` |
| PLAN-06-directory-leftovers | staged | `git-directory`, the `PersonDirectory` interface of `git-store` |
| PLAN-17-callback-failure-policy | staged | `git-store`, `git-directory`, `git-forms` `CloneReader` (after PLAN-04, PLAN-06) |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
