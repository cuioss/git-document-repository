# Landing analysis: PLAN-62, the checks for CI read every unit and judge only what they can prove

epic: libraries-iteration-2
workstream: WS-08
pr: #310

- Pull request: #310, merged through the merge queue as `851da60b` on 2026-12-30 23:26 UTC (head `50f38ce7`, 21 files, +2018 / −406, one PR).
- Run: `/land-spec`, runbook lane `rb-62-ci-checks-read-what-they-judge`, setup by Sonnet 5.6, implementation by Fable 5.2, effort not named, plugin 0.1.2369. Landing message `rb-62-ci-checks-read-what-they-judge-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 1 body finding, not read as handled (known reading after a merge; the lane counts 1 handled). The lane's Sonar `0` and new coverage of 95.2 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The three checks read a unit with clauses of the application | shipped-as-specified | `PathOption`, `--clause`, `run(…, DocumentDialect)`; `CiChecksApplicationClausesTest` |
| 2 | A run that could not see everything does not pass (SEC-B-8) | shipped-as-specified | `VerifyFourEyesCompletenessTest` |
| 3 | The rule is decided by verified commits only (SEC-B-4) | shipped-as-specified | `--allowed-signers`, `UNVERIFIED`; `VerifyFourEyesCompletenessTest` |
| 4 | The history is read once | shipped within a limit (m2) | `CloneReader.walkedOutside`, `VersionHistory.read`, `Reading.upTo`; `VersionHistoryTest` |
| 5 | Documents | shipped; GDR-FORMS-16 in place of GDR-FORMS-11 | requirements, design, guides, duties, two `*Fixed:*` lines |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources, the added lines of the documents (the end of a long file cut) and a sample of the tests. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- A premise of the spec is wrong: GDR-FORMS-11 names no listing, GDR-FORMS-16 does. The run changed the right one.
- "No version" is decided for the whole run, as the spec words it (m1).

### Layer 2 — Implemented

- One verification of `main` covers every commit a rule reads, since a version lies on the first-parent chain of `main`.
- A clause nobody declared still refuses the unit. No line names a person, a key or a refused argument.

### Layer 3 — Correct

- The major of PLAN-59, SEC-B-4, SEC-B-8, m1 of PLAN-49 and m1 of PLAN-58 are closed.

## Minors

- m1 A kind with the rule and no version, beside a kind that has versions, shows in no line of the run.
- m2 For a version with one before it, `contains` still walks once per changed commit and held commit. Stated in the design.
- m3 The commits that bound the range of a rule are asked for no signature; a forged one needs a push to `main`. Stated in the design.
- m4 A clone with only some of its tags passes with a lower count, which the operator compares. Stated in the duties.
- m5 No test for a version whose version commit alone is unsigned, for two kinds of which one has no version, and for the fallback to `history.since`.

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit reviewed `148b231b`; the fixes `b00de963` and the merge `50f38ce7` had no reviewer. Sourcery did not review, its monthly allowance was used up (optional).

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` with #308 was taken in. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-62: `shipped`, `pr` = `#310`, `landing` = `landings/PLAN-62.md`; message archived; row and spec archived.

## Follow-Ups

- m1 is decided in the handle-open of 2026-12-31 (epic.md, Decisions).
