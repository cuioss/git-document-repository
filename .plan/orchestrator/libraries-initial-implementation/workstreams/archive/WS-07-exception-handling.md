# WS-07: Exception handling — no broad catch outside framework code

epic: libraries-initial-implementation

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

The owner's rule of 2026-12-07 (handle-open, item 11): "Catching / throwing a throwable / Exception / RuntimeException is
always a bug if not in framework code. The plan needs to understand what can go wrong and document the corresponding
exception." Every broad catch (`Throwable`, `Exception`, `RuntimeException`, `Error`) and every broad `throws` in the main
sources of the six modules is analysed: what the called code can really throw, which of those failures is an expected
outcome (caught by its specific type and returned as a result) and which is a bug (propagates). What an extension point
may throw is documented on the interface. The workstream closes when no broad catch is left in main code except one the
owner accepted as framework code.

## Scope

- In scope: the main sources of `git-core`, `git-testing`, `git-store`, `git-forms`, `git-timestamp`, `git-directory`;
  their tests where a test pins today's broad isolation; the Javadoc of every extension interface; the requirements and
  design text that state the isolation of callbacks; the rule in `AGENTS.md` Conventions.
- Out of scope: the per-module container plans of the 2026-12-07 handle-open (HO-5 and following), which start after this
  workstream's plan has landed.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-35-exception-handling | staged | one plan on the owner's word ("make it a single plan"); six deliverables |

## Sequencing and Surface Notes

- Touches all six modules and `AGENTS.md`: it overlaps every container plan and the documentation plan of HO-18, so it
  runs alone, before them.
