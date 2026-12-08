envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:53Z

component=git-store
category=bug
source=pr-comment finding c940d5 (PR #109, coderabbit, resolved fixed)

# Usage guide treated branchMovedOn false as proof the pinned save was released, wrong for numbered entries

## What happened

For a numbered entry `movedOn` compares entry bytes. A later save that restores the bytes of the earlier release makes a
pinned release complete the earlier tag with `branchMovedOn` false, although the pinned commit is neither merged nor
tagged. The guide described only the `true` case.

## Fix applied in the run

The guide states this limit and the comparison to make (later refined by f8db8e and d558ae).

## Rule

A boolean flag on a result is documented by what it does NOT prove as well as what it does; for `Release.branchMovedOn`
check both the document path (ancestry) and the numbered-entry path (bytes) in `DocumentRelease`.
