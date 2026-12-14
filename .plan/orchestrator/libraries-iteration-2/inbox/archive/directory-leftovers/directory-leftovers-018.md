envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=landing
created=2026-12-14T12:14:56Z

## What landed

directory-leftovers shipped as #156 (merged), squash commit 1518243b.

```landing-facts
schema=landing-facts/1
plan_id=directory-leftovers
epic=libraries-iteration-2
pr=#156
merge_state=merged
cleanup_owed=false
deliverables_total=9
deliverables_done=9
total_tokens=118987930
total_wall_seconds=78152
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2254
executor_version=0.1.2254
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.branch-cleanup.merge_mechanism=merge_queue
step.branch-cleanup.head_binding_waived=code-review,finalize-step-simplify,functional-review
```

## Residue

- Reviews: the operator waived finalize-step-simplify, functional-review and code-review at 4379c583. The two reviews last covered 4191bb86; CodeRabbit reviewed up to 9950cac1. Commits after that passed the quality gate, CI and Sonar.
- The push step's record reads "operator close" only because it carries those waivers. The push itself ran normally.
- Sonar: the sonar-roundtrip step recorded 0 open new-code findings at 4379c583. It does not count hotspots, so the required key above is unknown.
- SaveStep.Attempt gained tipModes and modes beyond what the operator approved explicitly. The operator was told and did not answer, so this is not approved.
- New public API not named in the spec: StoreWriter.newDraft and StoreWriter.checkAttestation.
- The footprint widened beyond the plan, including git-testing and doc/README.adoc.
- Left for the owner, listed in the PR body: stale sentences (ADR-0009, the concept's open question numbering) and the limits kept as they are (broken tree on the commit write path, symbolic links in the person-save step).
- The squash message is the whole PR description, CodeRabbit summary included. A comment on #156 says so.
- model is the self-reported stamp; the landing-time re-read could not measure it. total_tokens mixes token populations.
- emit-landing and archive-plan are not in steps: they had not finished when this was written.
