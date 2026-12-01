envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=landing
created=2026-12-01T12:46:48Z

## What landed

plan-15-directory-catalogs-persons shipped as #95 (merged, squash through the merge queue as 3c953fb).

```landing-facts
schema=landing-facts/1
plan_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
pr=#95
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=45082152
total_wall_seconds=67610.0
harness=claude
model=claude-sonnet-5-5
effort=medium
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.functional-review.deliverables_met=2
step.functional-review.deliverables_met_with_residuals=2
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=10
step.code-review.rules_cited=5
```

## Residue

- **Token total is not a clean measurement.** The finalize phase accumulator contains two sets of invented figures from the orchestrator's own `accumulate-agent-usage` calls (120000 tokens, 25 tool uses, 300000 ms, and 400000 tokens, 60 tool uses, 500000 ms), logged as WARNING decisions; the CLI has no verb to subtract them. Several finalize steps the orchestrator ran itself are recorded `unmeasured`, and the usage of execute envelope 6 (313805 tokens) was accumulated after the 5-execute to 6-finalize boundary was stamped. `total_tokens` is the `enrich` population (mixed), not a controlled count.
- **Ten advisory code-review findings are open at merge** (none blocking): the refresh failure branches of `Catalogs` and `GitPersonDirectory` and the `RuntimeException` catch in `CatalogSnapshot.validate` have no test; the number bound copies the `git-forms` rule without an agreement test; a parent cycle of two or more teams is accepted; attach, rollBack, refresh and load are duplicated between the two classes; the surrogate scan is written twice; the rewind and deletion behaviour of `main` is not pinned by a test; the server-side deletion requirement sits in prose outside a numbered requirement; `GDR-NFR-3` carries no pointer to the new `GDR-DIR-1` id requirement; the log catalogue overview says "one residue" though configured paths are logged too. The loop-back budget of the code review (3 of 3) was spent by round 5. The `ServiceLoader` test reads `module-info.class`, not a real lookup.
- **New requirement added during review:** `GDR-DIR-1` requires of whoever assigns an entry id that it is neither a person's name nor an e-mail address (the module cannot tell such an id from another). It is stated as this specification's own requirement. The specification also requires, as its own requirement, that the Git server refuse deleting `main`; `git-store.adoc` does not state that.
- **Squash message:** the merge-queue enqueue takes no message and the CI surface has no verb to set the repository's merge-commit-message default, so the landed commit carries the PR title and description (and the trailers of the commits), not the prescribed title, summary and single-trailer shape. No repository setting was changed. A note is on the merged PR.
- **Fixes outside the task pipeline:** five commits after the code-review rounds came from fix agents launched by the orchestrator without fix tasks (see the retrospective). Fix tasks 12 to 16 were executed through the execute phase.
- **The orchestrator edited the PR description right before the merge**, which made the review bot re-edit its summary comment and re-opened a resolved finding (one extra loop-back round of `branch-cleanup`).
- **Runtime stamp:** the model and effort are the start-time self-reported values; the refresh could not measure them (`model_unknown`). Subagents of higher execution levels ran as well.
- **Review counts not published:** `unresolved_review_threads`, `review_body_findings_total` and `review_body_findings_handled` are not recorded by any lifecycle finalize step and are written `unknown`.
- **This landing lists the steps recorded when it was written:** `emit-landing` and `archive-plan` have no record yet by construction.
- Other observations are in the retrospective report `quality-verification-report.md` of the plan and in the candidate lessons `plan-15-directory-catalogs-persons-001` to `-010` in the epic inbox.
