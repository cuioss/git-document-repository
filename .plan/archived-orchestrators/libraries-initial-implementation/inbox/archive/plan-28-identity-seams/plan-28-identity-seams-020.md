envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=landing
created=2026-11-30T11:26:22Z

## What landed

plan-28-identity-seams shipped as #86 (merged by the merge queue as 0681d365968e487832b6a6b6d967c5d054dd211e).

```landing-facts
schema=landing-facts/1
plan_id=plan-28-identity-seams
epic=libraries-initial-implementation
pr=#86
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=19647445
total_wall_seconds=140125.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2149
executor_version=0.1.2149
steps=finalize-step-sync-baseline:done,finalize-step-simplify:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,lessons-capture:done,plan-marshall:plan-retrospective:done,record-metrics:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

## Residue

- Deviations from the spec, all listed in the PR body: a Javadoc-only edit in `git-core` (`GitResult.java`), which the spec declared read-only, made so the identity sweep over every `src/main` tree is clean; extra files edited to compile or to read the new list setting (`UnchangedSave.java`, `ConfigurationTree.java`, `CloneOpening.java`, `StoreResult.java`, `FormsResult.java`, `git-store/doc/LogMessages.adoc`, the workflow-states SVG).
- Three in-code Sonar suppressions (S1181 in `TransitionRunner`, S2583 in `TransitionRunner` and `IdentityTrailers`) were chosen by the triage without the operator; the orchestrator put them to the operator, who selected all three (keys AaIr_HQ23m9LShut72fd, AaIr_HQ23m9LShut72fb, AaIr_HR53m9LShut72fk). `sonar_open_new_issues=0` counts new-code issues, not hotspots.
- `Attestation.verified` is public by decision: the evidence trailer records that the caller states a verification ran, the store cannot check it (stated in ADR-0009, GDR-STORE-13 and the Javadoc).
- The consumer `Audit-Notary` still declares the old names (workflow key `step-up`, the trailers `Actor-Issuer`, `Auth-Time`, `Auth-Context`, and `STEP_UP_REQUIRED`) and must adopt `verify-identity`, `IDENTITY_NOT_VERIFIED` and a trailer convention of its own.
- The plan-marshall install moved to 0.1.2210 during execute; the worktree executor was regenerated with `generate_executor recover`. `effort` is `unknown` because the harness did not report one.
