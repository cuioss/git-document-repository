# Landing analysis: PLAN-64, a review counts approvals of one revision

epic: libraries-iteration-2
workstream: WS-09
pr: #317

- Pull request: #317, merged through the merge queue as `e619ba7c` on 2027-01-02 06:02 UTC (83 files, +7013 / −3790, one PR). #313 `436cda02` (one line) repaired a compile break of `main` before it: a new snapshot of `workflow-core` gave `Unit` the component `startsAt`.
- Run: `/land-spec`, runbook lane `rb-64-review-of-one-revision`, Opus 5.6, effort not named, plugin 0.1.2369. Landing message `rb-64-review-of-one-revision-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge (2027-01-02): the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 6 body findings, none read as handled (known reading after a merge; the lane counts 6 handled). The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The revision | shipped-as-specified | `ContentRevision`, `DocumentRevision`, `TransitionGuards.holdsReviewed`; `ContentRevisionTest`, `NamedRevisionTest`, `ReviewedRevisionTest` |
| 2 | The review unit and its records, by the owner's answer (the default unit asks 0 approvals) | shipped-as-specified | `ReviewUnit`, `ReviewRecord`, `ReviewRecords`; `ReviewTest`, `ReviewUnitTest`, `DocumentUnitsTest` |
| 3 | The persons who saved are in the status | shipped-as-specified | `TransitionGuards.advance`, `DocumentStatus` (bound 65,536); `SavedPersonsTest` |
| 4 | Reopening is the act `save`; a finalize completes what was approved | shipped within a limit (m1) | `DocumentRules.reopening`, `TransitionSave`; `ReopeningTest`, `DocumentTransitionsFinalizeRetryTest` |
| 5 | The check for CI, and the refusals of `TransitionStep` | shipped-as-specified | `VerifyFourEyes`; `VerifyFourEyesTest`, `VerifyFourEyesCompletenessTest`, `StateMovedTest`, `UnusableCounterTest` |
| 6 | Documents | shipped; two sentences are false (M1, m2) | GDR-FORMS-5, -18, -19, -20, ADR-0016, ADR-0019 (steps 1 to 4 are built), design, guides, diagram |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (level-3) on the merge commit, for this landing alone: 83 files, and the rule on approvals is a security rule. The orchestrator re-read M1, m1 and m2 at their places at `7dded25e`. Nothing was run.
- **Verdict:** layer 1 clean (one premise wrong, disclosed); layer 2 findings (M1); layer 3 findings (two minors). **No blocker, one major. No way was found by which a version reaches `main` without the approvals its unit asks.**

### Layer 1 — Specified

- The premise that `TransitionGuards.sameDirectory` leaves the completion of a stage out was false: it compared blob ids. The run says so, and the revision leaves it out.

### Layer 2 — Implemented

- **M1 (major, a test that does not test its claim): `ReviewTest.simultaneousApprovals` (`:299-319`) runs the two approvals one after the other.** The scripted lookup fires in `AuthoredWrites.saveFromStep` (`:300`), before the first attempt of the save (`:304`), so the first fetch already holds the other approval, no push is lost and nothing is tried again. The design (`git-forms/doc/design.adoc:4140-4142`) and the "Done when" line on approvals at the same time cite it as the proof.
  No test of `git-forms` loses a push of a verdict or of a reviewed finalize; `ScriptedOperations.beforePush` can. By reading the code is right: each attempt fetches, asks the guards again on the new tip, and each verdict writes a file of its own.

### Layer 3 — Correct

- Read without a defect: the digest (length-prefixed, a rename and a mode change it), the list of persons across versions, the record files and their bounds, the resumed and the pinned finalize, the reopening, every exit path of `VerifyFourEyes`, the callers in the inbox.

## Minors

- m1 `DocumentRules.java:401-404`: in a unit without the review, a finalized state may have a second transition on the mechanism `finalize` into a finalized state; called with edits by a person with the right of `save`, it puts changed content into the next version without a reopening. `doc/module-reference.adoc:421-422` says that nothing else changes the content of a finalized document. The default unit has no such transition without the review.
- m2 `git-forms/doc/usage.adoc:642`: "The approvals given before no longer count" after a `save` is false when the save changes no content or a later one restores it; the approvals of persons who did not save then count. Code and requirement agree.
- m3 An approver cannot turn an approval into a request for changes of the same revision. It follows the spec.
- m4 A change of the configured stages changes the revision of documents that hold the part (lane, documented).
- m5 No test covers the output check of a resumed finalize for a numbered kind (lane).
- m6 A retry after an earlier finalize is completed and a later save is not finalized ends as `TRANSITION_REFUSED` (lane, documented).

## Metrics and Anomalies

- `total_tokens`: unknown. No reviewer saw `8b48ea9b` and `ec28ddb6` (documents and one Javadoc comment). Waits for the build of another session reached 2684 s.

## Routing and Merge Behavior

- CodeRabbit: three reviews, 19 threads and 6 body findings, all but one fixed, one declined as a documented limit. Sourcery refused the size (optional). `cleanup_owed=false`; the worktree and the branch are gone.
- `main` did not compile for part of the day, because `workflow-core` is a snapshot that moves (#313).

## Reconciliation Actions

- Row PLAN-64: `shipped`, `pr` = `#317`, `landing` = `landings/PLAN-64.md`; message archived; row and spec archived.

## Follow-Ups

- M1 needs a plan (profile: a test that cannot fail for what it claims); m1 and m2 are false sentences about the same module and go with it.
- The rows of TEST-2 on `TransitionStep` are closed by `StateMovedTest` and `UnusableCounterTest`; the run wrote no line into the report. The epic `quality-report` keeps the report and is told.
