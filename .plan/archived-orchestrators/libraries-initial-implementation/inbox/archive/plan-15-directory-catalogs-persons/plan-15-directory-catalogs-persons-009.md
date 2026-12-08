envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:44:30Z

## Candidate lesson: emit a [DISPATCH] line for every finalize re-fire dispatch

component=plan-marshall:phase-6-finalize category=bug confidence=high

**Observation.** In plan-15-directory-catalogs-persons, the 6-finalize phase recorded 36 dispatch-boundary rows but only 11 finalize-scoped `[DISPATCH]` work-log lines. The dispatch audit rates channel confidence low (ratio 0.22). Re-fires from 08:21Z on logged an `Executing step ... (re-fire ...)` line and no `[DISPATCH]` line. Lines the orchestrator wrote by hand used non-canonical component names: `(plan-marshall:execute-context.phase-5-execute)` instead of `execution-context`, and `(plan-marshall:execution-context.phase-5-execute-envelope-6)`. Execute envelope 6 was dispatched with `role=default` (decision log 4f0522), not `phase-5-execute`.

**Why it matters.** The retrospective's dispatch audit and firing comparison key on the `[DISPATCH]` channel. With it missing, dispatch coverage for finalize can only be read from token records, and every one of the 52 finalize execution rows came out unpaired (firing_comparison paired_firings 0).

**Corrective action (for the orchestrator to weigh).** Have every finalize dispatch, re-fires included, go through the same seam that writes the `[DISPATCH]` line and resolves the role, so no dispatch depends on a hand-written line. Execute re-entry from finalize should resolve `role=phase-5-execute`.

**Evidence.** fragment execution-context-dispatch-audit (channel_completeness dispatch_line_count 11, boundary rows 36, by_role default 1); work.log 479, 544, 592; decision log 4f0522.
