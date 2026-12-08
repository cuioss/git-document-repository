envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:19Z

# Candidate lesson: argparse rejections on plan-marshall:manage-architecture:architecture search (--plan-id position, --module not declared)

Source: script-failure cluster, notation plan-marshall:manage-architecture:architecture, work log [ERROR] lines 33eeb1 and 4e413b (2026-12-01T13:02:50Z and 13:02:52Z, phase 5-execute, during TASK-013).

## Observation

Two consecutive calls exited 2 with failure_kind=argparse_rejection:

1. `architecture.py --plan-id plan-27-forms-stages search --content --pattern 'deleteDraft|discardDraft|removeDraft'` - `--plan-id` placed before the verb.
2. A `search` call with `--module`, which `search` does not declare (declared: category, content, ignore-case, literal, pattern, plan-id, pre, pre-ref, project-dir); `--module` exists only on sibling verbs such as `commands` and `derived-module`.

## Candidate rule

For `architecture search`, pass `--plan-id` after the verb and do not try to narrow by `--module`; narrow with the pattern or use `architecture files --module X` first. Recurrence signatures: router-scoped vs verb-scoped `--plan-id`, and a flag borrowed from a sibling verb.
