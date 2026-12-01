envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:22Z

# Review bot: documented lost-race wording lists could drift from LOST_RACE_MESSAGES

Source: review-bot finding bbeaec (CodeRabbit, PR #94, doc/specification/git-core.adoc:575), fixed by TASK-014 (commit 72e0d41, LostRaceSpecificationTest), plan-24-git-core-hardening.

## What happened

Four documents repeat the six lost-race push messages of `JGitRepositoryOperations.LOST_RACE_MESSAGES` as literal text: git-core.adoc, general.adoc, git-store.adoc and pm-mcp-core.adoc. No test compared them with the Java set. The plan's own reviews did not catch this. The review bot did.

## Candidate lesson

When a specification repeats a code constant verbatim (a message list, a limit, an id set) in more than one document, add a specification test in the same deliverable that reads each document and compares it with the constant. This repository already uses the pattern (GitOutcomeSpecificationTest, now LostRaceSpecificationTest). The outline should ask for it whenever a deliverable adds or changes such a list.
