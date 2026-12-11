envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:05Z

component=doc-requirements
category=bug
source=qgate 6-finalize 445afe (code-review, doc/requirements/git-messaging-inbox.adoc:89)

# A new storage layout must be checked against existing repository maintenance rules

## What happened

The inbox design keeps one branch per recipient in the persons repository. The code review found that this does not
fit the single-root-commit rotation already defined for the persons repository. The design was written without
checking the rotation rule of the repository it lands in.

## Rule

When a design adds branches or paths to an existing repository, check it against that repository's existing
lifecycle rules (rotation, erasure, retention, signing) and state how each applies.
