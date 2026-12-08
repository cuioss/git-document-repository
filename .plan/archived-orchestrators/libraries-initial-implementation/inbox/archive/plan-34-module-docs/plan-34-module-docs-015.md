envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:59Z

component=git-store
category=bug
source=pr-comment finding 48b279 (PR #109, coderabbit, resolved fixed)

# Usage guide promised that retrying repairs every incomplete release

## What happened

`git-store/doc/usage.adoc` said an incomplete release is repaired by releasing again. That holds only when the tag push
failed (`ReleaseTest.Pushes#incompleteThenRepeatCreatesOnlyTheTag`). When another writer created the version tag at a
different commit, the retry fetches that tag and selects the next version; the store never moves a remote tag.

## Fix applied in the run

`usage.adoc` and `design.adoc` scope the repair to a failed tag push and leave a conflicting remote tag to the operator
of the remote.

## Rule

Same family as eedb49, c940d5, f8db8e, d558ae: each release-recovery statement must be backed by a named test of
exactly that sequence; where no test covers the sequence, the claim is not made.
