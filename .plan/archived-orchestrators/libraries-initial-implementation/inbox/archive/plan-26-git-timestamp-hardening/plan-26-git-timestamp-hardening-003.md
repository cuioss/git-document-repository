envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:08Z

# Candidate lesson: invented verb `manage-findings qgate query`

Source plan: plan-26-git-timestamp-hardening (signal: script-failure cluster, notation `plan-marshall:manage-findings:manage-findings`).

## What happened

At 08:42:13Z, after the phase-3 Q-Gate validation, a call to `manage-findings qgate query` was rejected by argparse (exit 2, `failure_kind=argparse_rejection`):

`query` is not a registered verb for `plan-marshall:manage-findings:manage-findings qgate`: ['add', 'clear', 'list', 'resolve', 'resolve-by-rule', 'resolve-evidenced']

## Candidate rule

To read Q-Gate findings, use `manage-findings qgate list`. The `qgate` noun has no `query` verb. This is the verb-paraphrase signature: a plausible verb was invented instead of taken from the canonical invocation block.
