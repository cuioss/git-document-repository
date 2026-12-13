envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:26:16Z

# Candidate lesson: get-deliverable takes --deliverable-number, not --number

- Source: script failure cluster, notation plan-marshall:manage-solution-outline:manage-solution-outline (exit 2, argparse_rejection, 2026-12-13T10:41:15Z)

## Observation

`--number` is not declared for manage-solution-outline get-deliverable; the declared flags are --deliverable-number and --plan-id. Happened in a functional-review dispatch.

## Possible rule

Use the typed-id flag --deliverable-number for get-deliverable.
