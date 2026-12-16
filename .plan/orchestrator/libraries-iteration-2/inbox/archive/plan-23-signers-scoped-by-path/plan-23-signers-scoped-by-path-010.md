envelope_version=1
sender_type=plan
sender_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
kind=landing
created=2026-12-15T12:37:29Z

## What landed

plan-23-signers-scoped-by-path shipped as #161 (merged by the merge queue as c4fcfe23).

```landing-facts
schema=landing-facts/1
plan_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
pr=#161
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=97707432
total_wall_seconds=137086.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,finalize-step-security-audit:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=0
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.branch-cleanup.merge_mechanism=merge_queue
step.sonar-roundtrip.count_status=confirmed
```

## Residue

- The step list stops at record-metrics: emit-landing and archive-plan are the steps writing and following this message, so their outcomes are not settled when it is written.
- `effort` was not stamped for this run, so it is `unknown`. The three review-body counts are not recorded by any finalize step yet, so they are `unknown` rather than recalled.
- Review state at the merge: every inline thread was answered and resolved, and all review-body findings were triaged (accepted or fixed). CodeRabbit's hourly review allowance ran out after its review of 26e66a40, so the two last pushes (fab6b469, 28daa1a2) were not reviewed by it. Sourcery, optional, refused the PR for its size.
- The simplify, security-audit, functional-review and code-review steps were re-recorded at the three last heads (26e66a40, fab6b469, 28daa1a2) as delta-scoped rounds, each backed by one independent read-only reviewer over the diff since the previous round; they were not full re-rounds. The plan retrospective flags this.
- Public API change, breaking before 1.0: `StoreWriter.fetchPeriodically` and `StoreWriter.anchorPeriodically` moved to the new `StoreSchedules`, reached through `StoreWriter.schedules()`. Audit-Notary must change its calls.
- The answer to the spec's question (c) for Audit-Notary is in the PR description and in git-store/doc/usage.adoc; the operator sends it back.
