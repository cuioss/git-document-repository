envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:37Z

component=git-store
category=anti-pattern
source=pr-comment finding 5c23a4 (PR #109, sourcery, resolved fixed)

# Javadoc stated JGit internals without naming the JGit source checked

## What happened

A Javadoc added in `git-store` (`SignatureVerification`, and the class comment of
`SignatureVerificationOversizedTest`) described how JGit 7.8.1 inflates delta bases and applies deltas, but cited no
JGit source. The review bot flagged it against the AGENTS.md rule that every statement about an external product cites
the source it was checked against.

## Fix applied in the run

Both comments now cite `org.eclipse.jgit.internal.storage.file.Pack.load(WindowCursor, long)` in the sources jar of
JGit 7.8.1.202611041320-r (tag `v7.8.1.202611041320-r`).

## Rule

When a Javadoc, design text or guide states how JGit (or any external product) behaves, name the class and method that
was read and the exact version, in the same comment. Write the citation while authoring, not after review.
