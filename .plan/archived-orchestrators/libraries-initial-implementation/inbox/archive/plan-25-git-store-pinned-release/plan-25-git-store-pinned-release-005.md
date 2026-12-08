envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:43Z

component=plan-marshall:phase-2-refine
category=improvement
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=run_observation

# A behaviour decision frozen at refine was reversed at outline by the retry path

## What happened

At refine, plan-25 recorded the owner decision that a pinned release whose earlier release is incomplete is refused with
`CONFLICT`. At outline, reading `DocumentRelease` showed that a pinned retry could then never complete the earlier tag:
every retry would hit the same refusal, leaving the release permanently incomplete. The decision was reversed to complete
the missing tag on the pinned recovery path (`Release.branchMovedOn`).

## Rule

Before a decision about the behaviour of an operation is frozen (refine answers, owner decisions), trace what a retry of
that same operation does under the decided behaviour. A refusal that the retry hits again with no way out is a dead end,
not a safe default. Check the retry and recovery path against the code before the decision is recorded as settled.

## Evidence

- Plan: plan-25-git-store-pinned-release, refine answers q1-q4, outline deliverable on the pinned release; PR #90.
