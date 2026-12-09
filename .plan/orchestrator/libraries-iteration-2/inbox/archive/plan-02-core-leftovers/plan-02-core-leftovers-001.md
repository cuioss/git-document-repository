envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T19:59:17Z

component=git-core
category=bug
source=pr-comment e3468a (PR #137, sourcery-ai, resolution fixed, fix commit e1abcce, TASK-9)

# Rollback through try-with-resources hides a later non-I/O cleanup failure behind an earlier I/O failure

## Observation

`JGitWorktreeOperations` rolled back a working-tree addition through try-with-resources. When an earlier rollback
step failed with an `IOException` and a later step threw a non-I/O unchecked exception, the later exception was
attached as suppressed to the I/O exception. `rollBackAfterExpected` and `rollBackBeforeUnexpected` caught the
primary I/O exception and never looked at its suppressed exceptions, so the unexpected cleanup failure was lost.

The review bot caught it after the plan's own code review passed; it was fixed in-run by a loop-back task (TASK-9)
that logs a suppressed non-I/O rollback failure through a new warning record.

## Rule

When a multi-step cleanup or rollback catches the primary failure by its specific type, inspect
`getSuppressed()` of that exception as well: a suppressed failure of a different, unexpected type must be propagated
or explicitly reported, never dropped with the caught primary.

## Where it applies

Any rollback chain in git-core (and the store write paths) that collects step failures with try-with-resources or
`addSuppressed` and then catches the primary by type, under the owner's no-broad-catch rule.
