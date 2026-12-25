# Landing analysis: PLAN-36, a failed or stale state loses no file in a commit of a working tree

epic: libraries-iteration-2
workstream: WS-08
pr: #243

- Pull request: #243, merged through the merge queue as `e939632e` on 2026-12-25 (head `0854d9dd`, 10 files, +427 / −125,
  one PR).
- Run: `/land-spec`, runbook lane `rb-36-working-tree-commit-failure-paths`, Fable 5.2, effort not named, plugin 0.1.2319.
  Landing message `rb-36-working-tree-commit-failure-paths-001` (landing-check: complete except `total_tokens`, which the
  lane sends as `unknown`).
- Re-read at 2026-12-25 21:44 UTC, after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`,
  `build (27)`, `sonar-build` and `conclusion` pass. Sonar: quality gate `OK`, the issue search lists 0 issues on the
  pull request (hotspots not read). The gate counts 0 review-body findings against the run's 3: the known parser gap,
  `undecidable` by the rule of the landing-payload spec, not a false claim; the lane says so itself.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`J` = `git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java`, `RST` =
`git-core/src/test/java/de/cuioss/git/document/core/worktrees/RepositoryStatesTest.java`; at `e939632e`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A failure while staging leaves the index as it was (M1 of landings/PLAN-33.md) | shipped-as-specified, with m1 and m2 | `J:1055-1093`: one `try` around both adds, the second read of the roots, the unstaging and the put-back; `restoreAfter`. `RST:404-521`: the failure is driven through `commit` by a listener on the index writes |
| 2 | A stale registration hides no change (M2) | shipped-as-specified, with m3, m4 and m5 | `J:1180-1207`: `.git` entry, `outermost`, the union of two reads; `RST:549-640` |
| 3 | Documents | shipped, with m2 and m3 | `git-core/doc/design.adoc:1480-1515`, `usage.adoc:506-521`, the Javadoc, `AGENTS.md`, the `*Fixed:*` line of CORE-C-1 (`doc/quality-report/git-core-worktrees.adoc:127`) |

Beyond the spec's list: two requirement statements in `doc/requirements/git-core.adoc:151-153` (the file is in the
declared surface; the pull request body discloses them).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. It reports that it changed
nothing and opened no ledger file, and that it used four commands outside the allowed set (an `ls` of the Maven
repository, an empty `python3` call, `sed` pipes on `git show`, and two tree-wide `git diff -G` searches that printed
ledger file names without content). Verdict: **layer 1 sound, two hypotheses not shown by reading; layer 2
implemented, one test gap; layer 3 no blocker, no major by the orchestrator's reading (the leaf rates one point major),
five minors.** The orchestrator re-read the leaf's major (m3 below) and the requirement sentence (m2) at their lines.

### Layer 1 — Specified

- C0 (both `git.add()` calls before the `try`) and C1 (prunable registrations used) held at `3bba92e3`: checked,
  confirms. Already `corroborated`.
- H1 (the first `git.add()` of JGit 8.0.0 drops the entries marked skip-worktree) and H2 (`DirCacheBuilder` throws for an
  entry added twice): the lane names `AddCommand.java:194-199, 259-265` and `DirCacheBuilder.java:196-249` of JGit
  8.0.0.202612020050-r. The leaf found no source jar and could not check them: not shown by reading. The settled
  `unverifiable` stands.
- The four Done-when conditions are consistent with the code.

### Layer 2 — Implemented

- Every deliverable and Done-when condition traces to code and to a test that can fail. By reading, the three failure
  tests would fail on the code before the fix; no failing run was seen.
- **Test gap (m1):** with a successful write-back, only `JGitInternalException` is driven through the catch at
  `J:1072-1074`. The removed test of a put-back that fails with an I/O failure was that case; dropping `IOException` from
  the catch would fail none of the new tests. The failure of the second read of the roots and the write-back of
  `REFUSED_BY_POLICY` have no test.
- `lockedIndexIsNotWrittenBack` (`RST:497-521`) passes with and without the fix; it pins the residue, as the pull request
  body says.

### Layer 3 — Correct

- No blocker and no new path that loses a file beyond the documented residues.
- Sound by reading: the snapshot is read before the first write; the five exception types `commit` answers are caught,
  no broad catch; a failed write-back is suppressed into the original failure; the prefix tests are safe at segment
  boundaries; the main root and roots outside the tree are excluded; a refused capability maps to `REFUSED_BY_POLICY`
  (`J:1543-1550`); nothing names the members removed from `SparseEntries`.
- Not shown by reading: case-insensitive file systems; an index that holds a gitlink at a stale path whose directory is
  recreated without `.git`; the unchecked exceptions `AddCommand` can raise.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| Only the two defects are fixed | conforms | the 10 files; the second add is kept |
| Each fix starts with a failing test | not shown by reading | no red run seen |
| No raw broad catch or throw | conforms | `J:1072-1073`, `:1090` |
| Results for expected outcomes | conforms | no new throwing path |
| Reads through `RepositoryReader` | conforms | no new read |
| GDR-NFR-3 | conforms | no new detail |
| No test reads a document | conforms | the new tests read their own working trees |
| Only the `*Fixed:*` line changes in the report | conforms | diff |
| Documents state what the code does | deviates | m3 |
| GDR-CORE-13 as written | deviates | m2 |

## Minors kept here (no deliverable)

- m1: the test gap above (`J:1072-1074`).
- m2 `doc/requirements/git-core.adoc:151`: "a commit of every change whose staging fails must leave the index as it was"
  is unconditional. With `index.lock` held after the first write, a process that ends, or a propagating unchecked
  exception it does not, and the next commit deletes the files outside the sparse checkout. Design, usage, Javadoc and
  the report state that residue; the requirement does not. Re-read.
- m3 `git-core/doc/usage.adoc:510-512` with `J:1184`: "the files a removal in progress leaves below a root are left out
  of the commit" holds only while the `.git` entry was there at one of the two reads. When a removal of a linked tree
  already deleted its `.git` file, or failed part-way (`LinkedWorktrees.java:181-182` deletes the tree before the
  registration), the root no longer counts and its leftover files are committed on the main branch with `OK`. The code
  follows deliverable 2 as the spec wrote it, and a plain `git add` of the main tree stages such files too; the sentence
  is wrong for that case. **The leaf rates this major; the orchestrator records it as minor**, since the behaviour is the
  specified one and only the sentence is false. Re-read. **Decided 2026-12-25 (operator, handle-open (12)): minor; the sentence is corrected in the plan for the medium
  findings of `git-core-worktrees.adoc`.**
- m4 `J:1184`: any `.git` entry counts, with no check that it points back to the registration (`J:920` does check). A
  clone, a `git init` or a submodule at a stale registered path is kept apart like a linked tree, and changes to entries
  the main index holds below it are not committed, with `OK` or `NOTHING_TO_COMMIT`. The lane disclosed it (F3).
- m5 `J:1025`: where `HEAD` holds a gitlink at exactly such a path, the commit drops it with `OK`. Older than the plan.
- info `J:1072-1074`: `restoreAfter` writes the snapshot back even when the failing step wrote nothing, so a write of
  another process is overwritten; inside the documented precondition of exclusive use. An uninspectable `.git` entry of
  a registered root ends the commit `FAILED` (`design.adoc:1495-1497` names only unresolvable segments). A failure of
  `CommitCommand` after a good staging leaves the index staged (the lane's F9).
- The lane's residue: a linked working tree added and removed during a commit of every change is committed as a gitlink
  (a documented limit); F5 (naming), F10 (`java:S1192` candidates in `RepositoryStatesTest`).

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: setup, implement, build-gate, self-review (clear), pr, reviews, merge: all done.
- Reviews: CodeRabbit, one review body of 3 findings and one inline thread, all handled; Sourcery did not review (its
  allowance was used up).
- `0854d9dd` (two `.adoc` files) was merged without a local run of the quality gate; the gate ran on its parent and CI
  on the head. No formal review of that commit.
- `wait-for-queue-settle` answered `settle: merged` with `pr_state: open` and no merge commit for a moment.
- The skills and personas of the deliverables were loaded after the first code was written.
- Build slots were shared with two other sessions; waits of 5 to 22 minutes per build.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-24; only `AGENTS.md` was shared.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-36: `shipped`, `pr` = `#243`, `landing` = `landings/PLAN-36.md`, plan id
  `rb-36-working-tree-commit-failure-paths`; message archived; row and spec archived.
- The Open Defect on M1 and M2 of landings/PLAN-33.md is closed and relocated to `history.md`.
- The landing-record defect extended (#243: 3).

## Follow-Ups

- None planned: the findings are minors, and the profile stages no closeout of a closeout. m3 is the one point where the
  leaf and the orchestrator differ; the operator may decide otherwise.
