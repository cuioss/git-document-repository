envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T10:02:56Z

component=plan-marshall:manage-metrics
category=bug
source=retrospective
source_plan=plan-30-docs-restructure
source_phase=6-finalize

# Build time and part of the token spend went unmeasured

## Observation

- **Build time:** the change-ledger was read (16 rows) but holds no `kind=build` row for this plan. Meanwhile the plan log records 59 `build-maven` calls that own 73.7% of script time (13,965 s cumulative). The retrospective therefore reports build time as `unavailable`.
- **Tokens:** 1-init has no token figure, so the plan total is `n=5/6`.
- **Finalize boundary rows:** 7 of the 41 rows record 0 tokens, 0 tool uses and 0 ms, so the boundary sum is a floor.
- **5-execute:** the phase's own `total_tokens` (441,677) was replaced by the dispatch-boundary sum (2,258,060). The two measures differ by a factor of 5.

## Proposal

- Check why maven builds run through the build wrapper write no build row to the change-ledger in a worktree plan.
- Check why the finalize dispatcher forwards zero figures for some step returns.

## Why this is not a duplicate

None of the 78 records concerns metrics capture.
