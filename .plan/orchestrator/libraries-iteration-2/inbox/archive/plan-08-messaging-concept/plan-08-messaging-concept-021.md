envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:48Z

component=git-store
category=improvement
source=pr-comment 3037e3 (coderabbit, PR 148, doc/requirements/git-messaging.adoc:42, taken into account)

# PersonDirectory does not name the outcome for an unknown pseudonym

## What happened

GDR-MSG-3 requires UNKNOWN_RECIPIENT for an unknown pseudonym and that a directory failure keep its own outcome.
`PersonDirectory.entry` returns OK or any non-success and names no outcome for an unknown pseudonym (the default
provider answers NOT_FOUND). Changing the git-store contract was out of scope for a documentation-only change, so the
messaging concept records it as an open question.

## Owed follow-up

The plan that builds git-messaging must define in the `PersonDirectory` Javadoc and the git-store person-directory
requirement which outcome an unknown pseudonym gets, distinct from an unanswerable directory.
