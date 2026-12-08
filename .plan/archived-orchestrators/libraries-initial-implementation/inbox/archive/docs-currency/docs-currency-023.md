envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=landing
created=2026-12-06T20:48:49Z

## What landed

docs-currency shipped as #111 (merged, squash 703fac7 through the merge queue).

```landing-facts
schema=landing-facts/1
plan_id=docs-currency
epic=libraries-initial-implementation
pr=#111
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=40380705
total_wall_seconds=183047
harness=claude
model=claude-sonnet-5-5
effort=high
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:done,archive-plan:pending
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.code-review.blocking_count=0
step.code-review.advisory_count=5
step.code-review.rules_cited=4
```

## Residue

- The three review-gate keys and `sonar_open_new_issues` are `unknown` because this lifecycle run has no `review-gate` or `sonar-gate` step; they are gaps, not zeros. What the run did observe: every review thread of the three bots was answered and resolved before the merge; the Sonar round trip at the merge head read 0 new-code issues (count_status confirmed).
- Functional review ended on an operator close (three findings accepted, operator extension of scope to three guides added by plan-34-module-docs), so no functional verdict counts are carried.
- Five advisory code-review items were left as follow-ups, with four further Minor CodeRabbit items of the fourth review round (draft retention of a refused bind, who runs draft expiry, draft-retention claim limited to saves that created a draft): all listed in the PR description under "Left for the owner" and in candidate-lesson messages docs-currency-022.
- The open-defect NOTEs in doc/requirements/general.adoc and git-store.adoc say the defect is tracked as a follow-up plan, but the epic record holds it as an open item with no staged plan.
