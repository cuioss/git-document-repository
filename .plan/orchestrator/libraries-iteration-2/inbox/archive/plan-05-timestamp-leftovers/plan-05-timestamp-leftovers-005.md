envelope_version=1
sender_type=plan
sender_id=plan-05-timestamp-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T17:23:41Z

component=plan-marshall:automatic-review
category=bug
confidence=high
source=plan-retrospective

# Keep the review-bot wait under the host's foreground limit

## Context

In PLAN-05 (plan-05-timestamp-leftovers) both automatic-review dispatches issued `pr wait-for-comments --timeout 180` with a 240000 ms Bash timeout. Both times the host moved the call to the background at about 180 s. The call finished cleanly (timed_out true, new_count 0), so nothing was lost, but each leaf reported it as a contract violation: a dispatched leaf must not background result-bearing work.

## Root cause

The workflow sizes the wait from `review_bot_buffer_seconds` (default 180) and assumes the `harness bash-timeout-ceiling` seam allows it in the foreground. In this runtime the effective per-call foreground limit was about 180 s, so a 180 s wait plus overhead crosses it.

## Proposed action

Split the wait into polls that each stay well under the resolved foreground limit (for example 2 x 90 s), or resolve the limit from the seam and clamp `--timeout` below it with margin. Check that the seam reports the limit the host actually enforces.

## Evidence

- chat-history-analysis: two separate automatic-review hand-backs report the host backgrounding the 180 s wait
- log-analysis: tools-integration-ci owns 10.7% of plan script time (9 calls, max 436 s)
