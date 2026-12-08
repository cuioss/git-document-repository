envelope_version=1
sender_type=plan
sender_id=plan-35-exception-handling
epic=libraries-initial-implementation
kind=landing
created=2026-12-08T09:24:18Z

## What landed

plan-35-exception-handling shipped as #118 (merged via merge queue as d3d2fff): every broad catch of the six modules replaced by specific exceptions, results and documented propagation.

```landing-facts
schema=landing-facts/1
plan_id=plan-35-exception-handling
epic=libraries-initial-implementation
pr=#118
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=80308989
total_wall_seconds=87992.0
harness=claude
model=claude-sonnet-5-5
effort=low
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:done,archive-plan:pending
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.functional-review.deliverables_met=6
step.functional-review.deliverables_met_with_residuals=0
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=4
step.code-review.rules_cited=4
step.branch-cleanup.merge_mechanism=merge_queue
step.branch-cleanup.merge_state=merged
step.branch-cleanup.cleanup_owed=false
step.sonar-roundtrip.count_status=confirmed
step.sonar-roundtrip.new_code_issue_count=0
step.record-metrics.any_phase_missing_end_time=false
step.create-pr.pr_number=118
```

## Residue

- Producer gap: no lifecycle finalize step records `unresolved_review_threads`, `review_body_findings_total` or `review_body_findings_handled`, and `sonar-roundtrip` counted new-code issues (0, confirmed) without the security hotspots. So the four keys are `unknown` and the landing is INCOMPLETE at them by design.
- `archive-plan` had not run when this landing was written, so it is listed as `pending`.
- `automatic-review` recorded "1 comment found - 1 reviewed, 1 refused-structural".
- Review loops: code-review fired 12 times and functional-review 15 times. Both closed on operator override heads (ef530fe, and 8f11857 for functional-review). Loop-back budgets spent: code-review 3, functional-review 2, wait-region unified triage 3.
- Advisories listed in the PR and not fixed (operator decision c634ce):
  - TransitionSave, DraftStaging and design wording say a listener throws only after the push.
  - verifyAnchors holds all proofs in memory.
  - The GDR-STORE-10 bullet lacks "must".
  - git-directory design.adoc lines 479-481 name a `finally`.
  - The I/O path of rollBackBeforeUnexpected is untested.
  - ClassCastException is not tested via SignatureVerification.
  - The CertificateParsingException path is untested.
- Lessons 2026-12-08-09-001..005 (lessons-capture) and 2026-12-08-09-006 (plan-retrospective) are recorded.
