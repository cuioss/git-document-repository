envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:45Z

# CI builds on Java 27 while the repository documents 21 and 25; a JDK difference failed new tests there only

Source: dispatcher observation (4); ci-verify loop-back and TASK-013 ("accept FileSystemLoopException for a symbolic-link loop on JDK 27 (CI build (27))"), plan-24-git-core-hardening.

## What happened

New worktree tests expected a specific exception for a symbolic-link loop. On the JDK 27 CI build, the JDK reported the loop as `FileSystemLoopException`, and two new tests failed there only. The local build and the documented Java versions (AGENTS.md: "CI builds on Java 21 and 25") passed. The ci-verify step looped back to execute for TASK-013, which cost one more finalize cycle.

## Candidate lesson

The CI matrix runs on a newer JDK than the repository documents. Either update AGENTS.md to name the real CI matrix (21, 25, 27), or have the plan verify on the newest CI JDK before push. Tests that assert a JDK exception type for file-system edge cases (symlink loops, access denial) should accept the documented family of exceptions, not one class, unless the specification pins the class.
