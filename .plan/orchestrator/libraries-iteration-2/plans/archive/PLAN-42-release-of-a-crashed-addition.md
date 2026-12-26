# PLAN-42: The release of a crashed addition removes what it left and nothing else

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two defects the analysis of the merged PLAN-40 (#255, `5e1fbbf2`) found in `releaseBranchReservation` of `git-core`, by reading
(`landings/PLAN-40.md` M1 and M2 in the epic's ledger), with three small points of the same place (m2, m3, m4). The operator
decided on 2026-12-26 to fix both in a plan of their own. After this plan a release that answers `OK` lets the same addition run
again, and it deletes no repository that `worktreeRemove` would refuse to delete.

## Deliverables

1. **A release removes the partial `.git` file of the target** (M1). `LinkedWorktrees.create` writes the `.git` file of the target
   through `<target>/.git.partial` (`LinkedWorktrees.java:132`, `:672-677`). A process that ends after that write and before the
   move leaves the partial file: the release removes the administration directory, the empty `.git` and the reservation, keeps the
   created directory as not empty and answers `OK`, and the same addition is `ALREADY_EXISTS`; a commit of every change in the
   main tree takes the file. The release removes a partial `.git` file of the claimed target under the guards it applies to the
   claim itself, so the created directory is then empty and removed. Decide by reading whether the target's `.git` needs a partial
   file at all, or whether the claim (the empty `.git`) is written in place; either way no state of a crashed addition of a
   branch is left that the release answers `OK` for and the addition `ALREADY_EXISTS`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A release refuses what a removal refuses** (M2). `AbandonedAddition.remove` checks `<admin>/modules` only
   (`AbandonedAddition.java:121-137`); `worktreeRemove` also refuses a working tree whose index holds a submodule whose directory
   holds a `.git` entry (`JGitWorktreeOperations.java:948`, `:967-976`). An addition of a branch with a submodule that ends after
   the checkout and before the unlock, followed by a clone or an `init` in the submodule directory, is released with that
   repository deleted, outcome `OK`. The release applies the same rule as the removal, before it removes anything, and answers
   `PATH_REFUSED` with the detail of the removal. An index of the unfinished working tree that cannot be read ends the release
   `FAILED`, nothing removed. One rule serves both callers; no copy.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Three small points of the same place.** (a) Two concurrent releases of one reservation that left an administration
   directory: the second runs `requireRemovable` on a directory that is gone and is `FAILED` with the class of an access failure
   (`LinkedWorktrees.java:569`); it answers what a release of a reservation that is gone answers. (b) `git-core/doc/design.adoc`
   says a state file that cannot be read ends the addition `FAILED` and cites three tests of `CrashedAdditionTest`, none of which
   makes a state file unreadable: add the test, on a file system where permissions deny access, and cite it. (c) The case
   "target equals root" of `CrashedAdditionTest` (`:338`) cannot fail, because the tree is the same with and without the guard:
   make it a case that fails without the guard, or drop it and say in the design why the guard cannot be observed.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents.** `git-core/doc/design.adoc` (GDR-CORE-15: what a release removes and refuses, the list of what is left to be
   removed by hand), `git-core/doc/usage.adoc` where its limits name the release, `doc/requirements/git-core.adoc` only where a
   rule changes, the Javadoc of `WorktreeOperations.releaseBranchReservation` and of the changed members, `AGENTS.md` where it is
   affected, and the `*Fixed:*` line of CORE-C-5 in `doc/quality-report/git-core-worktrees.adoc` where what is left changes.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **The release deletes less, never more.** No change of this plan lets `releaseBranchReservation` delete a path it does not
  delete at `5e1fbbf2`, but for the partial `.git` file of deliverable 1. The owner's answer of 2026-12-26 stands: the release
  deletes what the rollback would (the empty `.git` file; the directory only when the addition created it and it is then empty).
- **No source, test or document below `git-store/`, `git-forms/`, `git-directory/`, `git-timestamp/`, `git-messaging/` or
  `git-messaging-inbox/` is changed**, `RepositoryReader.java` is not changed, and `doc/quality-report/README.adoc` is not changed:
  PLAN-37 and PLAN-41 run beside this plan.
- Only what the deliverables name is changed. A low finding of the quality report is fixed when this plan rewrites the very same
  place anyway and is then marked (operator, 2026-12-25).
- Each fix in code starts with a test that asserts the right behaviour and fails before the fix.
- Statements about JGit are checked against the source or documentation of JGit 8.0.0, and the version is named.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued. The self-review of a change to recovery code asks for a repeated call, a successor at the same
  place and an entry that cannot be inspected (the lane of PLAN-40, _Residue_).
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test leaves the state of an addition of a branch that ended between the write of the target's partial `.git` file and its
  move (or shows that no such state exists any more), releases the reservation and adds the same branch at the same path again:
  `OK`, and no file of the first addition is left in the target. It fails at `5e1fbbf2`.
- A test ends an addition of a branch with a submodule after the checkout, creates a repository with a commit in the submodule
  directory and releases the reservation: `PATH_REFUSED`, the repository and its commit are kept, nothing is removed. It fails at
  `5e1fbbf2`.
- A test releases one reservation that left an administration directory twice, the second call after the first removed it: the
  second answers what a release of a missing reservation answers, not `FAILED`.
- A test makes a state file of a rebase unreadable and adds a working tree: `FAILED`, nothing left; the design cites it.
- No test of `CrashedAdditionTest` passes with and without the guard it names.
- `git diff --stat origin/main` names no file below `git-store/`, `git-forms/`, `git-directory/`, `git-timestamp/`,
  `git-messaging/` or `git-messaging-inbox/`, and not `doc/quality-report/README.adoc`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `LinkedWorktrees.create` writes the `.git` file of the target through `write`, which writes a partial file and moves it (`LinkedWorktrees.java:132`, `:672-677`), and the release deletes a partial file of the reservation only (`:434`, `:613`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 5e1fbbf2: LinkedWorktrees.java:132, :672-677; partialOf(reservation) at :434, :613 only
- OBSERVED: `AbandonedAddition.remove` checks `modules` in each administration directory and no submodule of the index (`AbandonedAddition.java:121-137`), while `worktreeRemove` calls `holdsSubmoduleRepository` (`JGitWorktreeOperations.java:948`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 5e1fbbf2: AbandonedAddition.java:121-137; JGitWorktreeOperations.java:948, :967-976
- HYPOTHESIS: the index of an unfinished working tree can be read for the submodule rule without opening it as a repository in a way the lock `initializing` or a missing `HEAD` prevents; confirm in the source of JGit 8.0.0 and by the test.
  - verdict: corroborated | checked_at: 23bd5ef4 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: JGitWorktreeOperations.java:988 reads admin/index with DirCache.read; CrashedAdditionTest.java:1092 on a locked tree

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/quality-report/git-core-worktrees.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-40
- May run beside PLAN-37 and PLAN-41; with each it shares `AGENTS.md` alone.
- Overlaps with: PLAN-35 (the tests and documents of `git-core`, `doc/requirements/`); never beside it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-42-release-of-a-crashed-addition.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
