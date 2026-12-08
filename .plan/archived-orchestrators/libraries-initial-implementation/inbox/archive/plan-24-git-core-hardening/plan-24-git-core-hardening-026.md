envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=landing
created=2026-12-01T09:24:14Z

## What landed

plan-24-git-core-hardening shipped as #94 (merged).

```landing-facts
schema=landing-facts/1
plan_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
pr=#94
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=36681195
total_wall_seconds=98775.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.code-review.blocking_count=0
step.code-review.advisory_count=10
step.code-review.rules_cited=7
```

## Residue

- The functional review was closed by an operator override at the final head (`may_close: operator_override`, 0 findings accepted): the operator accepted the `HermeticGitConfigurationExtension` pre-construct callback, which no deliverable declared, so the review graded it as an unrequested behaviour change.
- `effort` carries no stamp for this plan (the start-time stamp recorded none), so it is `unknown`. The three review-thread counts are not recorded as step facts by any lifecycle step; they are `unknown`, not zero. At the end of the run every CodeRabbit comment had a reply, and CodeRabbit had a finished review on record that was not renewed at the final head (account quota).
- `sonar_open_new_issues=0` was read at the final head `76f648a`: quality gate OK, 0 new-code issues, 0 hotspots.
- The accumulator behind `total_tokens` is a floor for the finalize phase: only seven subagent dispatches were accumulated, while the finalize phase re-fired head-dependent steps many times (simplify 10 firings, functional-review 9, code-review 7).
- 25 `candidate-lesson` messages (001 to 025) were written to this epic's inbox by `lessons-capture` and `plan-retrospective`.
