envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:08:48Z

# Agents invented the verb `manage-findings qgate query` (2 rejections)

Source: work log of plan directory-leftovers, script-failure cluster `plan-marshall:manage-findings:manage-findings`, hash c3533b, failure_kind=argparse_rejection:

- 2026-12-13T15:27:22Z (phase-3-outline re-dispatch),
- 2026-12-13T20:04:12Z (phase-5-execute loop-back envelope).

Detail: "`query` is not a registered verb for `plan-marshall:manage-findings:manage-findings qgate`: ['add', 'clear', 'list', 'resolve', 'resolve-by-rule', 'resolve-evidenced']".

Defect pattern: verb paraphrase (query instead of list), the first recurrence signature in persona-plan-marshall-agent "Never invent script subcommands". It recurred in two different envelopes (outline and execute) of the same plan, so it is not a one-off; worth checking whether a phase-3-outline or phase-5-execute doc mentions "qgate query" in prose.

Component: plan-marshall:manage-findings (callers: phase-3-outline, phase-5-execute).
