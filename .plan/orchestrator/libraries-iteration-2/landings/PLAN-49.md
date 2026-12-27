# Landing analysis: PLAN-49, workflow rules hold as declared, and a check says what it checked

epic: libraries-iteration-2
workstream: WS-08
pr: #280

- Pull request: #280, merged through the merge queue as `e2351dfe` on 2026-12-27 22:40 UTC (head `84a9d0a5`, 39 files, +2094 / −180, one PR).
- Run: `/land-spec`, runbook lane `rb-49-workflow-rules-and-output-checks`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-49-workflow-rules-and-output-checks-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 8 body findings as not handled, the known reading after a merge; the run reports all 8 as handled. The lane's
  Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | `distinct-from` around a version (FORMS-A-2, A-4) | shipped-as-specified; counts from the version before, by the owner's answer | `TransitionGuards.leavesVersion`, `VersionHistory.holding`, `VerifyFourEyes.check`; `DistinctFromAfterVersionTest`, `VerifyFourEyesTest#transitionOutOfAFinalizedState`, `#ruleOnASave` |
| 2 | A document in an undeclared state is not written (FORMS-A-3) | shipped-as-specified | `TransitionGuards.notWritableIn`, `Attachments.denied`; `UndeclaredStateTest` (before the write and on the attempt) |
| 3 | No edit of a caller is lost with a success (NEW-forms-a-1, A-7, A-8) | shipped-as-specified; the edit is the part, by the owner's answer | `DraftStaging.stagePart`; `StageOperationOwnPartTest`, `UnusableCounterTest`, `LoadedFileEditTest` |
| 4 | An answer that is not complete is no success (FORMS-C-1, C-2, C-3) | shipped-as-specified; an empty run exits `2`, by the owner's answer | `Deadlines.statuses`, `VerifyOutput`, `OutputCheck.units`; `DeadlinesTest.NotCurrent`, `VerifyOutputTest#mistypedCollection`, `OutputCheckForgedReportTest` |
| 5 | A stage whose `when` can never hold is refused (FORMS-C-5) | shipped, and for the `when` of a deadline with it | `SchemaFields.reaches`, `Condition.canHold`; `WhenReachabilityTest` |
| 6 | Documents (FORMS-C-4, DOCS-1, SEC-C-1) | shipped-as-specified | requirements, ADR 0016, the concept, design, usage and extension guide, Javadoc, thirteen `*Fixed:*` lines |

Outside the expected surface: nothing.

## Three-Layer Analysis

Read by the orchestrator: the whole diff of the main sources and of the documents, the new tests and the reviews; nothing was run. Verdict:
**no blocker, no major.**

### Layer 1 — Specified

- The hypothesis on `SchemaFields` is settled by reading. What the structure cannot tell (an open object, a position in a list) stays
  accepted, and the usage guide names the gap.

### Layer 2 — Implemented

- Every Done-when is met by a test that can fail. The run proved it with the new tests on `12ca8979`: 26 of 69 failed on their assertions.
- The rule reads a superset of the commits it read before, so no guarantee became weaker. `VerifyFourEyes` holds a commit against a range
  that includes the commit itself; that gives no false report, since a transition may not list itself and a call with content is refused
  under `editors`.

### Layer 3 — Correct

- A file that is absent counts as the initial state, so an attached file on a new document is not refused by the new state read.

## Minors

- m1 `VerifyFourEyes` reads the history again for every commit that names a transition with the rule: quadratic in such saves within one
  version. A tool of CI, no lock held. For the next plan that touches the class (SEC-B-4, SEC-B-8).
- m2 The save of a stage operation is not bound to the draft commit the operation staged: a draft write of the same author in between is what
  is saved. Needs a change of `StoreWriter.save` in `git-store`. Record only.
- m3 `distinct-from` reaches one version back; behind a chain of finalized states the people behind the first version are not seen. The
  owner's answer, documented under _Limits_. Record only.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Three questions asked, each answered with the recommended option.
- Commit `84a9d0a5` (the fix CodeRabbit suggested) had no review. Sourcery reviewed nothing: its allowance is used up until 2027-01-01.
- The fixes of deliverables 1 to 5 were written before their tests were seen failing; the run on `12ca8979` is the proof afterwards.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-48 (open) and after PLAN-50. No collision.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-49: `shipped`, `pr` = `#280`, `landing` = `landings/PLAN-49.md`; message archived; row and spec archived.

## Follow-Ups

- None with a plan. m1 goes with SEC-B-4 and SEC-B-8.
