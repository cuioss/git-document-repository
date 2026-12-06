envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:43:09Z

# Candidate lesson: manage-metrics record-dispatch-boundary rejected by argparse

Signal source: script-failure cluster plan-marshall:manage-metrics:manage-metrics (1 argparse rejection).

## Observation

2026-12-06T11:22:35Z, right after functional-review round 3 closed: `manage-metrics record-dispatch-boundary` exited 2
with its usage text (required: --plan-id, --phase, --termination-cause from a closed choice list:
voluntary_checkpoint, task_complete_returned_verbatim, budget_yield, harness_cancellation, error,
clean_exit_queue_empty, step_complete, blocked_user_review, blocked_session_restart, task_batch_complete,
agent_returned, returned_with_findings, ...). The logged detail is truncated, so the offending argument is not
recorded; most likely a missing --phase or a --termination-cause value outside the choice list.

## Candidate rule

Pass --phase and a --termination-cause from the declared choice list when recording a dispatch boundary; and the
script-failure log line should keep the argparse error line (the last line of the usage output), not only the
truncated usage head, so the rejected argument can be identified afterwards.

## Evidence

- Work log 255de8.
