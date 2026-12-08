envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:18Z

## Candidate: `get-deliverable --number` rejected, flag is `--deliverable-number`

**Signal:** script-failure cluster `plan-marshall:manage-solution-outline:manage-solution-outline` (argparse_rejection twice, work log 2026-11-30T08:40:01Z and 09:54:46Z, both at a phase-5 execute entry).

**What happened:** Two separate phase-5 dispatches called `manage-solution-outline get-deliverable --number N`. The declared flags are `--plan-id` and `--deliverable-number`. The same mistake recurred in a fresh dispatch an hour later, so it is not a one-off slip: something in the phase-5 or execute-task prose likely suggests `--number`.

**Possible rule:** the flag is `--deliverable-number`; check where the execute-entry workflow names the call and align its wording with the canonical invocation block of manage-solution-outline.

**Classification:** left to the orchestrator (tooling; the recurrence across two dispatches is the interesting part).
