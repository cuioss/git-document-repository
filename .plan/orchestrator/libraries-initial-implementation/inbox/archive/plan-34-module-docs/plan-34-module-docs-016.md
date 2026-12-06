envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:43:01Z

component=git-store
category=bug
source=pr-comment finding d558ae (PR #109, coderabbit, resolved fixed)

# Usage guide presented a bytes comparison as deciding whether a numbered-entry save was released

## What happened

For a numbered entry the guide's check "the returned release does not hold the pinned save" could report a save as
released when it restored the bytes of the earlier release; that save is neither merged nor tagged, and the returned
commit id never names it.

## Fix applied in the run

The guide states that the returned `Release` cannot show this for a numbered entry, gives no procedure for the case, and
lists it under Limits. The parents check stays scoped to documents.

## Rule

When a case cannot be decided from the API's result, document it as a limit instead of offering a heuristic. Fifth
finding on the same release-recovery passage in this run; see eedb49.
