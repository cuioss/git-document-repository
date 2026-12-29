# Landing analysis: PLAN-54, what moving git-forms to the shared workflow engine changes is known and decided

epic: libraries-iteration-2
workstream: WS-09
pr: #291

- Pull request: #291, merged through the merge queue as `065045aa` on 2026-12-29 01:11 UTC (head `8b47ed9a`, 6 files below `doc/`, +515 / −3, one PR).
- Run: `/land-spec`, runbook lane `rb-54-workflow-engine-comparison`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-54-workflow-engine-comparison-001` (landing-check: `total_tokens` and `sonar_open_new_issues` sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 1 body finding, not as handled, the known reading after a merge.
- Two Done-whens are not met as written, by the run's word with the owner's consent ("Merge as it ran"): CI skips the build and Sonar for a change of documents only. The consent is in the message, not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The comparison | shipped-as-specified: 38 rows and 13 added ones | body of #291 |
| 2 | The owner's decisions | shipped-as-specified: eleven answers; one point was not asked (M1) | ADR-0019 |
| 3 | One ADR | shipped-as-specified, incomplete at M1 and m1 | `doc/adr/0019-…`, pointers in ADR-0014 and ADR-0016 |
| 4 | The cut into plans, and what goes back | shipped; the first plan names too few places (M2) | landing message: P-A to P-E, 29 corrections |
| 5 | The page of duties | shipped-as-specified; the major of PLAN-53 is closed | `doc/duties.adoc`, GDR-INBOX-6 |

## Three-Layer Analysis

Read by one leaf (level-3, read-only) on `main` at `232b777d` and on the engine at `8822cc0`; the orchestrator read ADR-0019 whole and re-read M1 and the places of M2 in the code. The clone of `cui-workflow` holds no
commit after `8822cc0`; it was not fetched. Verdict: **no blocker, two majors**, both an input of the next plan. The statements on the engine hold where they were looked up; 14 of the 29 corrections were
sampled and none is wrong (3 and 12 are incomplete).

### Layer 1 — Specified

- **M1** ADR-0019, _The instance lives in a reserved directory_ and _The steps_: a template and a condition see the state today as `gdr.state` (`git-forms/doc/design.adoc:832-833`; the example in
  `usage.adoc:808`). The state leaves `document.yaml` with step 2, and neither the ADR nor the proposed plan says what they see then. The owner was not asked.

### Layer 2 — Implemented

- Documents only, no file unexplained.

### Layer 3 — Correct

- **M2** the proposed plan P-A names one place each for "no content" and for the refusal of a caller's files. Missed: `ContentChange.modeChanged` and `created`, `TransitionGuards.sameDirectory` and `names`,
  `TransitionContext.versionHolds` and `draftHoldsContent`, `VersionHistory.since`, `VerifyFourEyes`; `OwnFiles.draft` and `attempt`; in `git-store` the second way a save settles the draft (`SaveAttempt.apply` to `unchanged`), the record before
  the push, the read of the applied draft, and the public `save` of `StoreWriter`. Of the requirements, GDR-FORMS-5, -19 and -20 are touched too.

## Minors

- m1 ADR-0019, the table of the steps: step 2 also touches ADR-0008 and GDR-FORMS-3 (`gdr.state`) and, by the answer to M1, GDR-FORMS-4; step 5 the resume of GDR-STORE-6.
- m2 The binding of a commit leaves out the generated output and the reserved directory: a commit between the named one and the tip can change `report.adoc` or a review record. A design point of step 4.
- m3 After P-A a caller's file below `gdr/` is refused that is saved today; the plan calls its behaviour unchanged. Record only.

## Metrics and Anomalies

- `total_tokens`: unknown. The runbook fits a plan of documents badly: every push costs a full local gate, while CI builds nothing.

## Routing and Merge Behavior

- One pull request; it was held about 25 minutes so that #289 could go first. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-54: `shipped`, `pr` = `#291`, `landing` = `landings/PLAN-54.md`; message archived; row and spec archived.
- The proposed plans P-A to P-E and the 29 corrections for `cui-workflow` are in `inbox/archive/rb-54-workflow-engine-comparison/`; the operator sends the corrections.

## Follow-Ups

- M1, M2 and m1: PLAN-58 (staged; operator, 2026-12-29), the first step with code. m2 goes with step 4.
