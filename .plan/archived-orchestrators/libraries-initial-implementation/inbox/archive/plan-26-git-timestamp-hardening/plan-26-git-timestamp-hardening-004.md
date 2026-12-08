envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:13Z

# Candidate lesson: `get-deliverable --number` instead of `--deliverable-number`

Source plan: plan-26-git-timestamp-hardening (signal: script-failure cluster, notation `plan-marshall:manage-solution-outline:manage-solution-outline`).

## What happened

At 08:50:37Z, at the start of phase 5, `manage-solution-outline get-deliverable` was called with `--number`. Argparse rejected it (exit 2, `failure_kind=argparse_rejection`):

`--number` is not declared for `plan-marshall:manage-solution-outline:manage-solution-outline get-deliverable`: ['deliverable-number', 'plan-id']

## Candidate rule

`get-deliverable` takes the typed-ID flag `--deliverable-number` together with `--plan-id`. Do not shorten typed-ID flags to `--number`. The argument-naming standard requires typed IDs, and the executor rejects the short form.
