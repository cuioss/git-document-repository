envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:25Z

# Candidate lesson: review-bot wait backgrounded by the host at 180 s

Source: process observation; work log [ERROR] at 2026-11-30T19:40:45Z (plan-marshall:automatic-review, PR #91).

Observed: `pr wait-for-comments` with timeout=180 (Bash timeout 240000 ms) was moved to the background by the host after 180 s. The result-bearing wait was lost, the step was not completed and was reported to the dispatcher; automatic-review was re-dispatched.

Mitigation applied (per the orchestrator): `review_bot_buffer_seconds` was lowered to 120, so the wait stays below the point where the host backgrounds it.

Possible rule: a synchronous wait inside a dispatched leaf must stay below the host's auto-background threshold, whatever Bash timeout is passed; the configured review-bot buffer should be bounded by that threshold.
