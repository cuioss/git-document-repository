# Landing analysis: PLAN-42, the release of a crashed addition removes what it left and nothing else

epic: libraries-iteration-2
workstream: WS-08
pr: #260

- Pull request: #260, merged through the merge queue as `23bd5ef4` on 2026-12-26 19:47 UTC (head `e26878bd`, 11 files,
  +983 / −102, one PR).
- Run: `/land-spec`, runbook lane `rb-42-release-of-a-crashed-addition`, Fable 5.2 and from `f80156cf` on Opus 5.6,
  effort not named, plugin 0.1.2338. Landing message `rb-42-release-of-a-crashed-addition-001` (landing-check: complete
  except `total_tokens`, sent as `unknown`).
- Re-read at 2026-12-26 20:50 UTC, after the merge: 0 unresolved threads; on the merge commit `build (25)`,
  `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard pass. `review-gate` counts 2 review-body
  findings and reads 0 as handled after the merge, so the lane's `2 of 2` is not re-verified. Sonar: the analysed
  revision is the head; the count is `undecidable` after the merge, so the lane's `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`W/` = `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`; at `23bd5ef4`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A release removes the partial `.git` file of the target (PLAN-40 M1) | shipped-as-specified | `W/LinkedWorktrees.java:403-423`, `W/AbandonedAddition.java:178-180`; `CrashedAdditionTest.java:559`, `:591`, `:628`, `:673`, `:1384` |
| 2 | A release refuses what a removal refuses (PLAN-40 M2) | shipped, and more: a tree without an index is refused while a directory below its root holds a `.git` entry | `W/JGitWorktreeOperations.java:981-997`, used at `:932`, `:946`, `:1472`; `CrashedAdditionTest.java:1092`, `:1129`, `:1163`, `:1197`, `:1232` |
| 3 | Three small points | shipped-as-specified | `W/LinkedWorktrees.java:617-624`; `CrashedAdditionTest.java:736`, `:1535`, `:410` |
| 4 | Documents | shipped, with m1 and m2 | `design.adoc`, `usage.adoc`, Javadoc, `AGENTS.md`, the `*Fixed:*` line of CORE-C-5 |

Every touched file is explained; none lies outside `git-core`, `AGENTS.md` and the one file of the quality report.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; no write reported. Verdict:
**layer 1 sound; layer 2 implemented; layer 3 no blocker, no major.** The orchestrator read the source diff itself and
re-read the minors at their lines.

### Layer 1 — Specified

- The two OBSERVED claims held at `e0de88fe`. The hypothesis is settled: `DirCache.read(File, FS)` reads the index
  without opening the repository.
- One clause of deliverable 1 ("no state of a crashed addition is left that the release answers `OK` for and the
  addition `ALREADY_EXISTS`") cannot hold beside "the release deletes less": a process that ends between the claim and
  its record, or inside a rollback, leaves such a state. The design and the usage guide name both.

### Layer 2 — Implemented

- Every Done-when a reading can settle is met by a test that can fail.
- `CrashedAdditionTest.java:1264` (a directory that cannot be listed) depends on the order of the listing for its
  assertion "nothing is removed"; no test has a symbolic link named `.git.partial`.
- Run-only conditions are not shown by reading; CI is green on the merge commit.

### Layer 3 — Correct

- The one new deletion is the partial `.git` file, bound to the empty claim and to the line that names an administration
  directory of the addition. "The release deletes less, never more" holds.
- `worktreeRemove` refuses more than before and allows nothing new.
- Not shown by reading: an unchecked exception of JGit's index reader for a malformed index would leave
  `releaseBranchReservation`. The index is the one the library's own checkout wrote.

### Conformance to the Project's Own Rules

All code rules the leaf could read conform. Two deviations from the spec, both named by the lane: the refusal of a tree
without an index, and `PATH_REFUSED` of `worktreeRemove` for a dangling `.git` or `modules` link. Both delete less; the
lane decided them without asking.

## Minors

- m1 `doc/requirements/git-core.adoc:195-200` (GDR-CORE-15): says the left working tree must be removed with everything
  in it, but for the repository of a submodule; the release also refuses a tree without an index that holds any
  directory with a `.git` entry. PLAN-43, deliverable 4.
- m2 `W/WorktreeOperations.java:132-137`: the Javadoc of `worktreeRemove` does not say that a symbolic link counts
  wherever it leads; the one of the release does. PLAN-43, deliverable 4.
- m3 the two tests above. They stay in the record.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. No question asked.
- Reviews: a fresh review agent in the run (9 findings), CodeRabbit on `5dd950d2` (two in the review body, handled in
  `e26878bd`). `e26878bd` was seen by no reviewer. Sourcery did not review: its quota is used up until 2027-01-01.
- For the runbook (plan-marshall's): four sessions shared one machine and one CodeRabbit account; a native-image build
  of another session was killed for lack of memory; two plans predicted the same pull request number.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-35 and PLAN-41. It merged `main` for #256 and #259; no
  collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-42: `shipped`, `pr` = `#260`, `landing` = `landings/PLAN-42.md`; message archived; row and spec archived.
- The two majors of PLAN-40 (M1, M2) are closed.

## Follow-Ups

- PLAN-43, deliverable 4: m1 and m2.
