envelope_version=1
sender_type=plan
sender_id=binary-content-streaming
epic=libraries-iteration-2
kind=landing
created=2026-12-17T12:11:39Z

## What landed

binary-content-streaming shipped as #166 (merged by the platform merge queue as e5e2b92c).

```landing-facts
schema=landing-facts/1
plan_id=binary-content-streaming
epic=libraries-iteration-2
pr=#166
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=105003804
total_wall_seconds=105497.0
harness=claude
model=claude-sonnet-5-5
effort=high
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.code-review.blocking_count=0
step.code-review.advisory_count=6
step.code-review.rules_cited=5
```

## Residue

Owner decisions and operator overrides of this run, for the epic to track.

- The functional review never closed on its own. The operator closed it four times, at heads 4b2699de, 28b2b562, 172c05f1 and f9d7ac98. The step records `operator_override`, so no verdict facts are written.
- The operator granted two extra functional-review rounds beyond the default budget.
- The operator chose two public API changes in git-store: the `Binaries` facade replaces `StoreWriter.upload`, and `ExplicitSave` is split so `SaveAttempt` carries the attempt. Both came from Sonar S6539 class coupling on `StoreWriter`.
- The operator chose to retire an upload handle after a FAILED push and after an UNREACHABLE push (CodeRabbit comments d5bd0b and 0ee088).
- Unfixed documentation advisory: `git-store/doc/design.adoc` (lines 448 and 477), `doc/requirements/git-store.adoc` (line 47) and `git-store/doc/usage.adoc` (line 702) still say an UNREACHABLE save "changes nothing". A follow-up should reword them to match the retirement rule.
- Known limit, reported as a question for the owner: JGit 7.8.1 can still rebuild delta-stored binaries in memory. Index refresh and the git-forms restore still read binaries whole. ADR 0015 records both as open questions.
- Unreachable branch reported in the PR body: `JGitWorktreeOperations.existingBranchStart`.
- Sonar S1130 on tests that declare `throws Exception`: handled by the owner decision of 2026-12-16, not by a dismissal.
- Finalize bookkeeping: one stray `default:functional-review` loop-back admit (disclosed in the PR body), `finalize-step-simplify` re-fired at f9d7ac98 after a Javadoc-only commit, and the single CodeRabbit summary comment was triaged inline because the loop-back budget was spent.
- Review measurements are `unknown`: no lifecycle step records unresolved review threads or review-body finding counts yet. Sonar reported 0 open new-code issues at the head.
- The retrospective counts 6-finalize token spend at roughly 68 percent of the total. Messages 001 to 007 in this inbox carry the candidate lessons.
