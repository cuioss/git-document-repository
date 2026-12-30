# Landing analysis: PLAN-59, document workflows on the engine

epic: libraries-iteration-2
workstream: WS-09
pr: #302

- Pull requests: #302, merged through the merge queue as `6267af63` on 2026-12-30 16:19 UTC (code, tests and the module reference: 127 files, +8815 / −3592); #307, merged as `978046c2` on 2026-12-30 18:17 UTC (documents: 18 files, +1296 / −614).
  #303 and #304 were slices of #302 for the review only, closed unmerged.
- Run: `/land-spec`, runbook lane `rb-59-document-workflow-on-the-engine`, Fable 5.2, effort not named, plugin 0.1.2369. Landing message `rb-59-document-workflow-on-the-engine-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of both merge commits pass (Maven Build, Scorecard). `review-gate` reads 0 open threads for both, 0 body findings for #302 and 1 for #307, that one not read as handled (known reading after a merge; the lane counts 2 handled over #303 and #307).
  The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The engine in `git-forms` alone | shipped-as-specified | `module-layering` bans `workflow-core` everywhere else; `module-info.java` requires it transitively |
| 2 | The dialect and the default unit | shipped-as-specified; the main classes read no clause of an application (M1) | `DocumentDialect`, `DocumentRules`, `DocumentUnits`, `DocumentDialectTest` under the conformance kit |
| 3 | The status, a transition as one step of the engine | shipped-as-specified | `DocumentStatus`, `AttemptWrite`, `TransitionSave.fromTip`, `StatusOnSaveTest` |
| 4 | Stages and deadlines in a file of their own | shipped-as-specified | `StageSet`, `Kind.stages`, `DocumentDefinition.of` |
| 5 | Every reader reads the status | shipped-as-specified | `Deadlines`, `DocumentEntries`, `OutputCheck`, `ListDocuments`, `TransitionContext`, `Attachments` |
| 6 | One answer for a state the unit does not have; documents | shipped-as-specified | `UndeclaredStateTest`; #307 |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources and the POMs, `StatusOnSaveTest` and `DocumentDialectTest`, the names of the tests of four further classes, and the changes of the requirements, the concepts, the ADRs, the module reference and the design of `git-forms`.
Not read: the other tests, the usage guide but for its limits. No second reader, and nothing was run. Verdict: **no blocker, one major**.

### Layer 1 — Specified

- The three hypotheses hold: the default workflow is a unit with unchanged behaviour, every key can be said as a clause, and the engine has nothing to register for a native image (by reading its sources at `8822cc0`).
- The spec did not name the main classes as readers of a clause of an application; M1 follows from that.

### Layer 2 — Implemented

- Every attempt derives the status from the tip it commits on; no draft and no merge holds it. A draft that arrives while a call without edits runs is met by a watch and saved as one that was there from the start.
- The run found and closed a loss of its own: the state no longer changes `document.yaml`, so the store compared no expected blob id of that file. `ExpectedDocument` compares it on every attempt.

### Layer 3 — Correct

- **M1 (major) The checks for CI refuse every unit that holds a clause of an application.** `ListDocuments`, `VerifyOutput` and `VerifyFourEyes` read a unit in the standard dialect and end with `2` (`git-forms/doc/usage.adoc`, _Known gaps_). ADR-0016 tells the application to put its own clauses into that same unit, and
  `doc/duties.adoc:93-101` tells it to run two of these checks in CI. An application that follows the first cannot do the second, and one such kind stops the run for every kind of the alias. Before #302 a key under `x-` was read past. GDR-FORMS-4 and GDR-FORMS-20 ask for a check that runs without the application.

## Minors

- m1 A status that is a symbolic link reads as absent for the index and for the history of the inbox, so the document shows there in the initial state; the step and `ListDocuments` refuse it. `git-store` gives a contributor regular files only.
- m2 A status above 16 MiB is a `FAILED` read, not `MALFORMED`: the bound of 4,096 bytes is held after the whole file was read. A historical one ends a deadline evaluation instead of being passed over.
- m3 Commits no reviewer saw: `5d9505b6`, `86fdff99`, `b07dc2ee`, `7aaca17b` on #302, `ee79db81` on #307. The first four move checks between classes; the orchestrator read their result in the merged code.
- Info: the engine does not compare the version a status names, so a state the unit has stays whatever the version. Documented.
- Info: `workflow-core` is a moving snapshot; its build can change without a commit here. The owner accepted it in ADR-0019, and no release is possible until it is released.

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit reviews at most 100 files, so the plan landed in two parts and the first was reviewed in two slices (operator, "Review in two slices"). #302 was merged without a required reviewer of its own after both slices were reviewed.

## Routing and Merge Behavior

- Both pull requests went through the merge queue. `cleanup_owed=false`; the worktree and the branches are gone.

## Reconciliation Actions

- Row PLAN-59: `shipped`, `pr` = `#302`, `landing` = `landings/PLAN-59.md`; message archived; row and spec archived.
- m2 of landings/PLAN-58.md is settled: `saveFromStep` has its first caller.

## Follow-Ups

- M1 goes into the next `git-forms` plan on the checks for CI, with SEC-B-4, SEC-B-8, m1 of landings/PLAN-49.md and m1 of landings/PLAN-58.md.
- Steps 3 to 5 of ADR-0019 are free, one after the other.
- The lane names three gaps of its runbook: a second part of documents alone gets no Sonar analysis, the slices of a refused pull request, and how `java:S6539` counts. The runbook is the operator's.
