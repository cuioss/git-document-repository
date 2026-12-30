# Landing analysis: PLAN-61, a repeat after a lost answer repeats nothing

epic: libraries-iteration-2
workstream: WS-08
pr: #305

- Pull request: #305, merged through the merge queue as `4cbf983f` on 2026-12-30 19:02 UTC (head `61d901ec`, 32 files, +3047 / −190, one PR).
- Run: `/land-spec`, runbook lane `rb-61-lost-answer-repeats-nothing`, Fable 5.2, effort not named, plugin 0.1.2369. Landing message `rb-61-lost-answer-repeats-nothing-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 2 body findings, none read as handled (known reading after a merge; the lane counts 2 handled). The lane's Sonar `0` and new coverage of 82.9 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A finalize after a lost answer completes its version | shipped by the owner's answer: the newest version is returned | `DocumentFinalization.pushReference`, `isNewestVersion`; `FinalizeRepeatTest` |
| 2 | A repeated save finds its commit | shipped-as-specified | `SaveStep.Attempt.formerSave`, `AppliedDrafts.published`, `SaveTrees.conflicts`; `LostAnswerSaveTest` |
| 3 | A numbered entry is created once | shipped-as-specified | `FormerEntry`, `EntryUnderDraft`; `LostAnswerNumberingTest` |
| 4 | A signature is verified by commit id | shipped-as-specified | `SignatureVerification.verifyCommit`; `SignatureVerificationByCommitTest` |
| 5 | Documents | shipped-as-specified | GDR-STORE-3, -5, -6, -14, GDR-FORMS-9; guides, duties, four `*Fixed:*` lines |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources and of the documents, and the names of the tests. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- A premise of the spec is refuted: the version commit of a numbered entry does carry `Source-Commit`. The repeat of a finalize is recognised by it.

### Layer 2 — Implemented

- What a former save published is read from the record in the clone and from the fetched branch, never from a time or from equal content. A state that was changed and changed back is a new version.
- A former save of another transition is not answered, a change somebody made since is a conflict, and a frozen entry takes nothing.

### Layer 3 — Correct

- STORE-A-1, NEW-STORE-A-1, STORE-A-5 and STORE-A-9 are closed. What stays open is said in the report and in the guides: a repeat through another clone, after the clone was made anew, or after the draft is gone.

## Minors

- m1 A transition of an ordinary document that moves the state and is repeated after a lost answer is `TRANSITION_REFUSED`, although the first call was performed; the caller reads the document. Documented in the guide.
- m2 After two lost answers in a row, a change somebody made in between is not told from the caller's own. Documented.
- m3 `DocumentFinalization.entryKept` walks the chain commit by commit, saves of other entries included: a finalize of a numbered entry whose newest version lies far back reads as many commits. No measurement.
- m4 Tests are missing for a push that ends as `FAILED` in `git-forms`, a second lost answer and the exception path of `TransitionSave.saveWith`. A change of the mode of a file alone is not seen by the conflict check of the repeat.
- m5 An unchanged repeat into a frozen entry passes over the check of the reviewed commit; the first call passed it.

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit reviewed twice, 10 threads and 2 body findings, all fixed. Six commits after its last whole review were read by a fresh agent of the run, two of them by CodeRabbit in their threads.

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` was taken in three times. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-61: `shipped`, `pr` = `#305`, `landing` = `landings/PLAN-61.md`; message archived; row and spec archived.

## Follow-Ups

- `TransitionSave.notAllocated` fetched every branch, a ninth place for deliverable 2 of PLAN-60. Settled: the branch of PLAN-60 has taken #305 in and holds no such call above `git-store` but one of the rotation (read at `76305b72`).
- `verifyCommit` is what step 4 of ADR-0019 can build on.
