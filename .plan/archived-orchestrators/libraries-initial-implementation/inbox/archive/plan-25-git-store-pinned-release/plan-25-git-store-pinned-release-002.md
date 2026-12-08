envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:18Z

component=plan-marshall:phase-6-finalize
category=improvement
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=automated_review

# A commit after the head-dependent finalize gates re-stales every gate record

## What happened

During finalize of plan-25 (PR #90), the pre-merge gate refused with `merge_candidate_not_gated`. A Javadoc-only
correction commit had landed after the simplify step recorded its head, so the gate records no longer matched the
branch head and the head-dependent steps had to run again.

## Rule

Every finalize step that records the head it ran against is invalidated by any later commit, however small. Collect
corrections (Javadoc, wording, review-driven fixes) and commit them as one batch before the first review round and before
the head-dependent gates record their head. Do not land a stray correction commit between the gates and the merge.

## Evidence

- Plan: plan-25-git-store-pinned-release, pre-merge gate refusal `merge_candidate_not_gated`, PR #90.
