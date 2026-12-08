envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=landing
created=2026-12-02T12:53:03Z

## What landed

plan-16-directory-login-lifecycle shipped as #102 (merged by the platform merge queue as 2036ac3).

```landing-facts
schema=landing-facts/1
plan_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
pr=#102
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=61421340
total_wall_seconds=132075.0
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
step.functional-review.deliverables_met=5
step.functional-review.deliverables_met_with_residuals=2
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=24
step.code-review.rules_cited=21
```

## Residue

- Review cost: ten full review rounds and four operator-granted code-review rounds. Later rounds each found one narrow case in the hand-written YAML comment scan; the lasting fix was a conservative scan that refuses what it cannot classify. Decision log and the candidate-lesson messages -002 to -010 hold the detail.
- Known open advisories (24 code-review, 10 functional-review) are listed in the plan's decision log and in the PR #102 body: specification and LogMessages omissions, test gaps, the Catalogs/GitPersonDirectory refresh duplication, an empty signed commit on an unchanged re-save of an operator-extended entry, and a post-save stale mark that clears only when the store delivers a later commit.
- The per-write clone check (deliverable 5e) is deliberately not implemented; the gap was reported to the orchestrator inbox as message -001.
- unresolved_review_threads, review_body_findings_total and review_body_findings_handled are `unknown`: the run answered and resolved every review thread through the respond pass, but never measured those three counts at the merge gate, so none is claimed.
- The effort stamp was never written (`effort` metadata absent), so it is `unknown`.
- The metrics accumulator holds one estimated usage sample (250000 tokens, 45 tool uses, 380000 ms against a measured 178532, 33, 234846) recorded in error before the code-review round-6 author notification; a corrective WARNING is in the work log. Its effect on the finalize total is an over-count of about 71k tokens.
- A subagent closed lessons-capture with `mark-step-done --force`; the record is `done` and the six candidate messages exist.
