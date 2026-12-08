envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:47:24Z

# Candidate lesson: finalize loop-backs re-fire every review step as a full round

component=plan-marshall:phase-6-finalize
category=improvement
confidence=high
source=plan-retrospective (plan-efficiency, log-analysis dispatch boundaries, status phase_steps)

## Context

plan-29-forms-hardening-2 (multi_module bug fix, 4 deliverables, 28 files) used 7.9M dispatched tokens against the 2.0M error anchor for its bucket, and 171 minutes of worked time against the 150-minute anchor. 6-finalize alone took 4.24M tokens (54%). Finalize looped back to 5-execute twice on review-bot findings, and after each loop-back eight steps fired again (simplify, functional-review, code-review, pre-push-quality-gate, ci-verify, automatic-review, sonar-roundtrip, push), each ending with `firing_count: 3`. Both later functional and code review rounds ran as `round_kind: full`, although the second loop-back changed one commit (36fd074, 7 files).

## Root cause

A loop-back re-runs the review steps over the whole plan diff instead of over the commits added since the step last completed (`head_at_completion`), so every review-bot round costs about one full finalize pass.

## Proposed action

On a re-fire, give functional-review, code-review and simplify a delta scope by default (the commits since the step's recorded `head_at_completion`), and keep a full round for the first firing or an explicit request. Report the delta scope in the step's facts so the retrospective can tell a delta round from a full one.

## Evidence

- aspect: plan_efficiency - total_tokens=7905230 vs multi_module+bug_fix error at 2.0M; max_phase_token_share=0.54 (6-finalize=4237585)
- aspect: log_analysis - 6-finalize has 13 dispatch-boundary rows: 8 step_complete, 2 returned_with_findings, 2 blocked_session_restart, 1 error
- status.metadata.phase_steps: firing_count 3 on code-review, functional-review, finalize-step-simplify, ci-verify, sonar-roundtrip, pre-push-quality-gate; round_kind full on the reviews
