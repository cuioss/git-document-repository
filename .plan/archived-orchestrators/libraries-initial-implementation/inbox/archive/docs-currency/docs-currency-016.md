envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:43:02Z

# Candidate lesson: invented manage-findings verbs and flags (query, --format)

Signal source: script-failure cluster plan-marshall:manage-findings:manage-findings (4 argparse rejections).

## Observation

Four calls were rejected by argparse (exit_code=2):

- 2026-12-04T21:32:50Z: `manage-findings qgate query`, not a registered verb (declared: add, clear, list, resolve,
  resolve-by-rule, resolve-evidenced).
- 2026-12-06T16:20:41Z and 17:13:58Z (verification-feedback and ci-verify triage): `manage-findings query`, not a
  registered verb (declared: add, assessment, field, get, ingest, list, promote, qgate, resolve, stamp-fix-commit,
  stamp-pr). The same invented verb recurred twice in one day.
- 2026-12-06T18:29:29Z (after automatic-review): `manage-findings list --format`, not a declared flag.

## Candidate rule

Use `list` (with `--type`, `--resolution`, `--file-pattern`) to query findings; there is no `query` verb at the top
level or under `qgate`, and `list` has no `--format`. The recurrence of `query` suggests a workflow body or standard
still says "query the findings" in a way that reads as a verb; worth checking the verification-feedback and ci-verify
triage workflows for that wording.

## Evidence

- Work log c3533b, ceaf40 (twice), 81bde1.
