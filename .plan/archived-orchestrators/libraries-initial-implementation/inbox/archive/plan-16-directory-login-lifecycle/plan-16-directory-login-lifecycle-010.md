envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:51:31Z

component=plan-marshall:phase-6-finalize
category=improvement
confidence=high
source_aspects=execution-context-dispatch-audit,logging-gap-analysis

# Emit a DISPATCH line for every finalize step firing

## Context

In plan-16-directory-login-lifecycle the finalize dispatcher wrote 9 `[DISPATCH]` lines against 59 step completions (ratio 0.153). Six of 13 terminal steps (architecture-refresh, automatic-review, branch-cleanup, ci-verify, pre-push-quality-gate, push) have no token or dispatch evidence, and none of the 24 finalize boundary rows carries a step key, so 70 execution rows stay unpaired. The dispatch audit therefore grades its own confidence low.

## Root cause

Only some finalize step firings go through the emitting seam, and boundary rows are written without the step_id the firing comparison keys on.

## Proposed action

Emit the dispatch line (or an explicit inline marker) for every finalize step firing, re-fires included, and stamp step_id on each record-dispatch-boundary row.

## Evidence

- execution-context-dispatch-audit: channel_completeness ratio 0.153, confidence low; no_evidence 6 of 13
- execution-context-dispatch-audit: firing_comparison 6-finalize keyless_boundary_rows 24, unpaired_execution 70
