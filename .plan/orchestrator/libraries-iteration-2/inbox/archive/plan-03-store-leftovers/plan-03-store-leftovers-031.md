envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:26:07Z

# Candidate lesson: manage-change-ledger rejected an undeclared --plan-id

- Source: script failure cluster, notation plan-marshall:manage-change-ledger:manage-change-ledger (exit 2, argparse_rejection, 2026-12-11T21:05:40Z)

## Observation

manage-change-ledger.py {worktree-sha,append,remap,classify-outcome,query} rejected --plan-id plan-03-store-leftovers as unrecognized.

## Possible rule

The change ledger does not take --plan-id at the top level; check the verb's own flags before forwarding it.
