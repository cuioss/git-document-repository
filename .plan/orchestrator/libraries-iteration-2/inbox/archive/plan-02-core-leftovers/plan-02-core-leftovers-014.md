envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=landing
created=2026-12-09T20:06:37Z

## What landed

plan-02-core-leftovers shipped as #137 (merged), merge commit 2f8207524b8106b493a70dd189f222c3035f0499.

```landing-facts
schema=landing-facts/1
plan_id=plan-02-core-leftovers
epic=libraries-iteration-2
pr=#137
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=30414099
total_wall_seconds=23554.0
harness=claude
model=claude-sonnet-5-5
effort=medium
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.code-review.blocking_count=0
step.code-review.advisory_count=11
step.code-review.rules_cited=5
step.sonar-roundtrip.new_code_issue_count=0
step.branch-cleanup.merge_mechanism=merge_queue
```

## Residue

- The functional review closed as an operator override (2 findings accepted), not as a clean close.
- 11 advisory code-review points stayed open. Among them: no test reaches the new FAILED-lookup branches in `JGitRepositoryOperations.push`, `resolveRevision` and `JGitWorktreeOperations.worktreeAdd`; `git-core/doc/usage.adoc` omits two `LEASE_REFUSED` limits.
- A reviewer said `doc/requirements/general.adoc` and the git-store design still describe a permanent push refusal as `REJECTED`, against the newly accepted limit. Not checked after the merge.
- The merge took two extra passes: one loop-back for an edited review-bot summary comment, and one refused enqueue because the simplify step had run on an older commit (re-run, no change).
- `sonar_open_new_issues` is `unknown` by the contract (hotspots were not read); the sonar step itself recorded 0 new-code issues, confirmed.
