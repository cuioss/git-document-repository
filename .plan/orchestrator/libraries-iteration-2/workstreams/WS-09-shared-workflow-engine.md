# WS-09: git-forms on the shared workflow engine

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

`git-forms` runs its document workflows on the engine `workflow-core` of `cuioss/cui-workflow` (`LIB-1` there). The engine is ready; the
rollout page that plans the change is older than what this library has built since. The operator took the comparison as the first piece of
work on 2026-12-28.

## Scope

- In scope: the comparison and the owner's decisions (PLAN-54), then the steps with code, cut from its result.
- Out of scope: changes in `cui-workflow` and in Audit Notary. What the comparison finds wrong there is sent there by the operator.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-54-workflow-engine-comparison | running | documents only; the decisions before any code |

## Sequencing and Surface Notes

- The steps with code come after PLAN-52, which works in `git-forms`, and are staged on the operator's word.
