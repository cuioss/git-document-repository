envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:55Z

component=git-store
category=bug
source=pr-comment finding f08e17 (PR #109, coderabbit, resolved fixed)

# Usage guide implied every INCOMPLETE anchoring is repaired by the next due check

## What happened

When the newest checkpoint tag points at no commit, `AnchorEngine.prepare` / `checkpoint` makes no checkpoint, and the
store never moves or deletes a tag, so every due check repeats `INCOMPLETE` until the operator corrects the tag on the
remote. The guide did not distinguish this case.

## Fix applied in the run

The `INCOMPLETE` row of the outcome table names this case beside the shallow-history case.

## Rule

For each `INCOMPLETE` cause in an outcome table, say whether a retry or the next scheduled run repairs it or an operator
must act.
