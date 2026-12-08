envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=landing
created=2026-12-04T10:05:14Z

## What landed

PLAN-30 (documentation structure: requirements on top, design in the module, references updated and checked) landed as PR #104, merged by the merge queue as bd259b2720b877a68159169234be1c8aee33cc68.

```landing-facts
schema=landing-facts/1
plan_id=plan-30-docs-restructure
epic=libraries-initial-implementation
pr=#104
merge_state=merged
cleanup_owed=false
deliverables_total=9
deliverables_done=9
total_tokens=143962459
total_wall_seconds=140760.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2210
executor_version=0.1.2210
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done,emit-landing:n/a,archive-plan:n/a
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.sonar-roundtrip.new_code_issue_count=0
step.sonar-roundtrip.count_status=confirmed
step.functional-review.acceptance=operator_override
step.code-review.acceptance=operator_override
step.branch-cleanup.merge_mechanism=merge_queue
```

## Residue

Deliverables: 8 met, 1 met with residuals (deliverable 4, the reference check).

Open follow-ups, listed in the pull request:

- 8 code-review points on the reference check, accepted by the operator on 2026-12-04, and 7 further CodeRabbit points on it, deferred by the operator the same day. The documents claim somewhat more than the check does.
- GDR-STORE-21 is met in part: a commit stored as a delta, or stored whole as a delta base, and the larger object behind a small blob stored as a delta are still loaded; this is untested.
- GDR-GEN-5 has an EasyMock gap. Markdown fragments and attribute targets are not checked.
- The functional review closed on the operator's acceptance of one blocking point: the SignatureVerification behaviour change, beyond the plan's "no source behaviour changes" constraint.

For other plans and repositories:

- The moved documentation addresses are listed in PR #104 for the consumer repository cuioss/Audit-Notary.
- JGit claims were moved with their citations and are to be re-checked against 7.8.1 by PLAN-33.
- ConcurrentWritersTest.tenWritersWithOwnClones failed once in cleanup (DirectoryNotEmptyException) and passed on rerun; the cause is not established.

Reads behind the unknown keys (no finalize step records them as facts):

- Sonar: the pre-merge roundtrip at a5d52d3 counted 0 new-code issues (confirmed, without hotspots). A hotspot read on PR 104 after the merge returned 0. The combined read after the merge was undecidable (head_revision_unavailable).
- Review threads: a read after the merge (26 review threads observed) listed no unresolved inline thread; the 6 rows it listed as unresolved are review bodies and issue comments. Sourcery did not review: the diff exceeded its size limit.

Run notes:

- CI failed three times at a5d52d3 on SonarCloud-side errors only and passed on the fourth run. The verification-feedback dispatch for those failures was skipped; they were triaged inline.
- The merge barrier looped back once because CodeRabbit had edited its overview comment.
- The change ledger holds one wrong entry naming a commit 72bba1a that does not exist.
- The model stamp is self-reported; the finalize skills ran from plugin 0.1.2228 while the stamp says 0.1.2210.
- Candidate lessons: messages 001-083 from this plan.
