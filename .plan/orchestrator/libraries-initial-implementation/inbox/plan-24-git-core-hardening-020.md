envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:46Z

# Q-Gate (plan): a compatibility test that pins the old rule was missing from the deliverable

Source: Q-Gate plan finding f94670 (4-plan, deliverable 2, error, taken into account), plan-24-git-core-hardening.

## Record

Deliverable 2 narrowed the release-path branch-name rule. `git-core/src/test/java/de/cuioss/git/document/core/worktrees/GitWorktreeListCompatibilityTest.java` (`branchNameGuardAgreesWithGit`) asserts REFUSED_BY_POLICY from `releaseBranchReservation` for the guarded names, through `JGitWorktreeOperationsTest.guardedBranchNames()`. It was not in deliverable 2's affected files and would have turned the module tests red. A content search for `releaseBranchReservation` returned 8 files, and the outline had listed only one of the test files.

## Candidate lesson

When a deliverable changes a rule, the affected-files list must include every test that asserts the old rule. Find them by content-searching the changed method name and the outcome name across the test sources. Indirect users count: helpers such as `guardedBranchNames()` shared from another test class pull in callers that a search of the main class alone misses.
