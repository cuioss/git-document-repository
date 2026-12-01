envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:21:37Z

# Survey and conditional files: declared intent did not match execution, and the footprint was never reconciled

Source: plan-retrospective (finalize), plan-24-git-core-hardening. Aspects: artifact-consistency, manifest-decisions rule M6, request-result-alignment, chat history (4-plan and envelope-3 hand-backs). Suggested component: plan-marshall:phase-5-execute (with plan-marshall:phase-3-outline). Category: improvement. Confidence: high.

## Context

The retrospective found a declared-vs-realized mismatch of 2 declared-but-unrealized and 15 realized-but-undeclared paths. Deliverable 6 listed 32 test classes under `Files to survey:` with `(read)` intent and 4 under `Files expected to mutate:`. The survey then annotated 14 more of the surveyed classes (19 in total). TASK-12 reported "no divergence to report", because it compared the annotated set with `git-testing.adoc`, not with the plan's declared footprint. The 4-plan dispatch had already warned: "If the survey finds more unannotated classes ... Those extra files are not declared steps." In the other direction, deliverables 3 and 7 declared `InterceptingTransportProtocol.java` and `RefusingReceiveProtocol.java` as `write-replace`, although the outline text said each is changed "only if" needed. Execution correctly left both unchanged.

## Root cause

A survey deliverable that promotes read-intent files to mutations has no step that records the promotion in the plan's declared footprint. A conditional edit has no intent value of its own, so it was declared as an unconditional `write-replace`.

## Proposed action

- When a survey task moves a file from the survey list to the mutate list, update the declared footprint in the same task (for example `manage-references` / outline update), and report the promoted paths in the task result.
- In the outline, declare a conditional edit with the survey pair (`Files to survey:` plus a change-per-file condition), not as `write-replace` under `Affected files:`.
- Then the retrospective's set comparison and the functional review's attribution read the real plan, not the first estimate.

## Evidence

- artifact-consistency: recall 91%, `outline_only` 2, `references_only` 15.
- manifest-decisions: `declared_vs_realized_set` fail (M6).
- Envelope-3 hand-back: "The 4 planned classes plus the 14 classes the survey added now carry @HermeticGitConfiguration ... no divergence to report".
- TASK-6 and TASK-10 results: `InterceptingTransportProtocol` and `RefusingReceiveProtocol` unchanged.
