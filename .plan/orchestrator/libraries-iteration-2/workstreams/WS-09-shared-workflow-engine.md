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
| PLAN-54-workflow-engine-comparison | shipped | #291, landings/PLAN-54.md; ADR-0019, five steps |
| PLAN-58-reserved-directory-and-step-save | shipped | #295, landings/PLAN-58.md; step 1 of ADR-0019: the reserved directory, a save from the step alone |
| PLAN-59-document-workflow-on-the-engine | shipped | #302 and #307, landings/PLAN-59.md; step 2 of ADR-0019: the engine, the dialect, the status file, every reader of the state |
| PLAN-63-rights-on-acts-and-the-offer | running | step 3 of ADR-0019: the right on the act `save`, the offer with a reason |

## Sequencing and Surface Notes

- The steps 2 to 5 of ADR-0019 follow one after the other, each staged on the operator's word. Their drafts are P-B to P-E in `inbox/archive/rb-54-workflow-engine-comparison/`.
- Step 3 is PLAN-63; steps 4 and 5 wait for it. The snapshot `workflow-core` `0.1.0-SNAPSHOT` resolves through the parent POM. It moves with every push there, so no release here before it is released.
- Step 4: what the binding of a commit leaves out (m2 of landings/PLAN-54.md). Step 5: a finalize resumed after a task write.
