envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:43:15Z

# Candidate lesson: review_support validate takes --verdict-file, not --findings-file

Signal source: script-failure cluster plan-marshall:phase-6-finalize:review_support (1 argparse rejection).

## Observation

2026-12-06T11:27:26Z, during the code-review round: `review_support validate --findings-file ...` exited 2; the flag is
not declared. Declared flags: --kind, --plan-id, --verdict-file, --verifier-file. The executor's rejection named the
fix (use --verdict-file).

## Candidate rule

Call `review_support validate` with `--verdict-file` (and `--verifier-file` for the verifier output); the review
artifact is a verdict, not a findings file. Check whether the code-review workflow body names the file as a "findings
file" in a way that suggests the wrong flag.

## Evidence

- Work log 6a8ecf.
