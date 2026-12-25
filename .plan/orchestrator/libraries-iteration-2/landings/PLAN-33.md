# Landing analysis: PLAN-33, a commit of a working tree touches only that tree

epic: libraries-iteration-2
workstream: WS-08
pr: #234

- Pull request: #234, merged through the merge queue as `1f8415af` on 2026-12-25 15:04 UTC (head `3d086771`, 18 files,
  +1348 / −177, one PR).
- Run: `/land-spec`, runbook lane `rb-33-working-tree-commits`, Fable 5.2, effort not named. Landing message
  `rb-33-working-tree-commits-001` (landing-check: complete except `total_tokens`, which the lane sends as `unknown`).
- Re-read at 2026-12-25 15:14 UTC, after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`,
  `sonar-build` and `conclusion` pass. Sonar: 0 open issues on the pull request (re-read; hotspots not read). The gate counts
  0 review-body findings against the run's 4: the known parser gap, `undecidable` by the rule of the landing-payload
  spec, not a false claim. The progress file names the four (B1 to B4) with a disposition each.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`W/` = `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`, `T/` = the same package under `src/test`; at `1f8415af`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A sparse checkout keeps the files outside its cone (CORE-C-1) | shipped, with M1 and m2 open | `W/SparseEntries.java:62-156`, `W/JGitWorktreeOperations.java:1043-1060`, `W/ListedPaths.java:213-216`; `T/RepositoryStatesTest.java:205, 260, 276, 315, 336` |
| 2 | A linked tree of a `reftable` repository is refused (CORE-C-2) | shipped-as-specified | `W/JGitWorktreeOperations.java:1348-1366` and its callers; `T/RepositoryStatesTest.java:459, 484, 508` |
| 3 | A removed working tree is `NOT_A_REPOSITORY` (CORE-C-3) | shipped-as-specified | `W/JGitWorktreeOperations.java:1323-1336`; `T/RepositoryStatesTest.java:545, 583` |
| 4 | Documents | shipped, with m1 and m4 | requirements GDR-CORE-12, -13, -20; `git-core/doc/design.adoc:1258-1548`; `usage.adoc`; the three `*Fixed:*` lines and README rows |

Added beyond the spec, each explained by a deliverable: the Javadoc of `GitOutcome` (deliverables 1 to 3) and one line in
`doc/clients/pm-mcp-core.adoc` (deliverable 3, the bare root). Both lie outside the declared surface; neither collided
with PLAN-24. Added by the review: every index entry below a registered linked root stays as it was before the staging
(`unstageLinkedRoots`), which is where M2 lies.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), its own leaf because merged code is read one landing at a
time. By reading: no build, no test run, no write. The orchestrator re-read M1, M2, m1, m2, m4, m5 and the `throws`
deviation at their lines before recording them; the other rows are the leaf's.

- **Verdict:** layer 1 clean (two points not shown by reading); layer 2 findings (1 major, 1 minor); layer 3 findings
  (2 major, 6 minor).

### Layer 1 — Specified

| Claim | Verdict | Polarity | Evidence |
|---|---|---|---|
| 0: `commit` stages twice and does not look at the mark | checked | confirms | parent `95fb718e`, `JGitWorktreeOperations.java:925-926` |
| 1: `openRepository` calls `findGitDir` without `root/.git` | checked | confirms | parent, `:1191-1201` |
| 2: marked entries can be put back as `ListedPaths.stage` does | not shown by reading | none | `SparseEntries.java:62-84` follows the pattern; no source of JGit 8.0.0 on the machine, only its jar |
| 3: git is present where the tests run | not shown by reading | none | CI ran `build (25)` and `build (27)` green; the lane reports 14 run, 0 skipped |

**Layer 1 verdict:** clean. No verdict is persisted: the row is archived, and claims 2 and 3 already carry `unverifiable`.

### Layer 2 — Implemented

Every deliverable traces to code and to a test that can fail (table above). Two points:

- **The lane's residue statement is too wide** (part of M1): "a failure inside the call writes the index back" does not
  hold for a failure of the second `git.add()`.
- **m1:** the `*Fixed:*` line of CORE-C-1 (`doc/quality-report/git-core-worktrees.adoc:127`) names only the sparse index
  as left. The spec asks a finding fixed in part to say what is left; the interrupted or failed commit is missing.
- The lane gave no list of callers below a root for deliverable 3; there is none in main sources (info).
- The CORE-C-2 tests and the sparse tests skip by assumption without a suitable git (info).

**Layer 2 verdict:** findings — 2.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|---|---|---|---|---|
| **M1** | `W/JGitWorktreeOperations.java:1046-1055` | Sparse checkout; the first `git.add()` writes the index, then the second one throws (another process takes `index.lock`, a file cannot be read) | The `try` that puts back or restores starts after both adds, so nothing is restored: `FAILED`, and if the first add already dropped the marked entries the next commit of every change deletes every file outside the cone with `OK`. Whether the first add drops them is not shown by reading (JGit 8.0.0 bytecode suggests it). No test | major |
| **M2** | `W/JGitWorktreeOperations.java:1111-1138`, `W/LinkedWorktrees.java:158` | A stale registration of a linked tree (its directory deleted without a prune) inside the main tree, and the main tree later has files at that path | `LinkedWorktrees.list` includes prunable entries and `canonical` resolves a missing path, so every entry below the path is set back to the index before the staging: additions, changes and deletions there are left out with `OK` or `NOTHING_TO_COMMIT`. The parent code removed only a gitlink at the root. No test | major |
| m2 | `W/ListedPaths.java:213-218` | Sparse checkout, a symbolic link at a directory outside the cone, `commit` of that listed path | No entry at the path, so the mark check is skipped; the files below are committed as deleted, while a commit of every change refuses the same state | minor |
| m3 | `W/JGitWorktreeOperations.java:1133-1137` | Two registered roots, one inside the other | Entries added twice; an `IllegalStateException` of `DirCacheBuilder` would leave `commit` (not shown by reading) | minor |
| m4 | `git-core/doc/design.adoc:1505-1507` | — | Says the index is written back while another process holds `index.lock`; the restore takes the same lock (`ListedPaths.java:431`), so it fails too. The test fails one lock call only | minor |
| m5 | `T/RepositoryStatesTest.java:362-391` | — | The only failure test calls `SparseEntries.putBackOrRestore` directly; no test drives a failure through `commit` | minor |
| m6 | `git-core/doc/usage.adoc:510-518` | A present file marked `skip-worktree` by hand and edited | A commit of every change commits the edit while `worktreeStatus` reports nothing; in the design only, not in the limits | minor |
| m7 | `W/JGitWorktreeOperations.java:1048-1055` | `unstageLinkedRoots` fails for a linked tree outside the cone | Its files stay staged in the main index (not shown by reading) | minor |

**Layer 3 not shown by reading:** whether the first `git.add()` drops marked entries (M1); m3; m7; that each test failed before the fix.

**Layer 3 verdict:** findings — 2 major, 6 minor.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No broad catch or throw in main sources | conforms | `SparseEntries.java:104, 118, 127`, `JGitWorktreeOperations.java:1052` catch `IOException` |
| `throws Exception` on test methods only | deviates | `T/RepositoryStatesTest.java:179`, the helper `sparse`; the lane names it |
| Reads through `RepositoryReader` | conforms | the added code reads the index only |
| Null safety, Javadoc, one `LogRecord` holder, license headers, no dependency | conforms | no new public type; no POM in the diff |
| No test verifies a document; current state only | conforms | — |
| Statements are accurate | deviates | m4 |
| A finding fixed in part says what is left | deviates | m1 |
| `.github/project.yml` untouched | conforms | not in the diff |

The leaf itself called `.plan/execute-script.py --help` once, against its read-only instruction; the call failed and ran no script.

## Minors kept here (no deliverable)

m1 to m7 above, with the `throws Exception` of the helper `sparse`. Under `consolidating` they stay in this record. m1, m4 and m5
lie at the places M1 rewrites; a plan that fixes M1 may fix them there.

## Metrics and Anomalies

- Tokens: unknown (the lane measures none).
- Duration: setup to merge within 2026-12-25; about two hours of it waiting for build slots among five sessions.
- Anomalies: the last two pushes (`95838b4e`, `3d086771`) had no local build, CI built both. No reviewer reviewed
  `b37d61a5`, `bacf4ce9`, `95838b4e` and `3d086771` in full: CodeRabbit reviewed `885794d6`, reached its limit and confirmed the
  fixes in the threads. M2 lies in `b37d61a5`. Executor skew in the last number only.

## Routing and Merge Behavior

- Review: CodeRabbit, 2 threads and 4 body findings, all handled (progress file). Sourcery skipped.
- CI/merge: green on Java 25 and 27, merge queue, one merge of `main` (#235, the runbook file only), no conflict.
- Halt-answer provenance: none; the run asked no question.
- Sonar: 0 claimed, 0 re-read.
- Parallelization: ran beside PLAN-24, sharing `AGENTS.md` only; no collision observed (PLAN-24 has no commit yet).

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `#234`
- [x] row `landing` stamped `landings/PLAN-33.md`
- [x] row `plan_marshall_plan_id` is `rb-33-working-tree-commits`
- [x] epic.md: Open Defect "three on working trees" retired; M1 and M2 added; queue annotation
- [x] inbox message archived, pair archived, view regenerated, anchor updated

## Follow-Ups

Routing by `standards/plan-profiles/consolidating.md`: M1 and M2 are majors and become deliverables on the operator's word.
No open staged plan fits (PLAN-34 and PLAN-35 hold six deliverables each and lie in `git-store` and `git-forms`), so the
proposal is a new plan in the package `worktrees`. The minors stay here.
