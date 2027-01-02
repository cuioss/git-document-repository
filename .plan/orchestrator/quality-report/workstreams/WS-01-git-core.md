# WS-01: git-core and git-testing

epic: quality-report

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The open findings of `git-core` with its package `worktrees`, and of `git-testing`. PLAN-01 also gives the other modules their shared checks. The workstream closes when each of its findings is fixed, refuted or an accepted limit.

## Scope

- In scope: `git-core`, `git-testing`, the test resources that register the isolation
- Out of scope: callers in the modules above

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-01-core-transport-and-objects | staged | transport, objects, notes, shared checks |
| PLAN-02-worktrees-and-git-testing | staged | working trees, test isolation |

## Sequencing and Surface Notes

- PLAN-01 before PLAN-02: both change the documents of `git-core`.
