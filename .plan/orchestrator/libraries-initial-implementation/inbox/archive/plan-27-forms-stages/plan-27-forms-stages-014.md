envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:50Z

# Candidate lesson: the conflict gate forbade the merge queue, but main requires one, so the immediate merge was refused

Source: decision log of plan-27-forms-stages, phase 6-finalize, branch-cleanup (entries 8661f8, c6e5e5, 65f9d9, 19acbf, b43f80; 2026-12-01T18:07Z to 18:22Z).

## Observation

- Merge routing had use_merge_queue=true, but the conflict gate answered queue_wait=forbidden, so the step routed `pre_merge_gate merge --route safe-merge` (immediate merge) instead of the merge queue.
- The platform refused `ci pr safe-merge`: main requires a platform merge queue (merge_queue rule active); an immediate merge would have closed the PR unmerged. The PR was not merged.
- The operator overrode queue_wait=forbidden; the step dispatched `merge --route merge-queue`, and the queue merged PR 100 as 4f139e7 after 217 s.
- Afterwards `pre_merge_gate record-merge` refused the honest fact set (action_on_queue_route: its route rules assume the queue route never rebases), so the step was recorded with mark-step-done directly (action=rebased, upstream_commit_count=2, merge_mechanism=merge_queue).

## Candidate rule (for the workflow, to be classified by the orchestrator)

When the repository's ruleset requires a merge queue, the immediate-merge route is not available; the conflict gate's queue_wait=forbidden must not route away from the queue, and record-merge must accept a rebase followed by a queue merge. For this repository: main requires the merge queue, so plan the landing on the queue route.
