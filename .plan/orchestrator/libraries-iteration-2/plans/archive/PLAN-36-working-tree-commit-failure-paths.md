# PLAN-36: A failed or stale state loses no file in a commit of a working tree

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The reading of the merged PLAN-33 (#234, `1f8415af`) found two defects of severity major in the package `worktrees` of `git-core`
(`landings/PLAN-33.md`, M1 and M2, in the epic's ledger). Each lets a commit of every change lose or leave out files with a
success outcome, which is what PLAN-33 set out to end. After this plan a failure while staging leaves the index as it was before
the call, and a registration of a linked working tree whose directory is gone hides no change of the main tree.

## Deliverables

1. **A failure while staging leaves the index as it was** (M1). `stageEveryChange` (`JGitWorktreeOperations.java:1043-1060`) calls
   `git.add()` twice before the `try` that puts the entries outside a sparse checkout back or restores the index. When the second
   call throws after the first one wrote the index, nothing is restored, and the next commit of every change may commit the
   deletion of every file outside the sparse checkout. Every failure after the first write of the index, of either `git.add()`
   and of the put-back, writes the index back as it was before the call, by its specific exception types. Check `AddCommand` in
   the source of JGit 8.0.0 and name the version: say whether the first call already drops the marked entries, and whether the
   second call is needed at all. A test drives each failure through `commit`, not through `SparseEntries` alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A stale registration of a linked working tree hides no change** (M2). `unstageLinkedRoots` (`JGitWorktreeOperations.java:1111-1138`)
   takes every root `LinkedWorktrees.list` returns, prunable ones included (`LinkedWorktrees.java:158`), and sets every index entry
   below such a root back to the index before the staging. With a registration whose directory was deleted without a prune, files
   the main tree has at that path are left out of the commit with `OK` or `NOTHING_TO_COMMIT`. Only a root that is a linked
   working tree now, with its `.git` entry, is kept apart; below every other registered path the main tree's changes are
   committed. Two registered roots, one inside the other, end in a result and in no unchecked exception.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Documents.** `git-core/doc/design.adoc` (GDR-CORE-13: what is written back and when; the sentence on a held `index.lock`
   at :1505-1507 is wrong, since the restore takes the same lock), the limits of `git-core/doc/usage.adoc`, the Javadoc of the
   changed members, `AGENTS.md` where it is affected, and the quality report: the `*Fixed:*` line of CORE-C-1 says what is left.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. The line `*Fixed:*` of CORE-C-1 names this pull request beside #234 and says what is left; the text of the finding
  and the counts of the review stay. No other finding is marked.
- Only the two defects named here are fixed. A minor of `landings/PLAN-33.md` is fixed when this plan rewrites the very same place
  anyway (m1, m3, m4, m5 lie there); every other one stays.
- Each fix starts with a test that asserts the right behaviour and fails before the fix.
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
- A test makes the second staging call fail in a sparse checkout, through `commit`; the outcome is `FAILED`, the index equals the
  index before the call, and a following commit of every change is `NOTHING_TO_COMMIT` with every file outside the sparse
  checkout still in `HEAD`. The test failed before the fix, or the landing says why the state cannot occur and names the JGit source.
- A test registers a linked working tree inside the main tree, deletes its directory without a prune, creates and changes files of
  the main tree at that path, and commits every change; the commit holds them.
- A test with one registered root inside another commits and ends in a result.
- The line `*Fixed:*` of CORE-C-1 in the quality report says what is left.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `stageEveryChange` calls `git.add()` twice before its `try` (`JGitWorktreeOperations.java:1046-1048`), at `1f8415af`.
  - verdict: corroborated | checked_at: 1f8415af | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: re-read at 1f8415af: JGitWorktreeOperations.java:1046-1048, both adds before the try.
- OBSERVED: `LinkedWorktrees.list` returns prunable registrations (`LinkedWorktrees.java:119-136, 158`) and `unstageLinkedRoots` uses
  every one of them (`JGitWorktreeOperations.java:1113-1119`), at `1f8415af`.
  - verdict: corroborated | checked_at: 1f8415af | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: re-read at 1f8415af: LinkedWorktrees.java:119-136 and 158; JGitWorktreeOperations.java:1113-1119.
- HYPOTHESIS: the first `git.add()` of JGit 8.0.0 already drops the entries marked skip-worktree; confirm at the source of
  `AddCommand`.
  - verdict: unverifiable | checked_at: 1f8415af | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run settles it at AddCommand.
- HYPOTHESIS: `DirCacheBuilder` throws `IllegalStateException` for an entry added twice; confirm at the source of JGit 8.0.0.
  - verdict: unverifiable | checked_at: 1f8415af | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run settles it at DirCacheBuilder.

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/quality-report/git-core-worktrees.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-33
- May run beside PLAN-24, which does not touch `git-core`; they share `AGENTS.md`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-36-working-tree-commit-failure-paths.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
