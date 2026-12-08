envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:47:35Z

# Candidate lesson: pass --step-id to record-dispatch-boundary so boundary rows join the execution log

component=plan-marshall:plan-marshall
category=improvement
confidence=high
source=plan-retrospective (execution-context-dispatch-audit firing_comparison, logging-gap-analysis)

## Context

In plan-29-forms-hardening-2 all 21 dispatch-boundary rows (4-plan 1, 5-execute 7, 6-finalize 13) were recorded without a step key and without the four context-load columns. The retrospective's firing comparison therefore paired 0 boundary rows with the 36 execution-log rows (`keyless_boundary_rows` equals `boundary_rows` in every phase), and `context_position_cost` reports all 21 rows as unmeasured.

## Root cause

The orchestrator call sites of `manage-metrics record-dispatch-boundary` omit `--step-id` (and the `--input-tokens` / `--output-tokens` / cache flags), so the ledgers fall back to a timestamp window that did not pair a single row here.

## Proposed action

Forward the dispatched step key (`record-step` step_id, for example `code-review` or the execute envelope id) as `--step-id` on every `record-dispatch-boundary` call in the plan-marshall orchestrator workflows, and forward the context-load figures when the runtime exposes them.

## Evidence

- aspect: execution-context-dispatch-audit - firing_comparison: 4-plan keyless 1 of 1, 5-execute keyless 7 of 7 (6 execution rows unpaired), 6-finalize keyless 13 of 13 (30 execution rows unpaired)
- aspect: log_analysis - context_position_cost total_rows 21, measured_rows 0
