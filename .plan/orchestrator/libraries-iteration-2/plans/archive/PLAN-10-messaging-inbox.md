# PLAN-10: Module `git-messaging-inbox` — the application-local channel

epic: libraries-iteration-2
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Build the application-local channel PLAN-08 specified: the `internal` communication type delivered into a recipient's
inbox, with the life cycle (open, done and what PLAN-08 decided), listing, marking done, the fully qualified link to the
document to edit, and the tasks that `git-forms` workflows produce.

## Deliverables

1. **Module skeleton.** `git-messaging-inbox/` as PLAN-09's deliverable 1, with its edges (`git-messaging`, `git-forms`
   per PLAN-08), registered as the channel of type `internal`.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
2. **Inbox store and life cycle.** Persistence in Git as PLAN-08 decided: in the `persons` repository (third grilling, Q12), one branch per
   recipient, each message a file keyed by a ULID (references grow with persons, not messages; owner, 2026-12-08,
   Q12), delivered and marked done through `StoreWriter` with signed, attested commits; this deliverable builds the new readable-key collection kind in `git-store` that PLAN-08
   names (third grilling, Q6); concurrency (two devices marking done); the read side (open items of a recipient, history)
   from the in-memory index; retention of done messages (`messaging.inbox.retention`, default `P90D`) and their
   removal from the current record on a person's erasure. The read side is `find(InboxQuery)` (recipient, open or
   done, received before or after) under PLAN-18's read-access ADR (owner, 2026-12-08, Q20).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Workflow tasks.** Computed, never stored (PLAN-08): a document in a state declaring `notify: <team>/<role>` is a
   task of every holder of that role, with the document link; leaving the state ends it, and no user marks it done.
   A due deadline is not a task: `dueNotifications(since, until)` returns the deadlines that became due in the
   window, for the application's scheduler to send with its own sender; nothing is stored (third grilling, Q15).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documentation.** `README.adoc` with the inbox life-cycle diagram (state type), design, usage, extending;
   `AGENTS.md` paragraph.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
5. The index retries every document whose contributor failed, and the `git-store` documents say what happens (landings/PLAN-28.md F1, F2, F3, F5, F6; lines at `8f3aea01`). (a) A document whose record a refresh dropped for a changed content, in a refresh another document ended before it published, is published with its older entry when a later commit restores the content it failed with: no changed path names it and it has no record, so it is neither skipped with WARN `GIT_STORE-117` nor retried (`StoreIndex.java`:795-797, `dropChanged`, `known`). It is called again, as the retry of GDR-STORE-9's design promises. (b) `git-store/doc/design.adoc`: :2667-2668 names the source commit and the retry; :2670 says the moves are queued by the resource `StoreEvents.Delivery`, not in a `finally`; :1154 no longer lists a finalize of another document as not throwing; :1121 and `StoreIndex.java`:324 hold for case (a). (c) `git-store/doc/usage.adoc`:825 says that the whole index keeps the state it published last while a contributor keeps throwing and every operation moves that source, and what ends it
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

## Inbound from PLAN-08's landing (2026-12-11)

Open points of the design (landings/PLAN-08.md), to be settled with the owner through the question tool before the
code; those marked `git-store` change that module:

- two concurrent sends of one sender to one recipient share one draft ref (`git-store`);
- `git-store` cannot discard a failed draft, which GDR-INBOX requires in effect (`git-store`);
- the new collection kind needs a git-store requirement (`git-store`);
- retention and erase need an actor, an attestation and something that calls retention;
- GDR-INBOX-8 against GDR-GEN-8 (rotation): amend GDR-GEN-8 or the inbox requirement;
- what `dueNotifications` returns for a deadline whose document has left the state, several occurrences in one window,
  and a date set into the past.

## Inbound from PLAN-09's landing (2026-12-22)

PLAN-09 shipped `git-messaging` as PR #197 (`fcc5d737`); read it at `main` before building on it. The channel of this
plan implements `MessageChannel` for `internal` and receives the sealed `Delivery.Internal`, which carries the
sender's `Caller` and the `Attestation` (D25, ADR-0014: only the `internal` mapping receives them). `send` keeps no
record of an earlier send: an application leaves out the types a `SendReceipt` reports as used (a receipt-taking `send`
is not staged). `TypedLink` is `de.cuioss.git.document.store.TypedLink` (D26). No file surface is added.

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test (unique ids in level range), JUnit 5,
  `cui-test-generator`, EasyMock (approved for every module, HO-12), `DomainTermAbsenceTest`, Javadoc on every public
  type and method, license headers via `-Ppre-commit`.
- **Owner decisions are applied, not re-asked:** the decisions of 2026-12-08 (in this spec and in
  PLAN-08) are recorded in the design document; a question no spec settles goes to the owner through the
  question tool.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`, `usage.adoc`,
  `extending.adoc`, `README.adoc` with a diagram (load `pm-documents:ref-svg-diagrams`), written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- **Data protection (GDR-NFR-3, `doc/concepts/data-protection.adoc`):** personal data never appear in a commit
  message, trailer, log line or exception message; an erasure removes it from the current record.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`. `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every GDR-INBOX requirement has a design section and a test.
- The module README shows the inbox life cycle as a diagram.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- A test publishes an index that skips a failing document, changes the document in a commit whose refresh another document ends, restores the failing content in a third commit, and shows that the contributor is called for the document again (it fails at `8f3aea01`); a search of `git-store/doc` and `git-store/src/main` that also matches across line breaks finds no "content is unchanged" without the commit and the retry; the four statements of deliverable 5 (b) and (c) agree with the code and with `StoreIndexTest.finalizeOfAnotherDocumentRetriesTheHeldBackDocument`

## Expected Surface

- HYPOTHESIS: `git-messaging-inbox/`
- OBSERVED: `pom.xml`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `doc/requirements/git-messaging-inbox.adoc`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/` (the new collection kind, Q6)
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/` (likewise)
- OBSERVED: `doc/requirements/git-store.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/general.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-store/doc/` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/messaging.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/module-structure.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/README.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/resources/diagrams/` (re-grounding 2026-12-23)
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `README.adoc` (re-grounding 2026-12-24)
- OBSERVED: `git-store/README.adoc` (re-grounding 2026-12-24)
- HYPOTHESIS: `git-messaging/` (re-grounding 2026-12-24; only if a task answers a filled link)

## Dependencies and Sequencing

- Depends on: PLAN-09, PLAN-16, PLAN-20
- It needs the workflow model of PLAN-15 and PLAN-16: `notify`, rights, deadlines (decided (owner, 2026-12-08)).
- Its reads follow the read-access ADR of PLAN-18 (owner, 2026-12-08): the open items of a recipient are
  `find(InboxQuery)` over the recipient's branch (Q20); the documents in a `notify` state are `find(DocumentQuery)`
  over PLAN-20's library index entry, per repository (Q25), and the holders of a role are
  `PersonDirectory.find(PersonQuery)` of PLAN-19 (`holders` no longer exists).

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. The inbound point of PLAN-08 "`git-store` cannot discard a failed draft" is out of date: `StoreWriter.discardDraft` exists (`StoreWriter.java:285`, since #174); use it, or otherwise avoid reuse, so a later send delivers no message of a failed one (`doc/concepts/messaging.adoc` ~:121-127 leaves its use to this plan).
2. The inbound point "GDR-INBOX-8 against GDR-GEN-8: amend one": `doc/requirements/git-messaging-inbox.adoc:100-102` already states GDR-INBOX-8 as an exception to GDR-GEN-8; what is left is whether GDR-GEN-8 should name the exception (`doc/requirements/general.adoc`, :394 also says the inbox does not exist yet) — the owner's word.
3. Deliverable 3: GDR-INBOX-7 (`git-messaging-inbox.adoc:88-91`) asks for a `find` over a query record holding the window, not `dueNotifications(since, until)`; build the finder form.
4. Deliverable 4: `doc/resources/diagrams/messaging-inbox-life-cycle.svg` already exists; the README embeds it, updated where the build differs.
5. Deliverable 1: PLAN-09 is shipped and archived; the model for the module is `git-messaging/` at HEAD (pom with its `module-layering` includes, `module-info`).
6. `doc/requirements/git-messaging-inbox.adoc` exists with GDR-INBOX-1 to -8 (observed, no longer a hypothesis).

## Re-grounding at `79ad6a6e` (cleanup, 2026-12-24)

The orchestrator re-read this spec against `main` at `79ad6a6e` (after #211, #212, #218, #220, #224). Where the text above
differs from a point below, the point below applies.

1. Deliverable 5 (a) stands and weighs more: once a refresh dropped the record and a later one published the older entry,
   no failure record is left, so `StoreIndex.isStale()` (:519) is `false` and a finder serves the older entry as current.
   `dropChanged` is called at `StoreIndex.java:816` (body :841-853), the visited set is :883-885, `known` :320-326. The test
   of this deliverable also asserts `isStale()`.
2. Deliverable 5 (b), (c), lines now: `git-store/doc/design.adoc` :2704-2705 (no source commit, no retry), :2707-2708 (still
   "in a `finally`"), :1153-1156, :1122-1123; `usage.adoc` :824-828.
3. `InboxQuery` is a finder over `StoreIndex`: it asks `isStale()` and reads one `StoreIndex.view()` (both new with #224).
4. Deliverable 3, tasks: `DocumentIndex` takes the definitions, one index, the clone and the catalogs and serves the kinds of
   one repository; `DocumentQuery` holds one `state` and no `notify` criterion. Read the states that notify from
   `Workflow.notify(state)` (`Workflow.java:918`) per kind and search each.
5. Deliverable 3, due notifications: `Deadlines.due` is gone. `DocumentQuery.withDueAtOrBefore` answers the unmet deadlines of
   the current state only, a review interval at its latest occurrence only. A window filtered from it merges several
   occurrences and leaves out a met deadline and a left state: the open point of PLAN-08's inbound list stays the owner's.
6. `StoreWriter.drafts` is replaced by `StoreWriter.draftFinder()` over `DraftQuery`; `discardDraft` is `StoreWriter.java:287`.
   A task carries the `TypedLink.DocumentLink`; a filled URI would need `LinkTemplate` of `git-messaging`, which is
   package-private.
7. The collection kinds are still per document, numbered and `main` (`DocumentCollection.java:50-66`), and the scope of
   `StoreIndex` handles only these (:781-800): the new kind touches both. The next free requirement is GDR-STORE-29.
8. Do not build on the link text form: PLAN-24 changes it. Pass `TypedLink` values.
9. With deliverable 5: the Javadoc of `StoreIndex.isStale` also says that it answers `true` from the report of a move until the
   refresh that follows has published (`invalidate`, :228-238), so a search beside a save can be `UNAVAILABLE` for a moment
   (landings/PLAN-20.md m2).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-10-messaging-inbox.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
