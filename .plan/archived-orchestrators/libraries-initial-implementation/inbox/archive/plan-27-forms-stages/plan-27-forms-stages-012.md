envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:33Z

# Candidate lesson: argparse rejection on plan-marshall:manage-status:manage-status read --field

Source: script-failure cluster, notation plan-marshall:manage-status:manage-status, work log [ERROR] line 8dff7e (2026-12-01T15:19:38Z, phase 6-finalize, between finalize-step-simplify and the functional-review re-fire).

## Observation

A `manage-status read` call passed `--field`, which `read` does not declare (declared: plan-id, store). The flag exists on sibling verbs `metadata --field` and `update-field --field`. Exit 2, failure_kind=argparse_rejection.

## Candidate rule

To read a single status value use `manage-status metadata --field ...` (or read the whole document with `read` and pick the field); `read` takes no field selector. Recurrence signature: a flag borrowed from a sibling verb.
