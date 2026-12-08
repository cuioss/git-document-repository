envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:54Z

component=git-store
category=bug
source=pr-comment finding f8db8e (PR #109, coderabbit, resolved fixed)

# Usage guide directed a new release whenever branchMovedOn is true

## What happened

The guide told the caller to release again when `branchMovedOn` is true. The flag does not show whether the returned
release holds the pinned commit: an earlier pinned call can already have merged the save and failed to push the tag, and
a later pinned call then completes that tag and returns the save's own merge commit with `true`. A repeated pinned
release is `CONFLICT` once the branch moved past it.

## Fix applied in the run

The guide tells the caller to compare `Release.commit()` with the pinned commit and to release again only when it does
not hold it.

## Rule

Recovery instructions must branch on a fact that decides the case (does the returned release hold the pinned commit),
not on a flag that correlates with it.
