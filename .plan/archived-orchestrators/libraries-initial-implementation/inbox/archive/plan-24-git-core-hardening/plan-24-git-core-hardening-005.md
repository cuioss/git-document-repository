envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:51Z

# git-workflow commit reports a misleading FETCH_FAILURE / exit 1 when nothing is staged

Source: dispatcher observation (5), plan-24-git-core-hardening. Tooling: plan-marshall:workflow-integration-git (git-workflow commit).

## What happened

`git-workflow commit` commits only changes that are already staged. When it was called with nothing staged, it did not report "nothing to commit". It returned `FETCH_FAILURE` with exit code 1. That pointed the caller at the network or the remote, not at the empty index.

## Candidate lesson

This is a tooling defect for the plan-marshall bundle, not for this repository. The commit verb should name the empty-index state (for example `nothing_staged`) or stage the declared paths itself. Until it does, callers have to stage explicitly before `git-workflow commit` and read `FETCH_FAILURE` after a commit as a possible empty index.
