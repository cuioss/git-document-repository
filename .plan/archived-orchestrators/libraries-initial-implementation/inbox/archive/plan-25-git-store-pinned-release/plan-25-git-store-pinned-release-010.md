envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=landing
created=2026-11-30T21:05:41Z

## What landed

plan-25-git-store-pinned-release shipped as #90 (merged through the merge queue as 2f6c4c64b8329645910eb53ceca81f85d3cb6733).

```landing-facts
schema=landing-facts/1
plan_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
pr=#90
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=18729055
total_wall_seconds=16121.0
harness=claude
model=claude-sonnet-5-5
effort=medium
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.functional-review.deliverables_met=8
step.functional-review.deliverables_met_with_residuals=0
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=4
step.code-review.rules_cited=4
```

## Residue

- Deliverable 1 (pinned release on the tag-only recovery path) was decided by the operator at outline as option A: keep today's behaviour (OK naming the earlier commit with branchMovedOn=true), locked in by ReleaseTest and GDR-STORE-6. The earlier refine-phase answer "refuse with CONFLICT" was superseded because a pinned retry could never complete the earlier tag and git-forms always pins.
- Item 2(h) is only answered as "open": whether the reusable build workflow of cuioss-organization (v0.46.0) can set GIT_STORE_REQUIRE_CROSS_CHECKS could not be read; recorded in GDR-STORE-14, `.github/` untouched. A green CI therefore does not prove the optional cross-checks ran.
- CodeRabbit found two real gitlink gaps after the first push (draft save fallback without a merge base; first release onto an absent main), fixed by TASK-16 and TASK-17 with tests; its included review allowance was used up, so the final head was not re-reviewed by CodeRabbit (participation counted through its finished review on record).
- Four advisory code-review notes were left open (DebugRecordReferencesTest Javadoc overstates coverage; GDR-STORE-3 save outcome table lacks the interrupted-pause REJECTED row; the 94.26 s bound is hard-coded in the StoreWriter Javadoc; GDR-STORE-14 copies the CI workflow pin and a dated note). The PR body still says 2574 tests; the final head ran 2577.
- Two plan-phase triage findings (no skills_by_profile recorded for git-store in the architecture data) were taken into account, not fixed; architecture enrichment of git-store is a marshall-steward task. The finalize architecture refresh committed five .plan/project-architecture descriptor files (empty stubs for git-forms, git-store, git-timestamp; git-worktrees removed).
- The lessons-capture step recorded its completion with --force; nine candidate lessons (inbox messages -001 to -009) are queued for the epic.
