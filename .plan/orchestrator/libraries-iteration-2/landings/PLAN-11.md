# Landing analysis: PLAN-11, layout revision

- Pull request: #204, merged through the merge queue as `e85c9a77` on 2026-12-22 (head `2ca3b319`, 81 files, one PR).
- Run: `/land-spec`, Fable 5.2; the call named no effort (`effort=not-named`). Landing message
  `rb-11-layout-revision-001` (landing-check: complete except `total_tokens`, which the skill allows).
- Plan profile: `consolidating`.

## Fidelity

| # | Deliverable | Met | Evidence (main at `e85c9a77`) |
|---|---|---|---|
| 1 | Attached files | yes | `Attachments.java:132-186` (limit at :149), `DocumentLayout.java:217-226`, `AttachmentChecks.java:41-115`, `doc/concepts/data-protection.adoc:150-156`; `DocumentDirectoryTest:205`, `AttachmentsTest:173` |
| 2 | Split parts | yes | `DocumentLayout.java:195-201`; `DocumentDirectoryTest:164,187` |
| 3 | Reserved key `gdr` | yes | `SchemaChecks.java:426-467`, `Reserved`, `StateMerge`; `DocumentDirectoryTest:139`, `ReservedKeyTest` |
| 4 | Numbered entry is a directory | yes | `TransitionStep.java:278-348`, `SaveAttempt.java:256-275`, `SaveTrees.java:491-512`; `DocumentDirectoryTest:242` |
| 5 | Decision and documentation | yes, with L3-2 | ADR-0008, GDR-FORMS-3, git-forms design, README diagram; the git-store usage guide was not updated for the retry |
| 6 | Retry of a failed document, WARN `GIT_STORE-117` | yes, as worded | `StoreIndex.java:809-835`; `StoreIndexTest:1208,1257,1429`; with L3-1 |

Also in the PR, beyond the spec: the deadlock fix for the PLAN-17 lock-order lead (`StoreIndexTest:2006`), the
new public `Binaries.draft` with expected blob ids (`CHANGED_SINCE_READ`, `INVALID_EXPECTED_PATH`), compared inside the
compare-and-swap of the draft reference (`DraftReferences.java:200-213`), and `IndexContributor.reads(path)`.

The hypothesis "no caller needs the file form `<collection>/<id>.<suffix>`" was refuted as the spec already said;
`DocumentPaths.key` keeps it for the person directory.

## Three-layer analysis

One read-only leaf (level 3) read the diff; the orchestrator re-read `StoreIndex.java:809-835`, `StoreEvents.java:295-305`,
`ListenerDispatch.java:780-800`, `CommitListener.java:72-82`, `StateMerge.java:60-105`, `git-store/doc/usage.adoc:783-790` and
`doc/requirements/git-store.adoc:136-146`.

### Review threads left unresolved at the merge (orchestrator)

CodeRabbit posted a third review on the merged head `2ca3b319` at 19:15:07; the merge queue merged at 19:17:18; the
landing message reports 0 unresolved threads. The review gate now reports `unresolved_review_threads: 3`,
`merge_allowed: false`. All three are confirmed against the code:

- **R-1 major.** `StoreIndex.contributeRecorded` calls `contents(contributor, blobs)`, and with it
  `contributor.reads(path)`, at `StoreIndex.java:818`, before the `try` that records a failure. An exception of
  `reads` writes no record, so every later refresh calls it again and every save, finalize and fetch throws. The
  containment of a contributor failure (`AGENTS.md`, GDR-STORE-10) does not hold for this callback.
- **R-2 minor.** `CommitListener.Subscription.close` (`CommitListener.java:77-80`) still promises that a call in
  progress ends first, with the other-listener call as the only exception; `ListenerDispatch.close` (:776-781) also
  does not wait from within an index call. git-store design 1162-1164 says the same.
- **R-3 minor.** `StateMerge.malformedFiles` (:97-105) returns the malformed `gdr.files` of the tip even when the
  draft has repaired it, so a transition can never repair it; the attachment check refuses each retry.

### L1 (spec)

- L1-1 minor: the kind limit `attachments.max-size` is applied by `attach` only; GDR-FORMS-3 reads as unconditional
  (design 727-729 states the limit).
- L1-2 info: "a concurrent change of the same file is a conflict" only with `expectedBlobIds`; documented and tested
  (`AttachmentsTest:532`).
- L1-3 info: the display name appears in the diff of `document.yaml`, as the storage choice requires; documented.

### L2 (tests)

- L2-1 minor: no test runs a contributor that keeps failing over several commits with a listener subscribed (L3-1 uncovered).
- L2-2 minor: no `ExpectedDraftTest` case writes between the comparison and the reference update; a compare-before-CAS
  implementation would pass. The first-commit publication race is untested.
- L2-3 minor: `Attachments` is never used on a numbered kind end to end (attach under the ULID, first save, open under the number).
- L2-4 minor: `close()` from within a contributor has no test.
- L2-5 info: detach of a missing attachment, detach overtaken by another draft write, a move onto an existing destination.
- No new test that cannot fail was found.

### L3 (correctness)

- **L3-1 major (owner's decision).** A contributor that keeps throwing for one document now throws on every new commit
  of its source (`StoreIndex.java:812`). In `StoreEvents` (:295-305) `listeners.moved(moved)` runs after the `finally`,
  so each of those operations calls no listener. GDR-STORE-10 (`doc/requirements/git-store.adoc:140-143`) bounds the
  delay only per *newly* failing document; a document that already failed now delays the listeners once per commit,
  without bound. The same holds for a bad finalized document on `main`. The retry is what spec item 6 asked, so either
  the requirement is amended or the behaviour changes (for example, call the listeners before the exception of a
  recorded document reaches the caller). git-forms' own contributors leave bad documents out, so it needs an
  application contributor. design.adoc:1251-1254 now implies that recorded content does not delay, which is false.
- **L3-2 major (false claim).** `git-store/doc/usage.adoc:786-788` says the index "skips that document while its content
  is unchanged … so the exception reaches a caller once"; it retries on every new commit of the source. The same stale
  wording: usage.adoc:630-631, extending.adoc:388-389, `CommitListener.java:29-30`, `StoreWriter.java:837`,
  design.adoc:1179-1180, 1067, 2548, `StoreIndex.java:245,533`. The run's finding 4 ("Javadoc and design say so")
  holds only in part.
- L3-3 minor: same as R-2.
- L3-4 minor: `IndexContributor.java:76-79` "never waits for a `CommitListener`" covers only this writer's index lock;
  a contributor that saves through a writer of another clone can still block on that writer's subscription lock. The
  cycle is not new; the claim is too wide.
- L3-5 minor: `Reserved.without` strips `gdr` from split parts before validation; parts do not pass `StateMerge`, so
  any `gdr` content in `parts/<p>.yaml` is stored under a schema with `additionalProperties: false`.
- L3-6 minor: `AttachmentChecks.java:37-39` says the entry's size is the length the upload declared and the store
  checked; an application can draft `document.yaml` with any size or name.
- L3-7 minor: `detach` of an unknown attachment or document succeeds with a new draft commit
  (`Attachments.java:174-186`, `changed()` :275); with no `document.yaml` it writes an empty mapping.
- L3-8 info: `dependentRequired` naming `gdr` is not refused (`SchemaChecks.java:446-467`).
- L3-9 info: `DraftReferences.holds` compares object ids, not modes (:235).

## Conformance

No raw broad catch or throw added; the one new log record is in `GitStoreLogMessages`; reads go through
`RepositoryReader`; no test reads a document; no dependency or POM change. No deviation.

## Run report leads

Confirmed: the deadlock fix and its test, the accepted-retry fix (`StoreIndexTest:1307,1369`), the conditional draft
write, the README diagram. Partly true: finding 4 (L3-2). Not re-checked: CI, Sonar, coverage figures. Refuted: "0
unresolved review threads" at the landing (R-1 to R-3 came in two minutes before the merge).

## Routing (consolidating)

- Deliverables (to be decided by the operator): R-1, L3-1 (owner question), L3-2 with R-2/L3-3 and L3-4 (same
  documents and Javadoc).
- Residue, recorded here: R-3, L1-1, L2-1 to L2-5, L3-5 to L3-9.
- Run residue for `/land-spec`: (a) the run must wait for the review bots' reviews of the final head to finish, and
  run the review gate after that, before it enqueues; a review that arrives while the PR sits in the merge queue
  must stop the merge (here three threads arrived 2 minutes before the merge); (b) `verify -Ppre-commit` needs
  `--timeout 1200`; (c) `-Dtest=A+B` selects nothing, the comma form works; (d) the Sonar pre-push note should name
  the rules of finding 7 too; (e) the review gate counted 0 review-body findings against the run's 1 (known gap).
- Watches: the lock-order lead (`ListenerDispatch.java:496`) is RETIRED: a real deadlock, fixed in #204. New:
  `Rfc3161ObtainTest.shouldNeverRenderToken` is flaky (iterates the live log record list; `AGENTS.md` asks for
  `List.copyOf`).

## Metrics

Tokens unknown (not reported). 81 files, +5588 / −799.
