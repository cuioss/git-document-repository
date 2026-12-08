envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:22:23Z

# Dispatch-boundary rows carried no step_id and no context load, so this plan's spend cannot be attributed

Source: plan-retrospective (finalize), plan-24-git-core-hardening. Aspects: execution-context-dispatch-audit (firing_comparison, dispatch_coverage, channel_completeness), logging-gap-analysis, plan-efficiency, metrics.md. Suggested component: plan-marshall:plan-marshall (orchestrator calls to manage-metrics record-dispatch-boundary). Category: improvement. Confidence: high.

## Context

All 9 dispatch-boundary rows of this plan (4-plan 1, 5-execute 5, 6-finalize 3) are keyless: none carries `--step-id`. All 9 leave the four context-load columns `unmeasured`. As a result, `firing_comparison` paired 0 of 18 `execution_log` rows. Finalize recorded 3 boundary rows against 30 `[DISPATCH]` lines, and 10 of 13 terminal finalize steps have no token evidence (channel confidence low). The two measures of 5-execute differ fivefold: phase `total_tokens` 406,855 against a boundary sum of 2,143,973, and the report takes the larger one. 1-init has no token figure, and 5-execute has no worked duration, so the efficiency ratios rest on 4 or 5 of 6 phases.

## Root cause

The orchestrator calls `record-dispatch-boundary` with the token totals only. It omits the step key and the per-dispatch input, output and cache figures the recorder accepts. It also does not call the recorder for most finalize step dispatches.

## Proposed action

- Forward `--step-id` on every `record-dispatch-boundary` call, and the four context-load flags where the dispatch return carries them.
- Call the recorder after every finalize step dispatch, not only after review-shaped ones.
- Add a retrospective check that flags a plan whose boundary rows are all keyless, so the regression is visible.

## Evidence

- execution-context-dispatch-audit: `keyless_boundary_rows` 1/5/3, `paired_firings` 0 in every phase, `dispatch_coverage` 3 dispatched / 10 no_evidence, `channel_completeness` confidence low (ratio 0.182).
- log-analysis `dispatch_boundaries`: every row lists all four context-load columns as unmeasured.
- metrics.md: "5-execute -> dispatch_boundary_total 2,143,973 (> total_tokens 406,855)"; "Tokens unknown ... 1-init".
