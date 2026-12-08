envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:47:04Z

component=plan-marshall:phase-6-finalize
category=bug

# Record a step-keyed dispatch boundary for every finalize dispatch

## Context

6-finalize ran from 10:57Z to past 20:43Z with 36 [DISPATCH] lines, 8 functional-review firings and 4 firings of each
HEAD-bound step, but `metrics-dispatch-boundaries-6-finalize.toon` holds only 5 rows, all before 11:29Z. All 11
boundary rows of the plan (4-plan, 5-execute, 6-finalize) carry no step id. The dispatch audit therefore paired 0 of
15 execution-log rows, classified 10 of 13 finalize steps as `no_evidence`, and graded channel confidence `low`. One
`record-dispatch-boundary` call was also rejected by argparse (already reported as docs-currency-017).

## Root cause

The finalize dispatcher does not call `record-dispatch-boundary` after every dispatch return (the later review, triage
and simplify returns wrote none), and the calls it makes omit `--step-id`.

## Proposed action

Call `record-dispatch-boundary --step-id {step}` after every finalize dispatch return, including loop-back re-fires and
triage dispatches, so the boundary ledger and the execution log join on the key.

## Evidence

- aspect: execution_context_dispatch_audit — firing_comparison: keyless_boundary_rows 5/5/1, paired_firings 0
- aspect: execution_context_dispatch_audit — dispatch_coverage no_evidence 10 of 13, channel_completeness ratio 0.116
- aspect: logging_gap_analysis — boundary rows stop at 11:28Z although the phase ran past 20:43Z
