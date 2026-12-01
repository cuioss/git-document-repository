envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:19Z

# Candidate lesson: get-deliverable called with `--number`

Source: script-failure cluster `plan-marshall:manage-solution-outline:manage-solution-outline` (work log, 1 script_failure line at 2026-11-30T18:27:31Z, phase-5-execute envelope 2, exit_code=2, failure_kind=argparse_rejection).

Observed: `manage-solution-outline get-deliverable --number ...`. Logged detail: `--number` is not declared for `get-deliverable`; declared flags are deliverable-number, plan-id.

Correct form: `get-deliverable --plan-id {plan_id} --deliverable-number N`.

Possible rule: typed-ID flags carry their noun (`--deliverable-number`, `--task-number`, `--lesson-id`); a bare `--number` / `--id` is an invented alias.
