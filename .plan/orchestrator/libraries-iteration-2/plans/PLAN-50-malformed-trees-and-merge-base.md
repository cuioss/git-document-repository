# PLAN-50: A tree with one name twice, the right merge base, and a fetch that leaves no half branch

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two medium findings of the quality report on `git-core`, CORE-B-1 and CORE-B-4 (`doc/quality-report/git-core-objects.adoc`; each holds its
evidence and its recommendation), and what the analysis of PLAN-45 (#272 `9e72367a`) found in the same module. After this plan a branch whose
tree holds one name twice ends a write as a result, the merge base is no ancestor of another one whatever the commit times are, and a fetch
the deadline ended leaves no branch on objects the clone does not have.

## Deliverables

1. **A tree that holds one name twice ends a write as `FAILED`** (CORE-B-1). `InCoreWriter` reads the tree of the parent with JGit's
   `DirCache.read` (`InCoreWriter.java:183`), which throws `IllegalStateException` for two files of one name and its subclass
   `DirCacheNameConflictException` for a file and a directory of one name. An ordinary fetch can bring such a tree, and from then on every
   draft and save on that branch ends in the exception, whose message holds the path. The exception of this one call is mapped to `FAILED`
   naming its class, never the message; no other `IllegalStateException` is caught. Read the other calls of `DirCache.read` and of a
   `DirCacheBuilder` or `DirCacheEditor` over a fetched tree in the main sources of `git-core` for the same shape. `MalformedObjects` of
   `git-testing` gets the two trees when it has none.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A merge base is no ancestor of another one** (CORE-B-4). `RepositoryReader.mergeBases` returns what `RevFilter.MERGE_BASE` finds
   (`RepositoryReader.java:736-757`), and with an older commit of a later time JGit leaves an ancestor of the best base in the result, which
   then comes first; `InCoreMerger.merge` answers `CONFLICT` for good. After the walk a base that is merged into another one is dropped.
   One base costs nothing more.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A fetch the deadline ends leaves no branch on incomplete objects** (`landings/PLAN-45.md` m1 to m3, in the epic's ledger). For a server that
   does not speak the smart HTTP protocol JGit 8.0.0 falls back to walking objects (`TransportHttp.getConnection`), and
   `WalkFetchConnection.doFetch:204` leaves its loop on a cancellation without an exception. `FetchProcess` then writes the references, and
   the next fetch skips a reference that has not moved, so nothing repairs the branch.
   **Question to the owner, before the code:** a transfer over HTTP takes a server of the smart protocol only and refuses another one as a
   result before any object is read (recommended: the store needs it anyway to push, and every Git server in use speaks it), or the
   references such a fetch wrote are put back when the deadline has ended it.
   With it: the Javadoc of `TRANSFER_DEADLINE_SECONDS` says for which connection factory its bound of one more read timeout holds; and
   whether the deadline ends a `CONNECT` exchange with an HTTPS proxy that never completes is tested, and fixed or stated.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents.** The requirements of the merge base and of the fetch as far as they change, the design of `git-core` (the list of unchecked
   failures a write maps, the merge base, _The Deadline of a Transfer_ with its sentence on the references a fetch may have written), the
   Javadoc of `write`, `mergeBases` and `RepositoryOperations.fetch`, the usage guide of `git-core` with the advice of `receive.fsckObjects`
   for the server, `AGENTS.md`, the `*Fixed:*` lines of CORE-B-1 and CORE-B-4.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- What PLAN-45 (#272) gives stays: one deadline per transfer, no half clone, no pin of an incomplete fetch.
- Left out on purpose, no work here: NEW-CORE-B-1 (a finalize writes a file name that is not UTF-8 under another name: `git-store`), the limit of
  the wait for the transport lock (`RepositoryGuard` of `git-store`) and SEC-B-7 (a failed listing of references).
- A claim about JGit is checked in the source of JGit 8.0.0 and names the file and line.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix.
- Only `git-core/` and, for a fixture, `git-testing/` are changed. PLAN-48 and PLAN-49 work in the other modules; a need for a change there is
  a question to the owner.
- Every read of a commit, tree or blob goes through `RepositoryReader`; no module gets a conversion of its own.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool. A change of a public contract another module relies on is
  such a question.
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
- Tests write onto a branch with two files of one name and onto one with a file and a directory of one name, through `write` and
  `compareAndSwap`: `FAILED` with the class name, no path in the detail, nothing written. They fail at `12ca8979`.
- A test builds the history of CORE-B-4, in both orders of the two commits: `mergeBases` answers the best base alone and `merge` succeeds. It
  fails at `12ca8979`. A criss-cross history still answers both bases in the fixed order.
- A test fetches from an HTTP server that does not speak the smart protocol and ends by the owner's answer; with the second answer the deadline
  falls within the walk, and the branch and a next fetch are right afterwards.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `InCoreWriter.write` calls `DirCache.read` inside `RepositoryReader.read`, and the class catches no `IllegalStateException` (`InCoreWriter.java:183`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: InCoreWriter.java:183
- OBSERVED: `RepositoryReader.mergeBases` sorts what `RevFilter.MERGE_BASE` returns and drops nothing (`RepositoryReader.java:736-757`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: RepositoryReader.java:736-757
- OBSERVED: the design says that a fetch the deadline ended "may have written some of its references" and that the next fetch reports the updates it makes then (`git-core/doc/design.adoc:921-924`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: design.adoc:921-924
- HYPOTHESIS: a fetch over the walking protocol that the deadline ends writes references whose objects are missing; read in the source of JGit 8.0.0, not run. The test of deliverable 3 shows it.
  - verdict: unverifiable | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read in the source of JGit 8.0.0, not run; deliverable 3 shows it
- HYPOTHESIS: `RevWalk.isMergedInto` answers rightly for a history whose commit times are out of order; confirm before deliverable 2 relies on it.
  - verdict: unverifiable | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before deliverable 2

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/quality-report/git-core-objects.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-45, PLAN-46
- After PLAN-45 (#272 `9e72367a`) and PLAN-46 (#276 `12ca8979`), which changed the same package. Beside PLAN-48 and PLAN-49 it shares
  `AGENTS.md` alone: whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-50-malformed-trees-and-merge-base.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
