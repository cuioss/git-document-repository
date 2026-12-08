envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:46Z

component=git-directory
category=bug
source=pr-comment finding 9c6b2f (PR #109, coderabbit, resolved fixed)

# README attributed to commit.email a wider effect than it has

## What happened

The fix for finding b8e00f said "a commit carries an address only when `commit.email` is true". `CommitIdentities` gates
only the e-mail fields with `commit.email`; the name of the `TechnicalUser` reaches the committer unchanged, so an
address in that name is written whatever the setting.

## Fix applied in the run

The sentence now speaks of the e-mail fields and says the name is not gated.

## Rule

When a review fix introduces a new claim about a configuration switch, verify the switch's exact scope in the code that
reads it before pushing; a broad rewording to answer one finding produced the next one here.
