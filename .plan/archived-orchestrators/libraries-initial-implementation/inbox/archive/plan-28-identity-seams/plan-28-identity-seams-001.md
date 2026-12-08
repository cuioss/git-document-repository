envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:05Z

## Candidate: a plugin install update during execute breaks the worktree executor

**Signal:** script-failure cluster `plan-marshall:build-maven:maven` (3 x `script_internal_failure`, work log 2026-11-30T09:38:57Z..09:39:06Z).

**What happened:** The plan-marshall install updated to 0.1.2210 while phase 5 was running. The next `verify -Ppre-commit` for TASK-6 failed three times with
`ModuleNotFoundError: No module named '_build_check_warnings'` (maven.py line 20). The executor in the worktree was generated against the previous install, so its module paths no longer matched the new cache. The task handed the quality gate back to the orchestrator; the orchestrator recovered with `generate_executor recover`, after which the build ran green.

**Cost:** three failed gate attempts and a verification hand-back on a task whose code was already green (`verify -pl git-forms -am`, 2342 tests).

**Possible rule:** when a script fails with `ModuleNotFoundError` on a plan-marshall module and the installed version differs from the version the executor was generated for, regenerate the executor (`generate_executor recover`) before retrying; do not retry the same call. A version-drift check at phase entry (installed version vs executor version) would catch this before the first failure.

**Classification:** left to the orchestrator (likely a plan-marshall tooling lesson, not a project lesson).
