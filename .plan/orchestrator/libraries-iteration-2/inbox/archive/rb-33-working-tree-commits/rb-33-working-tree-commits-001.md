envelope_version=1
sender_type=plan
sender_id=rb-33-working-tree-commits
epic=libraries-iteration-2
kind=landing
created=2026-12-25T15:12:09Z

```landing-facts
schema=landing-facts/1
plan_id=rb-33-working-tree-commits
epic=libraries-iteration-2
pr=#234
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2317
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# PLAN-33: a commit of a working tree touches only that tree

## Deliverables

Pull request #234, merged through the merge queue as `1f8415af`. Final head `3d086771`: checks green on Java 25 and
27, Sonar 0 open with the quality gate `OK` (new coverage 95.0 %).

1. **CORE-C-1, sparse checkout: done.** JGit 8.0.0 `AddCommand.call` (`api/AddCommand.java:259-265`) drops an entry
   whose file is absent when deletions are staged, whatever its `skip-worktree` mark says. `SparseEntries` puts the
   dropped marked entries back after the staging. An unchanged sparse tree is `NOTHING_TO_COMMIT`; a listed path with
   the mark is `PATH_REFUSED` (`outside the sparse checkout`).
2. **CORE-C-2, `reftable`: done.** Every operation with the root of a linked tree, `worktreeAdd` and the removal of a
   linked tree are `REFUSED_BY_POLICY` (`a linked working tree of a reftable repository`). The main tree works.
3. **CORE-C-3, removed tree: done.** Every operation requires `root/.git` and searches no parent: without it
   `NOT_A_REPOSITORY`, not inspectable `FAILED`.
4. **Documents: done.** Requirements GDR-CORE-12, -13, -20; design; limits of `usage.adoc` (sparse checkout, sparse
   index, `reftable`); Javadoc of `WorktreeOperations`, `JGitWorktreeOperations`, `GitOutcome`; `AGENTS.md`;
   `doc/clients/pm-mcp-core.adoc` (one line on the bare root); the `*Fixed:*` lines and the three README rows of the
   quality report.

Tests: `RepositoryStatesTest` (14 tests). Before the fix 9 of its first 11 failed as the report describes. CI ran it
on Java 25 and 27 with none skipped.

## Hypotheses

- **Entries can be put back as `ListedPaths.stage` does: confirmed, with one refused state.** A staged file where a
  marked entry needs a directory, or a staged file below the path at which a marked entry is a file, cannot be in one
  index with it: `PATH_REFUSED`, the index written back as it was (`SparseEntries.java`, `collides`).
- **A git binary is present where the tests run: confirmed** for the local machine (git 2.56.1) and for CI (0 skipped
  on both Java versions). Without one the sparse and `reftable` tests skip by a JUnit assumption.
- **Callers that pass a directory below a root on purpose:** none in main sources; four tests passed a bare
  repository as root and were changed.

## Findings

- A sparse index (`--sparse-index`) cannot be read by JGit 8.0.0: `commit` is `FAILED CorruptObjectException`,
  `worktreeStatus` `FAILED JGitInternalException`, nothing written. Named in the limits.
- Found through the review, not a named finding, fixed because it breaks the plan's objective: a linked working tree
  at a directory the sparse checkout leaves out had its files staged into the main tree and committed there (JGit
  stages no gitlink where the index holds entries below the directory). Every entry below a registered linked root
  now stays as the index held it before the staging (`linkedTreeOutsideTheConeDoesNotRefuse`).
- `JGitRepositoryOperations.java:1413` still uses `findGitDir`; outside the package and the spec, not touched.

## Decisions taken without asking

- **A bare repository as root is `NOT_A_REPOSITORY` for every operation** (before: `PATH_REFUSED` for `worktreeAdd`,
  `FAILED` for the others). The spec asks for `root/.git` without a parent search; four tests were adapted.
- **`reftable`:** the outcome is `REFUSED_BY_POLICY`; `worktreeRemove` of a linked tree is refused too, also for one
  git made; `worktreeList` with the main root lists linked trees without branch and `HEAD`.
- **A listed path with the sparse mark is refused also when its file is present.**
- **The interrupted commit is accepted as residue** (see Residue); CodeRabbit asked for a fix or an explicit
  acceptance.
- **`sparse` keeps `throws Exception`** (review finding): it calls shared fixtures of two older test classes that
  declare it.
- **Local gate after the last two pushes.** The third `verify -Ppre-commit` was green and rewrote whitespace on one
  import line; that commit, the merge of `main` (#235, the runbook file only) and the last commit `3d086771`
  (two documents and one test assertion) were pushed without a further local build, because other sessions held the
  machine. CI built each head on Java 25 and 27.
- **Commits no reviewer reviewed in full:** `b37d61a5`, `bacf4ce9`, `95838b4e`, `3d086771`. CodeRabbit's review is of
  `885794d6`; it then reached its review limit and verified the fixes in the threads and in a comment at `3d086771`.
- **Executor skew:** executor 0.1.2312 against lane 0.1.2317 at the start, 0.1.2317 against 0.1.2318 at the end; a
  difference in the last number only, continued.
- The quality report cited #234 before the pull request existed (the next free number); it matched.
- Test helper `InstalledGit` runs git without the host's configuration; `GitWorktreeListCompatibilityTest` uses it.

## Questions asked

None. The inbox was empty at every read.

## Residue

- **Interrupted commit in a sparse checkout.** The staging and the put-back are two writes of the index, since
  `AddCommand` releases the lock with its own write. A failure inside the call writes the index back. A process that
  ends between the two writes, or a write-back that fails too, leaves the index without the entries outside the cone,
  and the next commit of every change deletes their files. Documented in the design (GDR-CORE-13) and the limits. A
  fix needs either a staging that does not go through `AddCommand` or state kept in the git directory: a follow-up.
- `worktreeStatus` reports a present file outside the cone as clean while a commit of every change stages it and
  drops its mark; documented, no test.
- Sourcery skipped the pull request; it is optional.
- Runbook: about two hours of this run were waiting for build slots among five sessions on one machine.
