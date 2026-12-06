envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=landing
created=2026-12-06T15:49:51Z

## What landed

plan-34-module-docs shipped as #109 (merged, squash commit 2f97ad1 on main, through the merge queue).

```landing-facts
schema=landing-facts/1
plan_id=plan-34-module-docs
epic=libraries-initial-implementation
pr=#109
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=76807515
total_wall_seconds=165085.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
```

## Residue

- Functional review was never clean. It was closed by the operator's selection (record `operator_override`, last review at bce99d0) and its re-fire was waived at 2266b54 and again at df2978c. The merge was admitted with `head_binding_waived=functional-review`. Changes after bce99d0 are documentation wording and comment-only Javadoc.
- Code review took three operator-granted extra rounds (6 spent, 3 granted). Its step record shows `operator_override` at df2978c although the closing round was clean and the verifier accepted it; this came from using `loop-back close` to place the functional-review waiver. The unified-triage loop-back budget is fully spent (3 of 3, none granted).
- One open advisory, comment-only: the Javadoc of `RELEASE_INCOMPLETE` in `GitStoreLogMessages.java` (lines 201-202) still says a repeated release creates the missing tag; `DocumentRelease.pushTag` also logs it for a tag the remote holds at another commit.
- Known documentation gaps (reported in the PR body): git-core usage lacks a linked-working-trees example and seven worktree outcome handlings; git-store usage lacks the `StoreProviders` failure outcomes, an expire-drafts example and the pinned release of a numbered entry; git-forms usage lacks a lay-out example; git-timestamp has three tasks without an example; git-directory usage lacks a resolve-persons example and concrete-class write examples. Some JGit citations in design documents name 7.8.0 where 7.8.1 was checked for this plan. Two bot remarks on `git-directory/doc/usage.adoc` were not verified.
- Defects found in the code and reported, not fixed (no behaviour change allowed in this plan): see the PR body list.
- Run irregularities: one early execution-log row for code-review carries invented figures (2263000 / 470 / 3200000) that were re-recorded with measured ones, and the invented row remains in the log; several inline step rows show unmeasured tokens; an extra zero sample inflates the sample count of the 6-finalize accumulator. The `finalize-step-simplify` step was not re-fired at df2978c until the pre-merge head binding refused the merge; it then ran clean (0 edits).
- The review bots' last reviews predate the last three documentation-text commits (including 62a5c8c and df2978c); required-bot participation was accepted as proof of participation only.
- Hotspots were not read: `sonar_open_new_issues=0` is the sonar-roundtrip count of new-code issues (confirmed), not including security hotspots. The three review-thread and review-body numbers are not recorded by any lifecycle step, so they are `unknown`; all inline review threads of #109 were replied to and resolved before the merge.
- plan-marshall configuration is stale (0.1.2210, installed 0.1.2237): run `/marshall-steward`.
- 30 candidate-lesson messages were sent to this epic's inbox from this run (plan-34-module-docs-001 to -030).
