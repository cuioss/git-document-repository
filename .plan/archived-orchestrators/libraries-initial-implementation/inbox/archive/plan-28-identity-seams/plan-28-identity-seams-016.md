envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:58Z

## Candidate: a whole-tree verify was moved to the background by the harness

**Signal:** work log 2026-11-30T10:54:34Z, `[ATTEMPT] (plan-marshall:execute-task) TASK-009 verification: whole-tree verify -Ppre-commit (harness moved it to background after 180s)`.

**What happened:** During the review-fix loop-back, the TASK-9 verification ran `verify -Ppre-commit` over the whole tree with a Bash timeout below the build's run time (about three minutes on this repository). The harness moved the call to the background after 180 s, so the dispatch lost the synchronous return path for a result it needed. The run recovered (the final sweep at 10:57:03Z was green, 2508 tests), but a backgrounded result-bearing build inside a leaf is exactly what the execution rules forbid.

**Possible rule:** every build call in this repository passes `timeout: 600000` (CLAUDE.md, Build Commands) or the architecture-resolved `bash_timeout_seconds * 1000`, never the harness default. A whole-tree `verify -Ppre-commit` here takes three to four minutes, well past the two-minute default.

**Classification:** left to the orchestrator (execution discipline; may reinforce an existing lesson on Bash timeouts).
