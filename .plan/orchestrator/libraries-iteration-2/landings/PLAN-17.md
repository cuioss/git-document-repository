# PLAN-17 landing: what replaces callback isolation (delivered as the plan `callback-failure-policy-rework`)

epic: libraries-iteration-2
workstream: WS-02
PR: cuioss/git-document-repository #163 (`491e90ec`), squash-merged through the merge queue; base `c4fcfe23` (106 files, +10079/-2097, 59 commits squashed). PR #162 (the first try, head `ffc9f8bb`) was closed unmerged, its branch kept.
message: `callback-failure-policy-rework-001.md` (kind `finding`, no `landing-facts` block: the plan was not launched from a ledger spec, so it emits no `landing` message; PLAN-17 stays the spec of record). `landing-check` is not applicable. Tokens, wall-clock, model, effort and the step list are unknown: nothing was measured into the ledger.

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 One document's contributor failure does not block the index | shipped-modified | Per **document**, not per source (owner 2026-12-14, in the plan, not in the ledger's spec). `StoreIndex.refresh` records the failing document with its blob ids (`contributeRecorded`, 765-784), keeps the previous entry, marks the index stale in a `finally` and lets the exception propagate. The spec said the failing source is recorded at its tip, the refreshed sources are published and a new commit of the source retries it. At `491e90ec` **nothing** is published by a refresh that throws (`current.set` at 543 is skipped), and a recorded document is skipped while its blob ids are unchanged, whatever new commits its source gets. See L1-3, L3-1, L3-2. |
| 2 The directory fails closed | shipped-as-specified | `Catalogs.refresh` (301-320) and `GitPersonDirectory.refresh` (537-555): `try`/`finally` with a completed flag, `markStale()`, no broad catch. The tests of both classes now assert `UNAVAILABLE` and the stale mark and that the next commit clears it. |
| 3 A schedule that ends is seen | shipped-as-specified | `CloneSchedules.periodicFetch` (165) and `scheduledAnchoring` (264) log `GIT_STORE-116` in a `finally`; `FetchSchedule.failure()` and `AnchorSchedule.failure()` read the `ExecutionException` cause. GDR-STORE-9 and -15 reworded. One gap: a due check handed over after a save, finalize or fetch is not logged when it throws (L3-6), and `AnchorSchedule`'s Javadoc does not say that `cancel()` is still needed after a failed run (L2-5, CodeRabbit's open point; true). |
| 4 A write that happened reaches its caller | shipped-as-specified | `SaveReceipt` is filled before the emission closes (`ExplicitSave` 431 and 461-469, `DocumentFinalization` 311, 330, 406, 531, `TransitionSave.takeOver`); `ListenerDispatch` keeps a delivered tip per subscription, so a skipped listener receives the commit on the next dispatch. GDR-STORE-10 reworded. The narrative's four accepted limits are all visible in the code. |
| 5 Malformed fetched commits converted everywhere, cause kept | shipped-modified (beyond the spec) | The spec said route the readers through `CommitParsing`. The rework deleted `CommitParsing` and put **one shared reader** in `git-core`: `RepositoryReader` is now a public static API (+552 lines, `read`, `readBlob`, `history`, `changes`, `isMergedInto`, `parseCommit`, `findEntry`) that converts JGit's unchecked parse failures and `LargeObjectException` into `CorruptObjectException` with the cause (`initCause`, `RepositoryReader.java:267`, `285`). `CloneReader`, `GitPersonDirectory.contains`, `PersonSave`, `ExplicitSave`/`SaveTrees`, `DocumentFinalization`, `BranchHold`, `MainTip` read through it. This is the owner's repository pattern, chosen in the plan. Residual raw reads remain (L3-8, L3-9, L3-10). |
| 6 Documentation | shipped-as-specified | Design, usage and extending of `git-store` and `git-directory`, the Javadoc of the six classes, `AGENTS.md`; +1151 `.adoc` lines in all. |

Added, unplanned: `SaveTrees` (new, 612 lines, `ExplicitSave` -572), package-private `ReferenceUpdates` (parse-first conversion of the objects `RefUpdate` parses), `MalformedObjects` moved from the `git-store` tests to `git-testing` (so every module's tests use one set of shapes), reader adoption in `git-core` (`GitNotes`, `InCoreMerger`, `InCoreWriter`, `ReferenceUpdater`, `JGitRepositoryOperations` `log`/`readFile`, `JGitWorktreeOperations`), `git-core` design (+166) and `git-testing` docs (+83). No `pom.xml`, `module-info.java` or `.github` file changed: no new dependency or module edge.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`; reason: 106 files and 10,000 added lines of a merged read, separate context from every other landing). No build, no test run.
**Verdict: no blocker. Layer 1: one major (the spec premise was never reconciled with the owner's per-document decision), two minors. Layer 2: no deliverable without a test that can fail except the gaps below. Layer 3: two majors (both the index's per-document failure handling, one documented and one accepted by the owner as limit 4), one major not shown by reading (a lock order), nine minors.**

Re-read by the orchestrator at `491e90ec` (column "re-read").

### Layer 3 — Correct

| id | severity | finding | re-read |
|---|---|---|---|
| L3-1 | major | A contributor exception discards the whole refresh: `current.set` (`StoreIndex.java:543`) is skipped, so sources refreshed in the same pass are not published, and each operation records exactly one new failing document. With k new failing documents, k operations each throw the contributor's exception to the author of an unrelated, already pushed write, and `StoreEvents.emit` (281-288) skips the listeners on every one of them. `IndexContributor`'s Javadoc names the cost ("each failing document costs one operation"); contrary to deliverable 1's title. | yes (543-550, 281-288) |
| L3-2 | major | A recorded document is skipped while its blob ids are unchanged (`contributeRecorded` 768-770; the fast path is off while any record exists, 568). Nothing clears the record on a new commit of the source or on time, and the skip is silent (no log, no stale mark). A transient contributor failure leaves the document out or at its old entry until the document changes or the index is reopened; `commitId()` reports the new tip. This is the narrative's accepted limit 4, so the owner accepted the behaviour, not necessarily its permanence. | yes (765-770, 566-570) |
| L3-3 | major, not shown | Lock order: a thread outside a callback takes the subscription lock with a blocking `lock.lock()` (`ListenerDispatch.java:496`) inside `StoreEvents.emit`, while a listener holding it may call `snapshot` or a save and wait for the index lock, and a contributor that fetches holds the index lock and emits. A cycle needs a run to show. Unverified lead, a Watch. | yes (496), the cycle is not shown |
| L3-4 | minor | `CloneSchedules.fetch()` (130-136) has no try-with-resources emission: an unchecked exception of `mirror` after the hold moved branches skips `events.emit(updates)`; `ExplicitSave`, `DocumentFinalization` and `AnchorEngine` all emit however they end. | yes (130-136) |
| L3-5 | minor | `ListenerDispatch.walk` (664-673) returns after a debug log when `commits(newId)` throws `IOException`; the move is lost, the listener is starved silently, against deliverable 4's "never starved for good". It needs a commit `BranchHold` let through. | yes (664-673) |
| L3-6 | minor | The due check handed to the executor after a save, finalize or fetch (`CloneSchedules.triggerDueCheck`, 218-229) is not logged when it throws; after a failed periodic run the registration stays active, so later operations keep handing over a check that throws unseen. The one unseen failure left of "never ends a schedule unseen". | yes (218-229, 203-208) |
| L3-7 | minor | The due check emits the updates of its own fetch (`AnchorEngine.java:233`), so an unrelated document's contributor or listener exception ends the anchoring schedule; `AnchorSchedule`'s Javadoc names only the provider. | not re-read |
| L3-8 | minor | `RepositoryReader.read` (270-276) converts `ArrayIndexOutOfBounds`, `ClassCast`, `DateTime`, `InvalidObjectId` and `LargeObject` from **any** lambda, including caller code (`CloneReader` 526-538, `StoreIndex` 841-855): a programming error of the caller surfaces as a malformed-object result. | yes (270-276) |
| L3-9 | minor | `InCoreMerger.merge` (141-148) maps `LargeObjectException` and refusals but not the unchecked parse failures of a tree that ends inside an entry; the conversion is the caller's (`BranchHold.refused` 912-927 and `DocumentFinalization` 607 each wrap the call in `RepositoryReader.read`). Shared reader at a git-store call site, not a copy; but a caller without it gets a raw exception from a public `git-core` result API. | yes (141-148, 912-927) |
| L3-10 | minor | `GitNotes` (133-139): `NoteMap.read`, `readTree` and the lazy fan-out reads are not run through `RepositoryReader.read`; the catch takes `IOException` and `LargeObjectException`, so a malformed notes **tree** would escape as a raw exception. No test covers it. `KindConfiguration.java:229-233` and `OutputCheck.java:387-396` open the blob first and ask its size after (the pattern the reader's `readBlob` replaced); both are behind the CI main class `VerifyOutput`, outside the diff. Not run. | yes (133-141, 227-233) |
| L3-11 | minor | `StoreEvents`: when any index throws, `listeners.moved` is skipped, so `GitPersonDirectory` and `Catalogs` (both `CommitListener`s) keep serving their previous entries without a stale mark until the next operation that moves a reference. The requirement wording permits it. | yes (281-288) |
| L3-12 | minor, not shown | `ReferenceUpdates`: the parse-first conversion is best-effort (an object another writer puts under the reference in between is not parsed). `DocumentFinalization` 498-531: if `moveMain` threw unchecked after the accepted push, the receipt would hold no version commit. A fully failing document costs a tree walk of `main` per operation while a record exists (568). | not re-read |
| L3-13 | info | Accepted limit 1 confirmed (`ListenerDispatch.resumeDeferred` 575-586, at-most-once through the delivered tips); `SaveReceipt.key` is recorded before the argument checks and the commit id of a no-op save is the existing tip, so a receipt is not proof of a write; `afterFailedRead` runs after the completed flag (a test seam, no production path). | not re-read |

### Layer 1 — Specified

| id | severity | finding | re-read |
|---|---|---|---|
| L1-1 | minor | Deliverable 1 says the **source** is recorded and the refreshed sources are published; main records per **document** and publishes nothing (owner 2026-12-14). The spec of record is stale against the code. | yes |
| L1-2 | minor | The spec names `DocumentRelease` and `scheduledDueCheck` and says "release"; at main the class is `DocumentFinalization` and the method `CloneSchedules.scheduledAnchoring` (264) (ADR 0011). It never mentions the extraction of `SaveTrees`. | not re-read |
| L1-3 | major | The objective "never leaves stale data published as current" and deliverable 1's "a new commit of that source retries it" do not hold under the per-document skip: a recorded document is skipped while its blob ids are unchanged. The premise was never made consistent with accepted limit 4. | yes (765-770) |
| L1-4 | info | The Done-when grep for a broad catch or throw finds only `LocalRepositoryExtension` (162, 212, 255): holds at `491e90ec`. GDR-STORE-9, -10 and -15 carry the rewordings the spec lists; that the owner's word was given for them cannot be read. | yes (grep) |
| L1-5 | not shown | CI on Java 21/25/27, the 3665 tests, `verify -Ppre-commit`, Sonar new-code 0 and hotspots 0 are the narrative's, not shown by reading (CI state re-read below). | |

### Layer 2 — Implemented

| Deliverable | Code at `491e90ec` | Test that can fail |
|---|---|---|
| 1 | `StoreIndex.refresh` 516-554, `refreshSource` 565, `contributeRecorded` 765-784, `dropChanged` 658-669 | `StoreIndexTest` `throwingContributorPropagatesFromTheSave`, `throwingContributorHoldsBackOneNewDocumentOnMain`, `failingNewDocumentRemovedBeforeTheNextRefreshDropsItsRecord`, `failedEmissionRefreshesEveryOtherIndex` and others; none with several unrecorded failing documents over several operations (the freeze of L3-1) |
| 2 | `Catalogs.refresh` 301-320, `GitPersonDirectory.refresh` 537-555 | `shouldPropagateUncheckedExceptionOfRefresh` in both test classes (assert `UNAVAILABLE` and stale) |
| 3 | `CloneSchedules` 165, 264; `FetchSchedule.failureOf` 92-105 | `ScheduleFailureTest` 285, 311, 337, 360 |
| 4 | `SaveReceipt`, `ExplicitSave`, `DocumentFinalization`, `ListenerDispatch` | `SaveReceiptTest` (also two concurrent saves of one key), `CommitListenerTest` (+732 lines), `FinalizeVersionTest` |
| 5 | `RepositoryReader.read` 267, `corrupt` 285; `CommitParsing` deleted | `RepositoryReaderTest` (+674), `CloneReaderTest`, `PersonSaveTest`, `MainTipTest`, `BranchHoldTest`, `MalformedObjectsTest`; gap: no test for a notes **tree** (`GitNotes`), `KindConfiguration`, `OutputCheck` |
| 6 | docs and Javadoc; `AnchorSchedule` lacks the `cancel()` note | none (by rule) |

Narrative against the diff: 106 files, +10079/-2097 match; "one shared reader in place of per-module copies" is **partly** borne out (`CommitParsing` is gone and no reference to it is left; raw opens remain at `KindConfiguration`, `OutputCheck`, `GitNotes:138`, `SignatureVerification` 404-473, `HeaderOnlyReader` 70-73, and the store-local `ReferenceUpdates`), and `AGENTS.md` states the reader as "the one reader of the commits, objects, blobs and paths every module reads itself", which is stronger than the code. CodeRabbit's open point is true.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| no broad catch or throw (2026-12-07) | conforms | grep over main sources: only `LocalRepositoryExtension` 162, 212, 255; no `@SuppressWarnings` or `NOSONAR` added (the first try's Sonar suppression commit was not carried over) |
| owner's repository pattern (one shared implementation in `git-core`) | deviates | residuals above: store-local `ReferenceUpdates`, the `InCoreMerger` wrappers, raw blob opens, own header reads |
| results rule | not shown | `GitNotes` on a malformed tree and `InCoreMerger.merge` can raise raw exceptions (reading only) |
| no test verifies a document (2026-12-04) | conforms | no test opens `doc/` or a README |
| no new dependency, no module edge, no `.github/project.yml` | conforms | no `pom.xml`, `module-info.java` or `.github` file in the diff |
| JSpecify, Javadoc on every public method | conforms | one accuracy gap (`AnchorSchedule`) |
| domain terms in public types, requirements only on the owner's word, `verify -Ppre-commit` | not shown | not run; the narrative claims `verify -Ppre-commit` and `verify` green at `e5bd533b` (3665 tests) |

## Minors kept here (no deliverable)

L3-4 to L3-13, L1-1, L1-2 (the `consolidating` profile keeps minors and infos in the landing record). The `AnchorSchedule` Javadoc point (CodeRabbit, review-body finding, not addressed) is a Javadoc gap of one class and stays with them.

## Routing

The two majors L3-1 and L3-2 (with L1-3) rest on the owner's per-document decision of 2026-12-14 and on accepted limit 4: **no deliverable was staged**. The operator decides whether the cost (k operations of frozen publication, and a transiently failed document skipped until its content changes) is accepted as it stands or becomes a deliverable (a bound on the freeze, a retry on a new commit of the source, a log line for the skipped document). L3-3 is an unverified lead (Watch).

## Metrics, review and anomalies

- Review: `review-gate` for #163 after the merge: 0 unresolved threads, 1 review-body finding (CodeRabbit, the `AnchorSchedule` Javadoc), 0 disposed, `merge_allowed: false` (reason `body_findings_undisposed`); the pull request merged through the merge queue all the same. The narrative states it as open and the code bears it out.
- CI at the merge: 16 checks, all `pass` or `skipping` (`build / conclusion`, build 21/25/27, sonar-build, quarkus-alignment, dependency-review, CodeRabbit, `license/cla`). Sonar new-code issues and hotspots 0 and 3665 tests are the narrative's.
- Anomalies: the plan ran outside the ledger (handoff file, no spec of its own, no `landing` message), so tokens, wall-clock, model and effort are unknown; the first try (#162) was closed and its plan archived as superseded; the old plan's functional review was closed by operator override, not by a clean pass (narrative).
- Carried decisions (narrative): index failure isolation per document (owner, 2026-12-14); GDR-STORE-10 narrowed to "save, finalize or fetch"; listeners whose call threw are called last. PLAN-03's `pseudonym()` question is untouched by the diff.

## Collision and routing for the staged plans

PLAN-17's rework replaced the PLAN-23 collision (25 shared files) by the rework's own merge into `main`. For the staged plans: PLAN-24 deliverable 6 (`BranchHold`) starts from the reader-based code (`BranchHold.java:875` merge-base walk and the merge-restore copy are still its own); PLAN-25 deliverable 1 replaces three merge-base walks (`BranchHold:875`, `SaveTrees:126`, `CloneReader:366`) and builds on `RepositoryReader`; PLAN-24's index hypothesis is contradicted (`StoreIndex` is single-repository). All three are recorded in their specs (inbound notes of 2026-12-16).

## Reconciliation

Queue row PLAN-17 transitioned to `shipped` (it never passed `launched` or `running`: the operator's word was given in the other session), stamped `pr=#163`, `landing=landings/PLAN-17.md`, `plan_marshall_plan_id=callback-failure-policy-rework`; the inbox message archived; the pair archived; the epic's Open Defects, Watches and Decisions reconciled.
