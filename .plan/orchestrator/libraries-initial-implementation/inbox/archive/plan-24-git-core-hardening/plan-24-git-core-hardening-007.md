envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:05Z

# Script failure: manage-references get called without the required --field

Source: script-failure cluster plan-marshall:manage-references:manage-references, plan-24-git-core-hardening, 2-refine re-dispatch (2026-11-30T17:25:53Z).

## Record

`[ERROR] script_failure notation=plan-marshall:manage-references:manage-references exit_code=2 failure_kind=argparse_rejection detail=Add the required flag(s) to manage-references get: ['field']`

## Candidate lesson

`manage-references get` reads one field and requires `--field`. A caller that wants the whole document needs the read verb that returns it, not `get` without a field. A single occurrence. The refine phase recovered, so this is low priority unless other plans of the epic show the same signature.
