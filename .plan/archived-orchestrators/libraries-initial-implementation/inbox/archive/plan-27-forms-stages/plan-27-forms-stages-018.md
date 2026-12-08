envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:29:55Z

# Candidate lesson: three argparse rejections not covered by messages 010 to 012 (orchestrator inbox detect, manage-findings list, manage-findings qgate query)

Source: plan-retrospective of plan-27-forms-stages (script-failure-analysis aspect: 9 failures, 6 unique), work log [ERROR] lines c3533b, 9e062f and dc3556.

## Observation

1. c3533b, 2026-12-01T10:41:34Z, right after the 3-outline q-gate-validation dispatch returned: `manage-findings qgate query`. `qgate` registers add, clear, list, resolve, resolve-by-rule, resolve-evidenced. This is the second invented `query` verb in the plan (message 011 records the top-level `query` from ci-verify), so it is a recurrence, not a one-off.
2. 9e062f, 2026-12-01T18:22:30Z, at the finalize step's orchestration-context resolution before the lessons-capture dispatch: `orchestrator inbox detect` without the required `--source-id`. The lessons-capture leaf reported it but did not send it because it was outside its three counted clusters.
3. dc3556, 2026-12-01T18:23:40Z, lessons-capture: a `manage-findings` call failed with `unrecognized arguments: git-forms/pom.xml git-forms/src...`, that is, several paths passed as separate words where the flag takes one value.

All three exited 2 with failure_kind=argparse_rejection and were retried.

## Candidate rule

`manage-findings` has no `query` verb at either level; read Q-Gate findings with `qgate list --phase P` and plan findings with `list`. `inbox detect` needs `--source-id`, read first with `manage-plan-documents request read --section source_id`. For a flag that takes several paths, check the script's canonical invocation for the value form instead of passing the paths as separate words (the exact form was not re-verified here). These are workflow-side recurrence signatures for the orchestrator to route to the plan-marshall owner.
