envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:56Z

component=plan-marshall:manage-status
category=bug
source=script-failure
source_plan=plan-30-docs-restructure
notation=plan-marshall:manage-status:manage-status
failure_kind=script_internal_failure
occurrences=2

# Script failure cluster: phase transition refused for commits without a kind=change ledger row

## Record

Two [ERROR] script_failure lines from manage-status (exit 1):
- 2026-12-03T08:33:22Z: 1 of 14 worktree-branch commits (15b6ba8) carried no kind=change ledger row. The phase-5-execute line "Execute phase complete" was emitted before the refusal was read; the following line records "Transition 5-execute refused: error=execute_commits_unrecorded, signature=bookkeeping_gap".
- 2026-12-03T20:27:33Z: 3 of 29 worktree-branch commits (first named 5f3b650) carried no kind=change ledger row, after the review-fix tasks 16 to 20.

Earlier, at 2026-12-03T08:03:33Z, a ledger row with a nonexistent SHA (72bba1a) and empty changed_paths had been appended in error for TASK-13 and superseded by the row for 0943e57 (append-only ledger).

## Note

Raw record, transmitted unclassified. A completion line logged before the transition result was read, and commits made without their ledger rows.
