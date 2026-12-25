# PLAN-33: A commit of a working tree touches only that tree

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Three findings of severity high of the quality report (`doc/quality-report/git-core-worktrees.adoc`, reviewed at `7169aa74`) concern the
package `worktrees` of `git-core`: a commit can delete files nobody touched, move the branch of another tree, or take over another
tree's changes, each with the outcome `OK`. After this plan each case either does the right thing or is refused before anything is
written.

## Deliverables

1. **A sparse checkout keeps the files outside its cone** (CORE-C-1). `commit` of every change stages with `git.add()` twice
   (`JGitWorktreeOperations.java:924-927`); JGit's `AddCommand` drops index entries that are marked as deliberately absent
   (skip-worktree), so the commit deletes them, also on an unchanged tree. Every marked entry whose file is absent is put back after
   the staging, as `ListedPaths.stage` does for unlisted entries; a clean sparse tree is `NOTHING_TO_COMMIT`. A listed path outside the
   cone is refused and never committed as a deletion. Check `AddCommand` in the source of JGit 8.0.0 and name the version. If
   entries cannot be put back safely, refuse the sparse checkout instead and say so in the landing.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A linked tree of a `reftable` repository is refused** (CORE-C-2). JGit reads the `HEAD` of the main tree there, so a commit in the
   linked tree moves the main tree's branch, and `LinkedWorktrees.create` (:86-103) writes a `HEAD` that git does not read. Every
   operation on a linked tree of such a repository, `worktreeAdd` included, is refused with a detail of its own; the main tree
   works as before.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An operation on a removed working tree is `NOT_A_REPOSITORY`** (CORE-C-3). `openRepository` (:1191-1202) lets JGit search the parent
   directories when `root/.git` is absent, and a linked tree lies inside the main one, so the call runs on the main repository. The
   package requires `root/.git` and searches no parent; a denied access is `FAILED`, not absence. First list the callers inside
   this repository and its fixtures that pass a directory below a root on purpose.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents.** GDR-CORE requirements on working trees, `git-core/doc/design.adoc`, the limits of `git-core/doc/usage.adoc` (sparse
   checkout, sparse index, `reftable`), the Javadoc of `WorktreeOperations`, `AGENTS.md` where it is affected, and the quality report.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. In `README.adoc` the row of the finding in _The Findings That Matter
  Most_ names the pull request too. A finding fixed in part says what is left. No other finding is marked.
- Only the findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway;
  every other one stays for a later plan (operator, 2026-12-25).
- Each fix starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in the
  repository; the evidence of each finding says what they did.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every finding named in the deliverables has a test that failed before the fix, and its line `*Fixed:*` in the quality report.
- A test commits one edit in a sparse checkout and finds every file outside the cone in the commit; an unchanged sparse tree is
  `NOTHING_TO_COMMIT`; a listed path outside the cone deletes nothing.
- A test calls each operation on a linked tree of a `reftable` repository, one made by git and one asked of `worktreeAdd`; each is
  refused, and no branch moves.
- A test removes a linked tree and then calls `commit`, `worktreeStatus`, `worktreeList` and `releaseBranchReservation` with its
  root; each is `NOT_A_REPOSITORY`, and the main tree's uncommitted file and branch are untouched.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `commit` without paths calls `git.add().addFilepattern(".")` with and without update and does not look at the mark
  (`JGitWorktreeOperations.java:924-927`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: JGitWorktreeOperations.java:924-927.
- OBSERVED: `openRepository` calls `findGitDir(root)` when `root/.git` does not exist (`JGitWorktreeOperations.java:1191-1202`), at
  `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: JGitWorktreeOperations.java:1191-1202, findGitDir.
- HYPOTHESIS: marked entries can be put back after the staging as `ListedPaths.stage` does it; confirm at `ListedPaths` and JGit 8.0.0.
  - verdict: unverifiable | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: the run settles it at ListedPaths and JGit 8.0.0.
- HYPOTHESIS: git is present where the tests run, to make sparse and `reftable` repositories; confirm at the existing tests, else
  build the state through JGit.
  - verdict: unverifiable | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: the run settles it at the existing tests.

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/quality-report/git-core-worktrees.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-31
- May run beside PLAN-24, which does not touch `git-core`; they share `AGENTS.md`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-33-working-tree-commits.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
