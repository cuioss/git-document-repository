envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=landing
created=2026-12-11T08:39:06Z

## What landed

plan-22-domain-terms shipped as #144, #145 and #146 (all merged). #143, the PR the steps record, was closed without merging.

```landing-facts
schema=landing-facts/1
plan_id=plan-22-domain-terms
epic=libraries-iteration-2
pr=#143
merge_state=merged
cleanup_owed=true
deliverables_total=4
deliverables_done=4
total_tokens=65637743
total_wall_seconds=63482
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.functional-review.deliverables_met=4
step.functional-review.deliverables_met_with_residuals=0
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=1
step.code-review.rules_cited=1
```

## Residue

- `pr=#143` is the recorded fact of `create-pr`; `merge_state=merged` refers to the work, which landed as
  #144 (032102b8), #145 (29a59d46) and #146 (f1f090e7) after the operator chose to split #143.
- The `ci-verify`, `functional-review`, `code-review` and `pre-push-quality-gate` records are bound to
  874add88, the head of #143. Review fixes made on the split PRs changed documents, Javadoc and wording on
  top of it.
- The last commit of #146 (c91dee84, documents only) has no CodeRabbit review (free review limit). CI was
  green and Sonar showed 0 open findings there.
- `verify -Ppre-commit` had no recorded run during the plan (finding 649a06 was closed by relabelling).
  It was run afterwards on merged `main` (f1f090e7): green, 3155 tests, no file rewritten.
- Worktrees and local plan branches are removed. Still owed: the remote branch
  `feature/plan-22-domain-terms` (874add88) of the closed #143, which the operator did not ask to delete.
