envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:11:10Z

component=plan-marshall:plan-marshall
category=bug
source=plan-retrospective

# Forward the step id on every record-dispatch-boundary call

Source plan: plan-26-git-timestamp-hardening. Confidence: high (execution-context dispatch audit and logging-gap analysis agree, both from deterministic facts).

## Context

The plan recorded 36 dispatch-boundary rows (4-plan 1, 5-execute 13, 6-finalize 22). Every one of them is keyless: no `--step-id` was passed to `manage-metrics record-dispatch-boundary`. The dispatch audit's `firing_comparison` therefore paired 0 boundary rows with the 38 `execution_log[]` rows of 5-execute and 6-finalize, and every finalize step reads as unpaired. The same audit reports one `missing_dispatch_emission`: 6 finalize steps carry non-zero token attribution, but only 5 distinct `(role, workflow)` `[DISPATCH]` lines carry the finalize dispatcher as caller. The audit's channel confidence is `low` (5 finalize dispatch lines against 34 completions).

## Root cause

The orchestrator call sites of `record-dispatch-boundary` (phase dispatch in the plan-marshall workflows and the finalize step dispatcher) omit `--step-id`, which the verb documents as "forward on EVERY call"; an omitted flag writes an empty key. One finalize dispatch also went out without its `[DISPATCH]` emission.

## Proposed action

Pass `--step-id {step_id}` (the same key `record-step` writes) at every `record-dispatch-boundary` call site, and emit the `[DISPATCH]` line through the dispatch seam for every finalize dispatch, including re-fires after a loop-back. A plugin-doctor or contract test that fails on a `record-dispatch-boundary` invocation without `--step-id` in a workflow document would keep it from regressing.

## Evidence

- aspect: execution_context_dispatch_audit: firing_comparison keyless_boundary_rows 1 / 13 / 22, paired_firings 0 in every phase; missing_dispatch_emission 1 of 10 evaluated finalize steps
- aspect: logging_gap_analysis: 36 of 36 boundary rows carry no step_id; channel_completeness ratio 0.147, confidence low
