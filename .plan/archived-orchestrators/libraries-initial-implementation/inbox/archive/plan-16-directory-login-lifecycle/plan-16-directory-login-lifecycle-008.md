envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:51:16Z

component=plan-marshall:manage-metrics
category=improvement
confidence=high
source_aspects=plan-efficiency,llm-to-script-opportunities,log-analysis

# Capture dispatch usage from the harness instead of hand-typed figures

## Context

In plan-16-directory-login-lifecycle the orchestrator fed the metrics accumulator one estimated usage sample, then logged a corrective WARNING. It also issued several `accumulate-agent-usage --help` calls carrying invented numbers, which recorded nothing. All 33 dispatch-boundary rows carry unmeasured token sub-columns, and 1-init has no token figure at all.

## Root cause

Token figures reach the store only when the orchestrator transcribes them by hand from each dispatch's usage tag, so a missing tag invites an estimate.

## Proposed action

Let the dispatch-boundary or accumulator verb take the harness usage block verbatim (or read it itself) and refuse a value with no source, so an estimate cannot enter the store.

## Evidence

- plan-efficiency: 17.2M tokens, 1-init unknown
- log-analysis: context_position_cost measured_rows 0 of 33
- dispatcher facts: one estimated sample with corrective WARNING; --help probes with invented numbers
