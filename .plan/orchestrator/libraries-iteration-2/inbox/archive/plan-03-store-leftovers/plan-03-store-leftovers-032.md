envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:26:13Z

# Candidate lesson: invented verb "qgate query" on manage-findings

- Source: script failure cluster, notation plan-marshall:manage-findings:manage-findings (exit 2, argparse_rejection, 2026-12-11T14:57:53Z)

## Observation

`query` is not a registered verb for manage-findings qgate; the registered verbs are add, clear, list, resolve, resolve-by-rule, resolve-evidenced. Happened during functional-review round 2.

## Possible rule

Use qgate list with --phase and --resolution filters to read Q-Gate findings; there is no query verb.
