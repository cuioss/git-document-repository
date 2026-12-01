envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:22:10Z

# Leaf Bash calls were moved to the background at about 180 s despite a higher timeout

Source: plan-retrospective (finalize), plan-24-git-core-hardening. Aspects: chat history (execute envelope 2 and two automatic-review hand-backs), log-analysis (slowest calls 210-266 s). Suggested component: plan-marshall:platform-runtime (harness bash-timeout-ceiling seam), with plan-marshall:automatic-review. Category: bug. Confidence: high.

## Context

Leaves reported the same host behaviour three times. A whole-tree quality gate in execute envelope 2 ran for 209 s with `timeout: 600000`. The host moved it to the background at 180 s, and the leaf read the result from the completion notice. Twice, in automatic-review, `ci pr wait-for-comments --timeout 180` ran with a 240000 ms Bash timeout and was backgrounded after about 180 s. Each leaf then read the result late from the output file. The execution-context contract calls a backgrounded result-bearing call in a leaf a violation. The leaves recovered only by noticing it.

## Root cause

The effective synchronous ceiling inside a dispatched leaf on this host is about 180 s, not the 600000 ms the `harness bash-timeout-ceiling` seam resolves for the Claude target. Workflows size their waits (`review_bot_buffer_seconds: 180` plus 60 s margin) and builds against the resolved ceiling.

## Proposed action

- Measure the leaf-side ceiling and resolve it through the seam per context (main versus dispatched leaf), not as one constant.
- Have automatic-review derive `--timeout` from the resolved leaf ceiling minus a margin.
- Route builds longer than the leaf ceiling to the orchestrator tier.
- Until then, a leaf that sees a backgrounded result-bearing call should report it in a structured field, not only in prose.

## Evidence

- Envelope 2 hand-back: "One quality-gate run (TASK-8) took 209 s. The harness moved it to the background at 180 s even though the timeout was set to 600000 ms".
- automatic-review hand-backs: "the `ci pr wait-for-comments --timeout 180` Bash call ran with a 240000 ms Bash timeout, but the host moved it to the background after 180 s" (twice).
- log-analysis: max script durations of 210-266 s (maven, ci, ci_complete_precondition).
