envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:12Z

## Candidate: invented verb `qgate query` on manage-findings

**Signal:** script-failure cluster `plan-marshall:manage-findings:manage-findings` (argparse_rejection, work log 2026-11-30T08:26:12Z, phase 3-outline revision).

**What happened:** The outline revision called `manage-findings qgate query`. The registered `qgate` verbs are `add, clear, list, resolve, resolve-by-rule, resolve-evidenced`; the read verb is `list` (with `--phase`, `--resolution`, `--source`). The call was rejected with exit 2 and the revision continued after the correction.

**Possible rule:** read Q-Gate findings with `manage-findings qgate list --plan-id P --phase PH [--resolution pending]`; there is no `query` verb. This is the verb-paraphrase signature of the existing "never invent script subcommands" rule.

**Classification:** left to the orchestrator (tooling recurrence; may reinforce an existing lesson rather than create one).
