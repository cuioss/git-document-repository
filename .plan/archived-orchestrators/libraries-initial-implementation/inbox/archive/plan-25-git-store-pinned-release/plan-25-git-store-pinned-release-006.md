envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:51Z

component=plan-marshall:manage-solution-outline
category=bug
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=script_failure_cluster

# get-deliverable called with --number instead of --deliverable-number

## What happened

At the start of phase 5 of plan-25 (2026-11-30T17:49:37Z) a call to
`plan-marshall:manage-solution-outline:manage-solution-outline get-deliverable` passed `--number`. The parser declares
only `--deliverable-number` and `--plan-id`, so the call was an argparse rejection (exit code 2,
`failure_kind=argparse_rejection`). It was the run's only script-failure cluster.

## Rule

Take the flag names of `get-deliverable` from its canonical invocation: `--plan-id {plan_id} --deliverable-number {n}`.
This is the verb-paraphrase class of the typed-ID flag rule (`--deliverable-number`, not `--number`). If the
phase-5 workflow text that drove the call names `--number`, correct that text.

## Evidence

- Plan: plan-25-git-store-pinned-release, work log entry 6a94f5:
  "`--number` is not declared for `plan-marshall:manage-solution-outline:manage-solution-outline get-deliverable`:
  ['deliverable-number', 'plan-id']".
