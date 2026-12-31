# Landing analysis: PLAN-63, a right stands on an act, and the offer says why not

epic: libraries-iteration-2
workstream: WS-09
pr: #311

- Pull request: #311, merged through the merge queue as `f4d10738` on 2026-12-31 00:14 UTC (head `4c24781e`, 49 files, +2030 / −627, one PR).
- Run: `/land-spec`, runbook lane `rb-63-rights-on-acts-and-the-offer`, Fable 5.2, effort not named, plugin 0.1.2369. Landing message `rb-63-rights-on-acts-and-the-offer-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 4 body findings, none read as handled (known reading after a merge; the lane counts 4 handled). The lane's Sonar `0` and new coverage of 98.6 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The act `save`, by two answers of the owner | shipped by the answers: the id `save` is reserved; another act with changed content asks its own right and that of `save` | `DocumentUnits.SAVE_ID`, `DocumentUnits.save`, rule `document.save`; `ActSaveTest` |
| 2 | The right of a state goes | shipped-as-specified | `TransitionRunner.contentRight`; `SaveRightOnDraftContentTest` |
| 3 | An attached file asks the right of `save` | shipped-as-specified | `Attachments`; `AttachmentsAccessTest` |
| 4 | The offer | shipped-as-specified | `PossibleTransitions.Granted`, `Reason`; `PossibleTransitionsTest` |
| 5 | Documents | shipped-as-specified | GDR-FORMS-5, -7, -18, ADR-0016, ADR-0019 (steps 1 to 3 are built), design, guides |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources, the added lines of the documents (the end of a long file cut) and a sample of the tests. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- Two things beyond the spec were asked and answered by the owner: the default unit has `save` in `draft` and `review`, and `save` takes neither `step-up yes` nor `distinct-from`.

### Layer 2 — Implemented

- A call with changed content in a state without `save` is refused before a right is asked and before any write. Content that reaches the draft after the check is not saved under it.
- The offer asks once per distinct right. A check that cannot decide leaves its transitions unknown and fails nothing else.

### Layer 3 — Correct

- Step 3 of ADR-0019 is built. Steps 4 and 5 are free, one after the other.

## Minors

- m1 In the default unit `revise` and `supersede` take no edits, and a leftover draft with changed content refuses them although the offer lists them as granted (`editable` is `NO`). Stated in the guide; step 4 replaces it.
- m2 `DocumentUnits.transition("save")` and `transitionClauses("save")` answer for the first state of the unit. Stated in the design.
- m3 `doc/quality-report/` cites the renamed test class and the method that is gone; the report is a record.
- m4 The diagram `document-workflow-states.svg` shows no self-loop, so neither `save` nor `edit`.

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit reviewed `b393c645` (4 body findings, fixed); `f405df0e` and the merge `4c24781e` had no formal review, only its answer. Sourcery did not review (optional).

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` with #308 and #310 was taken in without a conflict. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-63: `shipped`, `pr` = `#311`, `landing` = `landings/PLAN-63.md`; message archived; row and spec archived.

## Follow-Ups

- m1 and m4 go with step 4 of ADR-0019.
