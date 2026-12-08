envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:27Z

# Candidate lesson: argparse rejections on plan-marshall:manage-findings:manage-findings (invented verb `query`, missing --phase on qgate list)

Source: script-failure cluster, notation plan-marshall:manage-findings:manage-findings, work log [ERROR] lines ceaf40 (2026-12-01T14:52:57Z, phase 6-finalize ci-verify) and 771256 (2026-12-01T18:22:55Z, lessons-capture).

## Observation

1. ci-verify called a verb `query`, which is not registered (registered: add, assessment, field, get, ingest, list, promote, qgate, resolve, stamp-fix-commit, stamp-pr).
2. lessons-capture called `qgate list --plan-id ...` without `--phase`, which `qgate list` requires; reading the Q-Gate findings across all phases needs one call per phase (2-refine, 3-outline, 4-plan, 5-execute, 6-finalize).

Both exited 2 with failure_kind=argparse_rejection; the second was this lessons-capture step itself.

## Candidate rule

Use `list` (with `--type` / `--resolution`) for plan findings; there is no `query` verb. `qgate list` is per phase: pass `--phase`, and loop over the phases when the whole plan is wanted. The lessons-capture workflow names the Q-Gate population "across phases" without stating that the read is per phase, which invites the omission.
