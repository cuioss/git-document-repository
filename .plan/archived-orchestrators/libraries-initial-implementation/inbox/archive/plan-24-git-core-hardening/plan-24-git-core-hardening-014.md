envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:01Z

# Q-Gate: worktree commit staged the index before an unresolvable-path failure

Source: Q-Gate code-review finding b4445b (6-finalize, error, fixed and closed at acc7955), plan-24-git-core-hardening.

## Record

GDR-CORE-12 promises that a commit that fails on an unresolvable linked root changes nothing. But `JGitWorktreeOperations.commit` staged the index (lines 792-793) before `unstageLinkedRoots` threw at `canonical()` (line 850). A symbolic-link loop in a registered linked-tree path left the index staged, and commit returned FAILED.

## Candidate lesson

When a plan adds a new failure point (here: an unresolvable path segment now throws) to an operation that promises "a failure changes nothing", check every side effect that runs before the new failure point. Move the resolution ahead of the first mutation, and add a test that asserts the state is unchanged (index, references, files) after the new failure.
