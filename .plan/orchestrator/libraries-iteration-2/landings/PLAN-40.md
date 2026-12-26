# Landing analysis: PLAN-40, the working trees of `git-core` hold what their documents claim

epic: libraries-iteration-2
workstream: WS-08
pr: #255

- Pull request: #255, merged through the merge queue as `5e1fbbf2` on 2026-12-26 15:24 UTC (head `7a57928a`, 26 files,
  +3184 / −137, one PR).
- Run: `/land-spec`, runbook lane `rb-40-working-trees-hold-their-claims`, Fable 5.2, effort not named, plugin
  0.1.2338. Landing message `rb-40-working-trees-hold-their-claims-001` (landing-check: complete except
  `total_tokens`, which the lane sends as `unknown`).
- Re-read at 2026-12-26 15:45 UTC, after the merge: 0 unresolved threads; on the merge commit `build (25)`,
  `build (27)`, `sonar-build`, `conclusion` and Scorecard pass. `review-gate` now counts 6 review-body findings, as the
  lane does, but 0 of them handled and `merge_allowed: false`: after the merge it no longer sees the lane's handling
  record, so the lane's `6 of 6` is not re-verified. Sonar: the analysed revision is the head `7a57928a`; the count is
  `undecidable` after the merge, so the lane's `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`W/` = `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`, `T/` the matching test package; at `5e1fbbf2`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A commit leaves nothing out silently and writes no null id (CORE-C-4, CORE-C-18) | shipped-as-specified | `W/JGitWorktreeOperations.java:1155-1158`, `W/ListedPaths.java:222`, `:282`; `T/CommitGitEntriesTest.java:162`, `:263` |
| 2 | A merge resolved to our side is concluded (CORE-C-7) | shipped-as-specified | `W/JGitWorktreeOperations.java:1059-1065`; `T/CommitConcludesMergeTest.java:151`, `:126`, `:180` |
| 3 | An addition leaves a way out and takes no branch in use (CORE-C-5, CORE-C-12) | shipped, with M1 and M2 | `W/AbandonedAddition.java`, `W/LinkedWorktrees.java:244`, `:482`; `T/CrashedAdditionTest.java:142`, `:381`, `:905`, `:942` |
| 4 | A removal deletes only what is gone or clean (CORE-C-6, CORE-C-9) | shipped-as-specified | `W/LinkedWorktrees.java:201`, `W/JGitWorktreeOperations.java:934-976`; `T/RemovalGuardsTest.java:117`, `:185` |
| 5 | The isolation keeps the global ignore file out (CORE-C-23) | shipped-as-specified | `HermeticGitConfigurationExtension.java:188`; `HermeticGitConfigurationTest.java:123` |
| 6 | Documents and the three corrections | shipped, with m5 | eight `*Fixed:* #255` lines; `git-core/doc/usage.adoc:535`; README rows `:166`, `:174`, `:177`, `:254`, `:275`; the line of CORE-A-8 |

All 26 files are explained. No file below the six other modules changed; `RepositoryReader.java` is unchanged.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. It reports one call of
`.plan/execute-script.py --help` against its instruction, output discarded, and no write. Verdict: **layer 1 sound,
the two JGit hypotheses not shown by reading; layer 2 implemented; layer 3 two majors, both in the release of a
crashed addition, and minors.** The orchestrator re-read M1 and M2 at their lines.

### Layer 1 — Specified

- The four OBSERVED claims held at the parent `cb837c2f`: checked, confirms.
- The two hypotheses on JGit 8.0.0: the lane cites the source; no sources jar is on the machine, so not shown by
  reading. The tests that settle them exist and pass in CI.

### Layer 2 — Implemented

- Every deliverable and readable Done-when traces to code and to a test that can fail, but for m3 and m4.
- The owner's answer on the release (delete what the rollback would) is implemented in `removeClaim`
  (`W/AbandonedAddition.java:160-181`).
- Run-only conditions are not shown by reading; CI is green on the merge commit.

### Layer 3 — Correct

- **M1 (major), `W/LinkedWorktrees.java:132`, `:672-677`.** `create` writes the `.git` file of the target through
  `<target>/.git.partial`. Input: the process ends after the write of the partial file and before the move, during
  the addition of a branch. The release removes the administration directory, the empty `.git` and the reservation,
  never `.git.partial`, and keeps the created directory as not empty. Effect: the release is `OK`, the same addition
  is `ALREADY_EXISTS`; the next commit of every change in the main tree takes `<target>/.git.partial`. Not among the
  leftovers the design names (`git-core/doc/design.adoc:1972`). No test.
- **M2 (major), `W/AbandonedAddition.java:121-137`.** The release checks `<admin>/modules` only, not the second case
  `worktreeRemove` checks (`W/JGitWorktreeOperations.java:948`, `:967-976`: a submodule of the index whose directory
  holds a `.git` entry). Input: an addition of a branch with a submodule ends after the checkout and before the
  unlock; a repository is cloned or created in the submodule directory; then the release. Effect: `removeTree` deletes
  that repository with the commits that exist only there, outcome `OK`. Against `doc/requirements/git-core.adoc:199`.
- Sound by reading: what the release may delete is confined (inside a canonical root that names this git directory,
  an administration directory locked `initializing` that names the target and is named back; `..`, a link at or above
  the target, another working tree at the path are kept; `deleteTree` follows no link); the record is parsed safely;
  every check precedes every deletion; `prunable` fails closed; the state files of every tree are read and an
  unreadable one ends the addition `FAILED`; the index is restored with stages and flags after a refusal; no empty
  commit in a cherry-pick, a revert or a rebase without merge heads; the root's own `.git` does not count for a
  listed path.
- Not shown by reading: whether JGit 8.0.0 reports `MERGING_RESOLVED` with a `MERGE_HEAD` of no bytes (then an empty
  commit of one parent, `W/JGitWorktreeOperations.java:1061`); whether git counts the branches of
  `rebase-merge/update-refs` as in use (`W/LinkedWorktrees.java:101`).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No raw broad catch or throw | conforms | none new in `git-core` and `git-testing` |
| Results for expected outcomes | conforms | `W/JGitWorktreeOperations.java:1451-1458` |
| Javadoc, `@NullMarked` | conforms | no new public type |
| A detail names no value or path | conforms | `W/JGitWorktreeOperations.java:180`, `:183`, `W/ListedPaths.java:117` |
| No test reads a document | conforms | none |
| JGit statements name 8.0.0 | conforms | Javadoc and report lines |
| Only the eight findings and the named rows marked | deviates | m5 |
| No dependency, `.github/project.yml`, the six other modules untouched | conforms | diff |

## Minors kept here

- m1 `W/AbandonedAddition.java:174`: `removeClaim` deletes an empty target without a `.git` when the record says
  `created`. Input: a reservation that outlived its addition, the tree removed, another program creates an empty
  directory there, then the release. No data lost. (PLAN-42 does not carry it.)
- m2 `W/LinkedWorktrees.java:569`: two concurrent releases of one reservation: the second is `FAILED` with a
  misleading class (`AccessDeniedException` of a missing path) and not `OK` or `NOT_FOUND`. In PLAN-42, deliverable 3.
- m3 `git-core/doc/design.adoc:1528`: "a state file that cannot be read ends the addition `FAILED`" cites three tests,
  none of which makes a state file unreadable. In PLAN-42, deliverable 3.
- m4 `T/CrashedAdditionTest.java:338`: the case target equals root cannot fail. In PLAN-42, deliverable 3.
- m5 `doc/quality-report/README.adoc:177`: the bullet also marks CORE-C-3 as fixed in #234; true, disclosed, not named
  by the spec.
- m6 `W/AbandonedAddition.java:111`: a record whose root lies below a directory the process may not search makes
  every release `FAILED`, so the reservation cannot be released through the library.
- The lane's residue: an addition at a commit leaves no reservation; a cherry-pick or revert resolved to `HEAD` stays
  `NOTHING_TO_COMMIT`; the low findings stay open, CORE-C-25 among them.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear.
- Reviews: CodeRabbit twice, eight threads and six body findings, all handled; it found five defects of the recovery
  the lane's own review had missed. `83a4aab4` and `7a57928a` were seen by no full review. Sourcery did not review.
- The owner answered two questions in the run (what the release deletes; the modified `.plan/marshal.json`).
- The lane took the account's CodeRabbit review of one hour from another session's pull request (#256).
- Executor 0.1.2338, lane 0.1.2339.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-37. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-40: `shipped`, `pr` = `#255`, `landing` = `landings/PLAN-40.md`, plan id
  `rb-40-working-trees-hold-their-claims`; message archived; row and spec archived.
- The landing-record defect extended (#255: the gate reads 0 of 6 handled after the merge).

## Follow-Ups

- **PLAN-42** (operator, 2026-12-26: "New fix plan for both"): M1 and M2, with m2, m3 and m4.
