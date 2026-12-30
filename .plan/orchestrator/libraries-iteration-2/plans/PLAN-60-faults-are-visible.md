# PLAN-60: A branch with a fault is told by every reader, and an index follows its clone

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Since #297 a damaged branch stops only what uses it. Two gaps are left (majors M1 and M2 of the landing record of PLAN-56). An open takes a branch it could not check out of the clone, and the person directory, the catalogs, the index and the inbox then
answer "there is nothing" as a success, `main` included. And eight calls above `git-store` fetch every branch and end at the fault of a branch they do not use. The same classes carry three open findings on events and listeners (`doc/quality-report/git-store-index.adoc`:
STORE-C-1, STORE-C-3, STORE-C-4; read them there first) and an open of the index whose cost grows with the square of the documents. After this plan no reader takes a damaged branch for an empty one, a fault reaches only the calls that use its branch, and an index and a listener
miss no commit of their clone.

## Deliverables

1. **A branch taken out by an open is told, never read as empty** (M1). `BranchHold.takenOut` deletes the branch and the open succeeds; `MainTip.read` (`MainTip.java:145-149`) answers a clone without `main` as an empty tip with `OK`, `StoreIndex.refresh` lists the branches that are there and is not stale, and
   `OpenMessages.hasBranch` (`:201-203`) says that there is no inbox. The owner decided on 2026-12-30: the deletion stays, the application starts, and while the branch is out the index that reads it is stale and the directory, the catalogs and the inbox answer `UNAVAILABLE`, not empty.
   - It ends with the fetch that can check the branch again, without a new open: the index and the listeners read the branch then, also when its tip is the one they read before.
   - It holds for every writer of the clone, since the deletion reaches them all. A repository whose `main` was never pushed stays an empty one and answers `OK`.
   - **Question to the owner, before the code:** the index has one staleness for all its branches. (a) A working branch or an inbox taken out makes the whole index stale, so every search answers `UNAVAILABLE` (what the decision says as written), or only what reads that branch tells. (b) A branch whose fault a *fetch* found stays at the last tip that was
     checked: the readers go on with that tip, as after a fetch the remote did not answer (recommended), or tell as well.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
2. **A call ends only at the fault of a branch it uses** (M2). `BranchHold.fetchFor` serves the save, the finalize and the due check inside `git-store`. Above it, `TransitionRunner` (`:178`, `:591`), `TransitionSave` (`:173`), `PersonSave` (`:495`), `Inbox` (`:404`, `:651`, `:696`) and `OpenMessages` (`:86`) call `StoreWriter.fetch()`, which is
   `FAILED` while any branch has a fault. `StoreWriter` gets the fetch for named branches with the rule of `fetchFor`; each of the eight calls names the branches it reads or writes. A call that reads every inbox names every inbox, those taken out included, so a rotation never leaves the messages of a damaged one behind.
   PLAN-59 rewrites `TransitionRunner` and `TransitionSave`: do these two last, on a `main` that has it when it has landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A nested call inside a step or an anchor provider is refused** (STORE-C-1). A step runs under the transport lock; a nested `fetch`, `save` or `finalizeVersion` emits its events there and waits for the lock of an index or a subscription, whose holder may wait for the transport lock: both threads wait for good. Refuse them as `anchor()`, `StoreIndex.open` and
   `snapshot` already do (`StoreEvents.insideClone`), as a result and before anything is written. A contributor and a listener may go on calling the writer; the pull request says why no cycle is left for them.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Every writer of a clone learns of every move, and a failed read loses none** (STORE-C-3, STORE-C-4). The moves of an open reach every attached writer (`CloneOpening.deliver`), those of a save, a finalize, a fetch and a due check only their own. And `ListenerDispatch.Subscription.walk` (`:724-732`) drops a move whose commits it could not read, so the directory
   goes on answering a revoked role. Hand the moves of every operation to `RepositoryGuard.attached()`; put the id back when the walk fails and log a WARN with the alias; for a failure that lasts, the directory and the catalogs answer `UNAVAILABLE`. A move is delivered once per subscription, in the order of today, and an exception of one writer's listener
   keeps no other writer from the move.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
5. **Opening an index reads each document once.** For each working branch the refresh lists every file of the whole collection and keeps one document (`StoreIndex.read`, `files` `:1276-1298`), so 1,000 documents with a working branch took 4.4 s and 3,000 took 45 to 51 s (run of PLAN-43). The read of a branch with the scope of one key walks the files of that key only, in the full read, in `reread` and
   in `dropChanged`; the result is the same for each of the file layouts a collection can have. The test counts what is read, not the time; the run measures 1,000 and 3,000 documents before and after and names both in the pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** GDR-STORE-22, GDR-STORE-26 and the listener requirement with their design; the usage guides of `git-store`, `git-directory`, `git-forms` and `git-messaging-inbox`, `doc/duties.adoc` and the sections of `doc/module-reference.adoc`: what a branch with a fault does to each reader, the fetch for named branches, the refused nested calls, several writers of one clone, the
   growth of the open (`git-store/doc/design.adoc`, the paragraph on its square). `*Fixed:*` lines for STORE-C-1, STORE-C-3 and STORE-C-4; the line of SEC-B-7 in `security-integrity.adoc` names #297 instead of #296.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- What #297 guarantees stays: a branch that was not checked is never passed on as checked, and a fault stops no write onto another branch.
- `UNAVAILABLE` and a stale index are told by the existing outcomes; no reader gets a second way to say it.
- No lock is taken in a new order: the pull request names the order of the maintenance, transport, index and subscription locks and where each deliverable stands in it.
- PLAN-59 (running) works in `git-forms` and in two readers of `git-messaging-inbox`, PLAN-61 in the save and the finalize of `git-store`: whoever lands later takes `main` in. Leave `SaveAttempt` and `DocumentFinalization` to PLAN-61 but for the refusal of deliverable 3, which belongs before them.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix. A test of two threads waits with a deadline and never sleeps for a fixed time.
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
- A test opens a clone whose `main` has a commit in its history that cannot be read: the open succeeds, the person directory, the catalogs and the index tell as the owner decided, and after the repair one fetch brings all three back without a new open. It fails at `de07bbb9`. The control, a repository without `main` on the remote, answers empty with `OK`.
- The same for an inbox branch that was taken out: no operation answers "no messages".
- With a fault on another branch, a test for each of the eight calls of deliverable 2 ends as without the fault, and one with the fault on its own branch ends as `FAILED` naming it.
- The two tests of STORE-C-1 (a contributor and a listener that fetch beside a step that fetches) end within their deadline, and the nested call is refused with nothing written.
- A save through a second writer reaches the index and the listener of the first, once. A move whose walk failed once is delivered by the next operation; the revoked role of STORE-C-4 is gone or the directory is `UNAVAILABLE`.
- A test counts the entries or trees read by an open over documents with working branches: it grows with their number, not with its square; the entries equal those of the former read for every layout.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `MainTip.read` answers a clone without `main` with an empty tip and `OK`, at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read MainTip.java:145-149
- OBSERVED: the eight calls of deliverable 2 end when `StoreWriter.fetch()` is not `OK`, at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read each of the eight places and CloneSchedules.fetch
- OBSERVED: `Subscription.walk` returns after an `IOException` of the walk without putting the id back (`ListenerDispatch.java:724-732`), at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ListenerDispatch.java:720-765
- OBSERVED: only an open hands moves to the other writers of a clone (`CloneOpening.java:363`, `:414` are the two callers of `RepositoryGuard.attached`), at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read CloneOpening.java:355-420, searched the callers of attached
- OBSERVED: `StoreIndex.files` walks the whole directory of a collection whatever the scope covers (`StoreIndex.java:1276-1298`), at `de07bbb9`.
  - verdict: corroborated | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read StoreIndex.java:985-1110 and 1276-1298
- HYPOTHESIS: every layout of a collection lets the files of one key be named by paths, so a path filter finds them all. Confirm in `DocumentPaths` before deliverable 5.
  - verdict: unverifiable | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 5
- HYPOTHESIS: delivering to another writer after the locks were released, as the open does, makes no new cycle with a listener that saves through its own writer. Confirm before deliverable 4.
  - verdict: unverifiable | checked_at: de07bbb9 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 4

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreClone.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneOpening.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreEvents.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/RepositoryGuard.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DocumentPaths.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorEngine.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CommitListener.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveStep.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/MainTip.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/PersonSave.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionRunner.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/Inbox.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/OpenMessages.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-messaging-inbox/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/quality-report/git-store-index.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-56
- After PLAN-56 (#297 `5fb18937`, landed), whose majors it closes. Beside PLAN-59 it shares `TransitionRunner.java`, `TransitionSave.java` and documents, beside PLAN-61 `StoreWriter.java`, `ExplicitSave.java` and documents of `git-store`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-60-faults-are-visible.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
