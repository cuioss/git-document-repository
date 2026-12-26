# PLAN-40: The working trees of `git-core` hold what their documents claim

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The eight findings of severity medium in `doc/quality-report/git-core-worktrees.adoc` (reviewed at `7169aa74`), grouped by cause:
what a commit of a working tree takes along, when a merge is concluded, what an addition leaves and reserves, what a removal may
delete, and what the test isolation lets through. The three high findings of that file are fixed (#234, #243). The sources changed
since the review (#229, #234, #243), so the lines the report names have moved: each place is found again by the member the finding
names. After this plan each claim the report quotes is true, or the document says what holds.

## Deliverables

1. **A commit of a working tree leaves nothing out silently and writes no null id** (CORE-C-4, CORE-C-18). A directory with a
   `.git` entry JGit cannot read a commit from (an empty `.git` file an interrupted `worktreeAdd` leaves, a linked tree whose
   administration was pruned, a nested repository without a commit) is staged as a submodule with the null id, and the commit is
   `OK`. A listed path below a directory with a `.git` entry is neither staged nor refused, and the call is `OK` with the other
   paths. Refuse a commit whose staged index holds a submodule entry with the null id and write the index back as it was; refuse a
   listed path that has a parent directory with a `.git` entry as `PATH_REFUSED`, before anything is staged, with a detail naming
   its place in the list. The rule of #243 for a stale registration stays: where it and this deliverable meet (any `.git` entry
   counts as a linked tree, `landings/PLAN-36.md` m4 in the epic's ledger), the design says which holds.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A merge resolved to our side is concluded** (CORE-C-7). When every conflict is resolved to the content of `HEAD`, the staged
   tree equals `HEAD`, the commit is created with `setAllowEmpty(false)` and ends `NOTHING_TO_COMMIT`, and the conflict entries are
   written back, on every retry. A commit of every change in a repository that holds merge heads allows an unchanged tree and
   concludes the merge with its parents. A commit of listed paths during a merge keeps its present answer; the design says so.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An addition leaves a way out and takes no branch that is in use** (CORE-C-5, CORE-C-12). An addition claims its directory
   before it reserves the branch, so a crash that leaves a reservation leaves the directory with an empty `.git` too, and after
   `releaseBranchReservation` the same addition is `ALREADY_EXISTS`; a crash during the checkout leaves a registered tree with the
   library's own lock, the branch stays `BRANCH_CHECKED_OUT`, and `worktreeRemove` is `WORKTREE_LOCKED`. The release also removes
   what an addition of that branch left: the tree with the library's own lock text and the claimed directory. `checkedOut` compares
   the `HEAD` of every tree only, so a branch that is being rebased or bisected is added a second time: it also reads
   `rebase-merge/head-name`, `rebase-apply/head-name` and `BISECT_START` of every working tree. **Question to the owner, before
   the release is changed:** whether `releaseBranchReservation` may delete the claimed directory when it holds nothing but the
   `.git` file, or only names it in its detail.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A removal deletes only what is gone or clean** (CORE-C-6, CORE-C-9). `prunable` is `!Files.exists(gitFile)`, and
   `Files.exists` is also false for a tree the process may not enter: such a tree is listed as prunable, `worktreeRemove` skips the check for
   changes and deletes the administration directory with its staged changes, reflog and detached `HEAD`, outcome `OK`. Decide
   `prunable` from the attributes of the file: only a missing file, or a parent that is a file, means gone; every other
   `IOException` ends the call `FAILED`, nothing removed. A linked tree with an initialised submodule keeps the repository of the
   submodule in its administration directory, and the removal deletes it with every commit that exists only there: refuse the
   removal while the administration directory holds `modules`, with a detail of its own.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **The test isolation keeps the global ignore file of the host out** (CORE-C-23). `HermeticGitConfigurationExtension` replaces
   the three configuration files, but JGit reads `~/.config/git/ignore` when `core.excludesFile` is unset, which the empty
   configuration guarantees. The isolating reader answers no XDG configuration directory; confirm in the source of JGit 8.0.0 that
   `null` is handled there, and name the version. The Javadoc of `HermeticGitConfiguration` and the design of `git-testing` name
   the ignore file.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** `doc/requirements/git-core.adoc` and `doc/requirements/git-testing.adoc` where a decision changes them,
   `git-core/doc/design.adoc` and `usage.adoc` (limits: submodules, a merge, a crashed addition), the documents of `git-testing`,
   the Javadoc of the changed members, `AGENTS.md` where it is affected, and the line `*Fixed:*` of each of the eight findings in
   `doc/quality-report/git-core-worktrees.adoc`. Three corrections ride along:
   - `git-core/doc/usage.adoc:534-535`: "the files a removal in progress leaves below a root are left out of the commit" holds
     only while the `.git` entry of the root is there; correct the sentence (operator, 2026-12-25; `landings/PLAN-36.md` m3).
   - `doc/quality-report/README.adoc`: the rows and bullets of the findings fixed by #248 and #250 name their pull request, as the
     rows of #234 and #249 do: CORE-A-7 (`:254`), CORE-A-8 (`:275`), the table row `Inbox.carryOpen` (`:165`, MSG-2), the bullet
     on a missing catalog file (`:174`, DIR-B-4), and the bullet on a linked working tree that cannot be read (`:177`, CORE-C-6)
     for this plan. The counts of the review stay.
   - `doc/quality-report/git-core-transport.adoc`: the `*Fixed:*` line of CORE-A-8 says what is left: a JGit remote that denies
     non-fast-forward updates answers a reference created meanwhile as a non-fast-forward, so that push stays `REJECTED`
     (`git-core/doc/design.adoc`, GDR-CORE-7; `landings/PLAN-38.md` m4).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part, or answered by a document, says what is left.
  No other finding is marked, but for the rows of `README.adoc` deliverable 6 names.
- Only the eight findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway
  and is then marked; every other one stays for a later plan (operator, 2026-12-25).
- **No source, test or document of `git-store`, `git-forms`, `git-directory`, `git-timestamp`, `git-messaging` or
  `git-messaging-inbox` is changed**, and `RepositoryReader.java` is not changed: PLAN-37 runs beside this plan and PLAN-35 follows.
- Each fix in code starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in
  the repository; the evidence of each finding says what they did.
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
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every finding named in the deliverables has its line `*Fixed:*` in the quality report, and every one fixed in code a test that
  failed before the fix.
- A test commits every change of a tree that holds a directory with an empty `.git` file, one with a pruned administration and a
  nested repository without a commit: no commit holds an entry with the null id, each call ends in a result the design names, and
  the index is as it was after a refusal.
- A test commits the listed paths `f` and `wt/f` from the main tree, with a linked tree at `wt`: `PATH_REFUSED` naming the place in
  the list, nothing staged.
- A test resolves a conflicting merge to the content of `HEAD` and commits every change: `OK`, a commit with two parents, no entry
  left in conflict.
- A test ends an addition without its rollback, after the reservation and during the checkout: after the release the same branch
  is added again with `OK`, and what the addition left is removed or named, as the owner answered.
- A test stops a rebase of a branch and adds that branch as a linked tree: `BRANCH_CHECKED_OUT`.
- A test removes a linked tree with a staged change whose directory the process may not enter: `FAILED`, the administration
  directory is kept. A test removes a linked tree with an initialised submodule: refused, the repository of the submodule is kept.
- A test runs inside the isolation with an XDG ignore file of the host that names a pattern: a file of that pattern is reported as
  untracked.
- `git diff --stat origin/main` names no file below `git-store/`, `git-forms/`, `git-directory/`, `git-timestamp/`,
  `git-messaging/` or `git-messaging-inbox/`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `prunable` is decided with `Files.exists` (`LinkedWorktrees.java:158`), at `05207009`.
  - verdict: corroborated | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 05207009: LinkedWorktrees.java:158
- OBSERVED: `checkedOut` compares the branch of the main tree and of every listed linked tree and reads no state of a rebase or a bisect (`JGitWorktreeOperations.java:810-815`), at `05207009`.
  - verdict: corroborated | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 05207009: JGitWorktreeOperations.java:810-815; no head-name or BISECT read in the file
- OBSERVED: a commit is created with `setAllowEmpty(false)` (`JGitWorktreeOperations.java:963`) and an `EmptyCommitException` is answered `NOTHING_TO_COMMIT` (`:1104-1113`), at `05207009`.
  - verdict: corroborated | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 05207009: JGitWorktreeOperations.java:963, :1104-1113
- OBSERVED: `HermeticReader` (`HermeticGitConfigurationExtension.java:161`) overrides no `getXdgConfigDirectory`, at `05207009`.
  - verdict: corroborated | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 05207009: HermeticGitConfigurationExtension.java:161; git grep finds no getXdgConfigDirectory
- HYPOTHESIS: JGit 8.0.0 handles a `null` XDG configuration directory in `WorkingTreeIterator` without an exception; confirm in its source.
  - verdict: unverifiable | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run settles it
- HYPOTHESIS: `CommitCommand` of JGit 8.0.0 with `setAllowEmpty(true)` concludes a merge whose tree equals `HEAD` with both parents; confirm in its source and by the test.
  - verdict: unverifiable | checked_at: 05207009 | by: libraries-iteration-2/next | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run and its test settle it

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-testing/doc/`
- OBSERVED: `git-testing/README.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-testing.adoc`
- OBSERVED: `doc/quality-report/git-core-worktrees.adoc`
- OBSERVED: `doc/quality-report/git-core-transport.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-36, PLAN-38, PLAN-39
- May run beside PLAN-37, which stays in `git-store` and `git-forms`; they share `AGENTS.md`.
- Overlaps with: PLAN-35 (the tests and documents of `git-core`, `doc/requirements/`, `doc/quality-report/README.adoc`); never
  beside it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-40-working-trees-hold-their-claims.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
