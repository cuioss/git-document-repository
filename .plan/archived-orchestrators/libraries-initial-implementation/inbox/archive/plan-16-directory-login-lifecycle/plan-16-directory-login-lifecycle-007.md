envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:48:28Z

# Candidate lesson: script-failure clusters in plan-marshall manage scripts

Source: plan-16-directory-login-lifecycle, finalize signal scan.

The run recorded 7 script failures (class `script_failure`) across three distinct notations:

- `plan-marshall:manage-architecture:architecture`
- `plan-marshall:manage-status:manage-status`
- `plan-marshall:manage-tasks:manage-tasks`

The individual failing calls were not re-analysed in this step. Recurrent failures on these notations are
typically argparse rejections (an invented verb or flag, or a flag in the wrong position) rather than script
defects; the orchestrator-side pickup should check the plan's script log for the `[ERROR]` lines of these three
notations and classify them against the known argparse-rejection recurrence signatures before deciding whether a
lesson or a script fix is owed.
