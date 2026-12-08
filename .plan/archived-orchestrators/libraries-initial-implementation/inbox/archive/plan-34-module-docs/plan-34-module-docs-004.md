envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:43Z

component=git-core
category=bug
source=pr-comment finding 8dff84 (PR #109, coderabbit, resolved fixed)

# Usage guide stated every configuration error fails commit, but a reflog failure in a linked working tree returns OK

## What happened

`git-core/doc/usage.adoc` said an invalid configuration makes `commit` return `FAILED`. In a linked working tree the
commit is already stored when `core.logAllRefUpdates` is read; the reflog step (`writeLinkedReflogs`,
`appendLinkedReflogs` in `JGitWorktreeOperations`) logs `REFLOG_NOT_WRITTEN` and `commit` returns `OK`.

## Fix applied in the run

The guide names this exception to the `FAILED` rule. A follow-up finding (c2fec1) added that the warning carries only the
commit id, and listed the three causes the tests cover.

## Rule

A general outcome rule in a guide ("X returns FAILED") must be checked against every step that runs after the point of
no return; steps that only log after the commit is stored are exceptions to state explicitly.
