# PLAN-51: The draft expiry destroys nothing it cannot see, and one bad draft, upload or lock file stops nobody

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Seven medium findings of the quality report on `git-store`: STORE-B-1, 4, 5, 6 and 7 (`doc/quality-report/git-store-drafts.adoc`), SEC-B-6
(`doc/quality-report/security-integrity.adoc`) and SEC-A-7 (`doc/quality-report/security-boundary.adoc`). Each finding holds its evidence and its
recommendation; read it there first. After this plan the expiry collects no garbage while a directory of references cannot be listed, goes
on after a draft it cannot read, tells what it deleted however it ends, and ends as a result at a commit JGit cannot parse. A lock file a
killed process left does not stop the writes of a repository after a restart, and an expected blob id of any text is a result.

## Deliverables

1. **No collection while the references cannot be listed, and no exception from it** (SEC-B-6, STORE-B-5). JGit lists the references itself
   and takes a directory it cannot list for an empty one (`RefDirectory.scanTree`, `RefDirectory.java:505-508`), so fresh drafts count as
   garbage and are destroyed while the call answers `OK`. Before the first delete, under the exclusive side of the maintenance lock, every
   directory below `refs/` is listed with an API that throws; when that fails, nothing is deleted or collected and the call ends as the
   passed-on `FAILED`. The collection itself (`DraftExpiry.java:331-338`) runs through the conversion of `RepositoryReader.read`, so a commit
   JGit cannot parse is the documented `FAILED` and no `ArrayIndexOutOfBoundsException`.
   **Question to the owner, before the code:** the collection keeps the expiry `now` (recommended: the design gives the reason, and the check
   above covers a fault that lasts), or unreachable objects are kept for some days, which also covers a fault that begins during the
   collection and keeps the content of a deleted draft that long.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **One unreadable draft stops nobody, and the caller learns what was deleted** (STORE-B-6, STORE-B-7). The expiry stops at the first draft
   it cannot read (`DraftExpiry.java:271-285`), at every run again, so the drafts of the users after it, the uploads and the garbage stay
   for ever. It keeps that draft and goes on with the others, the orphaned records, the uploads and the collection. A run that ends as `CONFLICT` or
   `FAILED` after it deleted drafts names them to nobody today, neither in the result nor in the log; the number of deleted drafts is
   logged whatever the end is.
   **Question to the owner, before the code:** how the caller gets the names of an incomplete run. A `StoreResult` carries a value only when it is
   `OK`. Recommended: `expireDrafts` returns a record with the deleted drafts, the number of drafts it could not read and what was left
   undone (the collection, locked uploads), as `OK` once anything was deleted, and stays a non-success when nothing was done; the
   alternative keeps `StoreResult<List<String>>` and passes a receipt, as `SaveReceipt` does for a save.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
3. **A slow upload does not keep the expiry away without anybody knowing** (STORE-B-4). An upload reads the stream of its caller under the
   shared side of the maintenance lock (`Uploads.java:283-293`), so the client decides how long every expiry is a `CONFLICT`.
   **Question to the owner, before the code:** the upload is named in every list of lock holders and in the limits of the usage guide, with the
   advice to bound the time of a request body (recommended: it needs no copy of the content on disk), or the content is received into a
   temporary file first and the lock is taken for the write alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A lock file of a killed process does not stop a repository** (SEC-A-7). JGit locks a reference with a file beside it, and nothing removes
   the file after its process ended. Since PLAN-35 (#262) the hold goes on with the other branches after one it could not move, but the
   fetch still ends as `FAILED` (`BranchHold.java:488-494`), so every save, every finalize and the next `StoreWriter.open` fail; a
   `packed-refs.lock` ends every expiry, and the lock of a draft ends the writes of that draft.
   **Question to the owner, before the code:** the opening of the first writer of a clone in the JVM removes the lock files below `refs/` and
   `packed-refs.lock` with a WARN (recommended: the clone is the cache of one process, ADR-0002, so a lock found then is a leftover), or
   the store removes nothing, the detail names the lock file, and the guide describes the repair.
   With the first answer say which files are covered and which are not, and what a second process on the same clone would lose.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
5. **An expected blob id of any text is a result** (STORE-B-1). `ObjectId.isId` of JGit 8.0.0 casts each character to a byte and takes U+0130
   for the digit `0`, and `ObjectId.fromString` then throws with the value in its message. `AuthoredWrites.java:151`,
   `ExplicitSave.java:430` and the lines of a checkpoint in `AnchorVerification.java:754` (at `98a600a9`) ask
   `GitIdentity.isFullCommitId` instead. Read the other calls of `ObjectId.isId` in the main sources of `git-store` for a text of a caller
   or of a fetched object.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** GDR-STORE-7 (what the expiry must not do while it cannot list the references, one unreadable draft, the report of an
   incomplete run) and the requirement the lock files belong to, with their design; the usage guide of `git-store`: the endings of
   `expireDrafts` with what was deleted in each, how an operator finds and removes a draft that cannot be read, the uploads and the
   expiry, the lock files; the lists of lock holders in `RepositoryGuard`, `DraftExpiry`, `StoreWriter` and the design. `LogMessages.adoc`,
   Javadoc, `AGENTS.md`, a `*Fixed:*` line for each of the seven findings.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- `expireDrafts` never waits for another operation: the conflict at once stays (GDR-STORE-7).
- A draft changed meanwhile is kept: every delete stays a compare-and-delete.
- Left out on purpose, no work here: SEC-B-7 and STORE-C-2 (a failed listing of references elsewhere; they need one checked listing for
  several modules), STORE-B-2 and STORE-B-3, STORE-A-11 and STORE-A-12 (the log and the detail of a lock met during a save or a finalize), and
  NEW-CORE-A-2 (`gc.log.lock`, `git-core`).
- A claim about JGit is checked in the source of JGit 8.0.0 and names the file and line.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix. A test that takes the rights from a directory
  gives them back, and is skipped where the file system or the account ignores them.
- No source or test below `git-core/`, `git-forms/`, `git-directory/`, `git-messaging/` or `git-messaging-inbox/` is changed: PLAN-52 works in
  `git-forms`. A need for it is a question to the owner.
- Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value. The name of a draft reference holds the pseudonym
  of its user: say what the log and the detail may name.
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
- A test makes the directory of a fresh draft unlistable for one expiry: the call is `FAILED`, no reference is deleted, and the draft opens and
  saves afterwards. It fails at `e4f7940a`.
- A test with a branch on a commit that ends after its tree line gets `FAILED` from the expiry twice, no exception. It fails at `e4f7940a`.
- A test with an unreadable draft of one user, a stale draft of another and a stale upload: the last two are gone after one run, the first is
  kept and counted. It fails at `e4f7940a`.
- A test holds `gc.pid` during an expiry that deletes a draft: the caller reads the name of the draft, and the log holds the number.
- A test leaves a lock file beside a branch that has to move, one named `packed-refs.lock` and one beside a draft, opens the store again and
  reads the owner's answer: with the first one, a save of another document, an expiry and the save of that draft succeed and the WARN is
  logged.
- A test reads the owner's answer for an upload whose client stalls, or the documents name it when the first answer was chosen.
- A test passes 39 zeros and U+0130 as an expected blob id to `save` and to `draft`: `MALFORMED`, no value in the detail. It fails at
  `e4f7940a`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `DraftExpiry.collectGarbage` catches `GitAPIException` and `JGitInternalException` only and checks no listing before (`DraftExpiry.java:331-343`), at `e4f7940a`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: DraftExpiry.java:331-343
- OBSERVED: `DraftExpiry.deleteStale` returns at the first draft that cannot be read, and `deleteAndCollect` then skips the uploads and the collection (`DraftExpiry.java:217-220`, `:271-290`), at `e4f7940a`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: DraftExpiry.java:217-290
- OBSERVED: `Uploads.upload` reads the stream of the caller inside `guard.shared` (`Uploads.java:283-285`), at `e4f7940a`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: Uploads.java:283-285
- OBSERVED: `BranchHold.holdAll` goes on after a branch it could not move and then ends as `FAILED` with the detail of the first one (`BranchHold.java:452-494`), at `98a600a9`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: BranchHold.java:452-494
- OBSERVED: the two checks of an expected blob id ask `ObjectId.isId` (`AuthoredWrites.java:151`, `ExplicitSave.java:430`), and `GitIdentity.isFullCommitId` exists (`GitIdentity.java:104`), at `e4f7940a`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: AuthoredWrites.java:151, ExplicitSave.java:430, GitIdentity.java:104
- HYPOTHESIS: with an unlistable directory of drafts, `deleteOrphanedApplied` reads a draft in it as gone and deletes the record of its applied commit, so the check has to come before the first delete; read in the source, not run. The test of deliverable 1 shows it.
  - verdict: unverifiable | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the test of deliverable 1 shows it
- HYPOTHESIS: at the opening of the first writer of a clone in a JVM no lock file of a running operation can exist, the background collection of JGit after a fetch included; confirm before a file is removed.
  - verdict: unverifiable | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before a file is removed

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/quality-report/git-store-drafts.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/quality-report/security-boundary.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-48
- After PLAN-48 (#279 `98a600a9`, landed), which worked in the same package and the same documents. Beside PLAN-53 it shares `AGENTS.md`,
  the setup section of `git-store/doc/usage.adoc` (a link) and `security-integrity.adoc` (operator, 2026-12-28). Beside PLAN-52 it shares
  `AGENTS.md` alone: whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-51-draft-expiry-and-leftover-locks.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
