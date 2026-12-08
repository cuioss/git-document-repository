envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=landing
created=2026-12-01T06:49:06Z

## What landed

plan-29-forms-hardening-2 shipped as #92 (merged, squash via the merge queue, commit 100cbdecf01be1403be72fe06a550829782c8cb7).

```landing-facts
schema=landing-facts/1
plan_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
pr=#92
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=28767136
total_wall_seconds=48507.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=0
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.functional-review.deliverables_met=4
step.functional-review.deliverables_met_with_residuals=0
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=13
step.code-review.rules_cited=8
```

## Residue

- The `create-pr` step record still says `#91`. PR #91 was closed and replaced by #92 (to re-request the CodeRabbit review after a rate-limit wait), so the `pr` fact above names #92, the PR that merged.
- Open defect reported, not fixed (needs an owner decision): L3-10, `SchemaValidator.validate` overflows the stack at data depth 128 under a chain of 127 in-place schema references (inside `dev.harrel:json-schema` 1.9.1); `NestingDepthTest.validateDepthTimesChainOverflows` pins it. Options: bound depth x chain at parse, validate on a larger stack, or change the library.
- Blocker for `git-store`: `DocumentRelease` should record the released source commit (a trailer of the release commit or in the release tag), because the release commit of a numbered entry has a single parent and commit ancestry cannot decide completeness. GDR-FORMS-5 states the remaining limit until then.
- The landed squash commit message carries CodeRabbit's auto-generated summary (the merge queue offers no per-merge message override). The PR body also still names an architecture-descriptor commit that was dropped before merge and quotes 2584 tests where the final run had 2623.
- `review_body_findings_total` / `review_body_findings_handled` are `unknown`: no finalize step records them. Effort was never stamped (`unknown`).
- Token total is a floor: the 6-finalize accumulator over-counts by about 11k tokens (a placeholder figure for one dispatch was accumulated before its real usage arrived; the dispatch-boundary rows carry the real figures).
