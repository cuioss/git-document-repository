envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=landing
created=2026-12-11T14:52:42Z

## What landed

plan-08-messaging-concept shipped as #148 (merged, merge commit bd7288699481ca7c74e63a682ac25f8c778dc6f0).

```landing-facts
schema=landing-facts/1
plan_id=plan-08-messaging-concept
epic=libraries-iteration-2
pr=#148
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=41006237
total_wall_seconds=16504.0
harness=claude
model=claude-sonnet-5-5
effort=high
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:skipped,code-review:skipped,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:skipped,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=0
review_body_findings_total=9
review_body_findings_handled=9
sonar_open_new_issues=unknown
```

## Residue

- Done-when not met as worded: CI skips the Java build for a documentation-only change, so `verify` never ran on the
  Java 21, 25, 27 matrix. `verify -Ppre-commit` passed locally on Java 25 only (3155 tests).
- Sonar open-finding count at the head is unknown. The operator selected on 2026-12-11 to merge with it unknown.
- `functional-review` and `code-review` are recorded `skipped`, not passed: the operator chose to merge without
  another review round, and the last two commits (53f2640, 16fff99) were not examined by either step.
- CodeRabbit did not review the last two commits (quota). Sourcery did not review at all (quota).
- The three review counts above come from a read of PR #148 after the merge, not from a merge-gate fact.
- ADR 0014 D17 to D24 come from the design, not from the owner. The retrospective also reports additions during review
  fixes under the owner's D5 and D10. A check of D5, D6 and D10 on `main` found no new owner decision there; D5 ends
  with a pointer to the design rule D22, which limits the mapping.
- Follow-up for the plan that builds `git-messaging`: `PersonDirectory` names no outcome for an unknown pseudonym.
