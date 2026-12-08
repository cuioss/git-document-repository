envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:35Z

# Review bot: new symlink-loop tests bypassed the assumption-based symbolicLink helper

Source: review-bot finding 4f99cd (CodeRabbit, PR #94, JGitWorktreeOperationsTest.java:1146), fixed in commit 4897c6b, plan-24-git-core-hardening.

## What happened

Two new loop tests called `Files.createSymbolicLink` directly. The test class already has a `symbolicLink` helper whose documented purpose is to turn an unsupported or denied symlink creation into an assumption abort. On a host where links cannot be created, the new tests would fail instead of being skipped.

## Candidate lesson

New symlink-dependent tests in `git-core` must create links through the existing `symbolicLink` helper, never through `Files.createSymbolicLink`. A recipe or review rule could flag a direct `Files.createSymbolicLink` in test sources of this repository.
