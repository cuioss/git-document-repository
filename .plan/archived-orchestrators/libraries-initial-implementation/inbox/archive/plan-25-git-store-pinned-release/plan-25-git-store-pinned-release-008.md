envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:04:22Z

component=plan-marshall:phase-6-finalize
category=improvement
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=retrospective
confidence=high

# Scope gate re-fires after a finalize loop-back to what the fix changed

## Context

Plan-25 (multi_module bug_fix, 8 deliverables) used 4.0M tokens over the 5 measured phases. The error anchor for its
bucket is 2.0M. 6-finalize was the largest phase, at 1.65M tokens (41%), against 1.18M for all of 5-execute. One
loop-back for three CodeRabbit findings added two small fix tasks (gitlink paths, a Javadoc wording). After it, every
head-bound gate fired again on the new head: finalize-step-simplify ran 4 times, and functional-review, code-review,
pre-push-quality-gate, ci-verify and sonar-roundtrip ran twice each. One re-fire of code review or functional review
costs about 330K to 500K tokens.

## Root cause

The gates are bound to HEAD, so any new commit invalidates every gate's `head_at_completion`, whatever the commit
changed. Nothing scales the re-fire to the size or the kind of the delta. A Javadoc-only follow-up costs a full second
review round.

## Proposed action

After a loop-back, compute the delta between the recorded `head_at_completion` and the new head. Let each gate declare
an incremental mode, for example review only the delta files, or skip simplify when the delta has no production-code
surplus. Keep the full re-fire as the default only when the delta touches files outside the earlier round's scope.
Record the incremental or full choice as a fact on the step, so the retrospective can tell the two apart.

## Evidence

- aspect: plan_efficiency: [BUDGET] tokens=4012505 against the multi_module+bug_fix error anchor at 2.0M; the
  dominant phase is 6-finalize=1651865.
- status.metadata.phase_steps["6-finalize"]: firing_count 4 (simplify), 2 (functional-review, code-review,
  pre-push-quality-gate, ci-verify, sonar-roundtrip, automatic-review).
- log_analysis dispatch_boundaries 6-finalize: rows of 326866, 363954, 503293 and 359952 tokens.
- This differs from candidate 002 of the same plan, which is about batching corrections before the gates record the
  head. This candidate is about the cost of the re-fire once a loop-back is unavoidable.
