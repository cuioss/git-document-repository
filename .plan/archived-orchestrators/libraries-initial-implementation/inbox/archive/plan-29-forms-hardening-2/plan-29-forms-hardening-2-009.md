envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:07Z

# Candidate lesson: argparse rejections of manage-architecture search

Source: script-failure cluster `plan-marshall:manage-architecture:architecture` (work log, 2 script_failure lines, exit_code=2, failure_kind=argparse_rejection).

Observed calls:

1. 2026-11-30T17:29:29Z (phase-3-outline): `architecture search` called with `--path`. Logged detail: `--path` is not declared for `search` (declared: category, content, ignore-case, literal, pattern, plan-id, pre, pre-ref, project-dir); `--path` exists only on the sibling verb `which-module`.
2. 2026-11-30T21:29:48Z (finalize code-review): logged command `architecture.py --plan-id plan-29-forms-hardening-2 search --content --pattern '99999999999|beyond int|NumberFormat'`. The log records only the command line, not the rejected token; the `--plan-id` was placed before the verb.

Possible rule: quote `search` flags from its canonical block; `--path` belongs to `which-module`, and the flag position for `--plan-id` must follow the script's own parser.
