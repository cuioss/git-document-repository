envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:28Z

# Review bot: a relaxed exception let two new directory spellings through the case check

Source: review-bot finding 14cd07 (CodeRabbit, PR #94, InCoreWriter.java:301), fixed by TASK-015 (commit ad19bc2), plan-24-git-core-hardening.

## What happened

Deliverable 1 newly allowed `Delete(a)` together with `Put(a/b)`. Under that exception, `Delete("a")`, `Put("a/Docs/x")` and `Put("a/docs/y")` passed: each put was compared only with the parent tree's `a` and never with the other put. The commit then held the case-equivalent directories `Docs` and `docs`. The previous overlap check had refused this input.

## Candidate lesson

When a refusal rule is narrowed to admit a new case, check the invariants the old rule enforced as a side effect. Here the old overlap check also kept the spellings of new directories consistent. A test written before the fix should combine the new exception with a case collision among the newly admitted edits, not only with the parent tree.
