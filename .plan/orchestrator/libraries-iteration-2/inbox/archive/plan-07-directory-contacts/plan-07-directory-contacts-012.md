envelope_version=1
sender_type=plan
sender_id=plan-07-directory-contacts
epic=libraries-iteration-2
kind=landing
created=2026-12-21T13:49:22Z

## What landed

plan-07-directory-contacts shipped as #174 (merged through the merge queue as 0e1620d958d448d1980478d07a4fdd94d3ae4737).

```landing-facts
schema=landing-facts/1
plan_id=plan-07-directory-contacts
epic=libraries-iteration-2
pr=#174
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=203431323
total_wall_seconds=258097
harness=claude
model=claude-sonnet-5-5
effort=high
plugin_version=0.1.2304
executor_version=0.1.2304
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:done,archive-plan:pending
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.functional-review.deliverables_met=5
step.functional-review.deliverables_met_with_residuals=2
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=1
step.code-review.rules_cited=1
```

## Residue

- The branch was not rebased onto the newer main: the merge queue rebased and re-tested it. AGENTS.md overlapped main's #171 with no content conflict, and the operator chose the queue.
- Two departures from the spec wording were decided by the owner: a JPEG keeps a rebuilt Exif block with only the orientation, and colour data is kept.
- The functional review was closed by the owner's override at two heads (8c8a0cd0, 026a1700), and finding 330cfe was accepted; it closed clean at aa348403 with 11 advisories. The code review closed clean with 1 advisory (an unverified zero-width regular-expression claim in the design text, left as it is).
- A zero-width repetition in a contact pattern stays an unbounded, documented gap (a review bot raised it twice; not implemented). The bound on match counts covers character reads only.
- Sonar failed the gate at b70df245 with 13 findings and a second round found 8 more; all were fixed in code. The final read at aa348403 is 0, confirmed. SonarCloud refused a won't-fix for S1130 with HTTP 400, so that finding was fixed in code.
- Breaking changes: `attach(StoreWriter, Repository, Catalogs)`, the signatures of `create`, `bind` and `saveUnbound`, `PersonDirectory.image(pseudonym)`, and an unbound pair is refused until `create` or `bind`.
- The token total is a mixed population and several finalize step rows are unmeasured or estimated; the retrospective report lists the gaps.
- Eleven candidate lessons were written to this inbox (001 to 011).
