envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:39:16Z

## Candidate lesson: the merge-queue squash message cannot be set per PR, so the prescribed commit shape is not reachable

**Defect.** PR 95 of plan-15-directory-catalogs-persons landed through the platform merge queue as 3c953fb. The merge-queue enqueue (`ci pr merge-queue`) takes no message, and the `ci repo` surface has no verb for the repository merge-commit-message default (its verbs are merge-queue probe and enable, label and file). The landed commit therefore carries the platform default squash message built from the PR title and the PR description, not the prescribed title + summary + single-trailer shape (decision log 9490e3, 12:26:19Z). The run did not change the repository-wide setting without the operator, and it recorded the limitation in the PR after the merge, because a comment before the merge would have re-triggered the bot summary edit (see the separate barrier candidate).

**Corrective action.** Until a verb exists, make the PR title and the PR description themselves carry the final commit shape (title as the commit subject, the summary and the trailer in the description with no bot-generated block), and apply them before the comment barrier. A real fix is a `ci repo` verb to read and set the squash commit-message default, or a message argument on `ci pr merge-queue`; both are tooling gaps in `tools-integration-ci`.

**Evidence.** Decision log of plan-15-directory-catalogs-persons: entries 9490e3 (squash-message composition), b2301e (merge routing, merge queue active on main with SQUASH), 97060e (landed as 3c953fb after 182s).
