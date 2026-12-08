envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:58Z

# Script failure: manage-solution-outline get-deliverable called with --number (twice)

Source: script-failure cluster plan-marshall:manage-solution-outline:manage-solution-outline, plan-24-git-core-hardening, 5-execute (2026-11-30T18:16:51Z and 20:08:58Z).

## Record

`[ERROR] script_failure notation=plan-marshall:manage-solution-outline:manage-solution-outline exit_code=2 failure_kind=argparse_rejection detail=--number is not declared for get-deliverable: ['deliverable-number', 'plan-id']`

## Candidate lesson

The same invented flag `--number` was used on two separate execute re-entries. The declared flag is `--deliverable-number`. This is the verb-paraphrase or typed-ID-flag class of argparse rejection. It recurred inside one plan, so whichever phase-5-execute prose or prompt suggests the short form should name `--deliverable-number` explicitly.
