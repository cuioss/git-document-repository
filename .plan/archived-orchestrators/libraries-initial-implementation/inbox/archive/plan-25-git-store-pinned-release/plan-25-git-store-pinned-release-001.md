envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:10Z

component=plan-marshall:automatic-review
category=bug
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=automated_review

# A leaf's long review-bot wait is backgrounded by the host Bash ceiling

## What happened

During finalize of plan-25 (PR #90), a dispatched leaf ran the review-bot wait (about 240 s) as one synchronous Bash call.
The host moved the call to the background (`result_bearing_call_backgrounded`), so the leaf lost the result it needed for
its next step. The main-context orchestrator had to run the long wait itself and then re-dispatch the leaf with shorter,
bounded calls.

## Rule

Inside a dispatched leaf, never issue a result-bearing wait longer than the host's Bash ceiling for that leaf. Split the
wait into bounded calls that each return well below the ceiling (for example under 100 s), or hand the wait back to the
orchestrator, which owns the sanctioned long-running wait seam. A workflow that prescribes a single long wait inside a leaf
should prescribe the bounded form instead.

## Evidence

- Plan: plan-25-git-store-pinned-release, step automatic-review, PR #90.
- Classification: result_bearing_call_backgrounded.
