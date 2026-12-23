# PLAN-28: Containment of a failing contributor after the retry of PLAN-11

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

PLAN-11 (#204, `e85c9a77`) made the index retry a document whose contributor threw, on every new commit of its source
(deliverable 6, WARN `GIT_STORE-117`). The landing analysis (`landings/PLAN-11.md`) found three majors in `git-store`
that this plan fixes: an exception of `IndexContributor.reads` escapes the failure record (R-1); a document that keeps
failing now keeps every listener from its commits, without bound (L3-1); and the consumer documents and Javadoc still
say the exception "reaches a caller once" (L3-2). The owner decided on 2026-12-22 (operator) to **change the
behaviour, not the requirement**: GDR-STORE-10 stays as written. Read GDR-STORE-10 and the git-store design sections of
the index and the listeners first; where this spec differs, they apply.

## Deliverables

1. **An exception of `reads` is a contributor failure (R-1).** `StoreIndex.contributeRecorded` calls
   `contents(contributor, blobs)`, and with it `contributor.reads(path)`, before the `try` that records a failure
   (`StoreIndex.java:818` at `e85c9a77`). An unchecked exception of `reads` is recorded for its document with the blob ids
   and the source commit, exactly as an exception of `contribute` is, and then propagates; an `IOException` of a blob read
   stays outside the record (`GIT_STORE-113`, the source is unread). No catch of a raw broad type: the recording stays a
   `finally` over a completion flag, or an equivalent that catches nothing.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A document that keeps failing never keeps the listeners from their commits (L3-1, owner 2026-12-22: change the
   behaviour).** At `e85c9a77`, `StoreEvents` (:295-305) calls `listeners.moved(moved)` only after the observers; an
   exception of an index's refresh leaves it uncalled, and the retry of a recorded document now throws on every commit of
   its source. Change it so GDR-STORE-10 holds as written: a listener left uncalled receives the commit with a later save,
   finalize or fetch that moves a reference, and only a NEWLY failing document delays it by at most one such operation; a
   document whose retry throws again does not delay it. The run decides the shape and records it in the landing (for
   example, the listeners are called before the exception of a recorded document's retry reaches the caller, or that
   retry's exception does not end the emission), and keeps the deadlock rule of #204: a thread that holds the lock of the
   indexes never waits for the lock of a subscription.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Documents and Javadoc state the retry (L3-2, R-2, L3-4).** Every place that still says a failed document is skipped
   "while its content is unchanged" or that the exception "reaches a caller once" states the retry on every new commit of
   the source and what deliverable 2 decides: `git-store/doc/usage.adoc` (:630-631, :786-788), `git-store/doc/extending.adoc`
   (:388-389), `git-store/doc/design.adoc` (:1067, :1179-1180, :1251-1254, :2548), `CommitListener.java` (:29-30),
   `StoreWriter.java` (:837), `StoreIndex.java` (:245, :533), all at `e85c9a77`, and the `git-store` paragraph of
   `AGENTS.md` if it no longer holds. `CommitListener.Subscription.close` (:77-80) and design :1162-1164 name the
   call from within an index call as a case where `close` does not wait (R-2). `IndexContributor.java:76-79` says what
   "never waits for a `CommitListener`" covers: the lock of this writer's indexes, not a writer of another clone (L3-4).
   - Skills: pm-dev-java:javadoc, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. The finder contract is tested on shipped code (landings/PLAN-19.md L2-2). `git-store/src/test/java/de/cuioss/git/document/store/PersonQueryTest.java` (:140-176 at `a6b18dfc`) checks the refusals of the test double `TestPersonDirectory`, so no defect of shipped refusal logic can fail it, and `git-store/doc/design.adoc` (:2182) cites one of them as a test of the finder contract. Move those cases to what `git-store` itself ships (the records `PersonQuery` and `TagCriteria` and any checking they own) or drop them, and make the design cite tests that exercise shipped code; the refusals of `GitPersonDirectory.find` stay tested in `git-directory`.
   - Skills: pm-dev-java:junit-core
   - Persona: implementer
5. The `git-timestamp` tests read a copy of the log records (handle-open 2026-12-23). `Rfc3161ObtainTest.logTexts` (:153), `Rfc3161VerifyTest` (:1477), `TimestampSecretsTest` (:128) and `TimestampConfigurationTest` (:399) iterate `TestLoggerFactory.getTestHandler().getRecords()` directly; the first failed with a `ConcurrentModificationException` while a mock-server thread logged. Each iterates `List.copyOf(...)`, as `AGENTS.md` asks. Test code only
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. Two false statements about the trailer tests of `git-store` (landings/PLAN-15.md L2-2, L3-5). `AttestationTest` (:41-43 at `b78ba393`) says it has a test per reserved key and names `Transition` and `Stage`; it has none for these two. Add both cases beside the ones of the other reserved keys. The design of GDR-STORE-13 (`git-store/doc/design.adoc`:1543-1544) names `IdentityTrailersTest` as a test of `git-forms`; it is a test of `git-store`
   - Skills: pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. A test method may
  declare `throws Exception` (owner, 2026-12-16). Every read of a commit, tree or blob goes through `RepositoryReader`
  of `git-core` (owner's repository pattern); no per-module copy.
- **Owner decisions are applied, not re-asked.** L3-1 is decided: change the behaviour, keep GDR-STORE-10. A question
  the spec does not settle goes to the owner through the question tool.
- **Requirements change only on the owner's word.** This plan changes no requirement.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module (`GitStoreLogMessages`), license headers through `-Ppre-commit`.
- A test that reads the records of the test log handler while another thread may still log reads a copy (`List.copyOf`).
- **No test verifies a document** (owner, 2026-12-04).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical
  commands in `CLAUDE.md`; `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- **The three review threads of #204 left unresolved at its merge** (CodeRabbit, 19:15 on `2ca3b319`, on
  `StoreIndex.java:865`, `ListenerDispatch.java:790` and `StateMerge.java:77`): the run replies on each with the commit of
  this plan that settles it (the first two), or with the reason it is out of scope and recorded as residue (the third,
  `StateMerge.malformedFiles`, R-3 of `landings/PLAN-11.md`), and resolves it.
- **Wait for the review bots' reviews of the final head** to finish, and run the review gate after them, before the
  merge is enqueued: in #204 three threads arrived two minutes before the merge.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A contributor whose `reads` throws for a document is called once for that document's content and source commit: the
  next refresh at the same commit skips it with WARN `GIT_STORE-117`, and a save that moves another source does not throw
  again (test that fails at `e85c9a77`).
- A contributor that keeps throwing for one document over at least three commits of its source, with a listener
  subscribed: the listener receives every one of those commits, at the latest with the operation after the first
  failure (test that fails at `e85c9a77`).
- The deadlock test of #204 (`StoreIndexTest.listenerAndContributorThatFetchDoNotDeadlock`) still passes.
- `close()` called from within a contributor while a call of that subscription runs on another thread returns without
  waiting (test).
- No sentence listed in deliverable 3 says "reaches a caller once" or "while its content is unchanged" without the retry.
- The three threads of #204 have a reply and are resolved.
- A grep of the main sources for a broad catch or broad throw finds only `LocalRepositoryExtension`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- No test of `git-store` asserts a refusal that only `TestPersonDirectory` produces; every test the design of GDR-STORE-22 and GDR-STORE-23 cites exercises a type `git-store` ships.
- No test of `git-timestamp` iterates or streams the live record list of the test log handler
- `AttestationTest` refuses an attestation with the key `Transition` and one with the key `Stage`; the design names the module of `IdentityTrailersTest` correctly

## Claim Labels

- OBSERVED: `StoreIndex.contributeRecorded` calls `contents(contributor, blobs)` at :818, before the `try` at :820; the
  failure is recorded in the `finally` only when `contribute` did not complete (read 2026-12-22 at `e85c9a77`).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: StoreIndex.java:818 contents, :820 try, :824-833 records only when contribute did not complete.
- OBSERVED: `StoreEvents` calls `listeners.queue(moved)` in a `finally` and `listeners.moved(moved)` after it (:295-305
  at `e85c9a77`); GDR-STORE-10 (`doc/requirements/git-store.adoc:140-143`) bounds the delay per newly failing document.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: StoreEvents.java:303 and :305; doc/requirements/git-store.adoc:140-143 bounds the delay per newly failing document.
- OBSERVED: `git-store/doc/usage.adoc:786-788` says the index skips the document "while its content is unchanged … so the
  exception reaches a caller once" (read 2026-12-22 at `e85c9a77`).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: the sentence is unchanged and now at git-store/doc/usage.adoc:815-817.
- HYPOTHESIS: calling the listeners before the exception of a recorded document's retry propagates keeps the lock rule of
  #204; verify before building on it.
  - verdict: unverifiable | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: forward claim; ListenerDispatch.java:486-488 and :787-795 already never wait for a subscription lock inside an index call, the new ordering does not exist yet.

## Expected Surface

- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/StoreEvents.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/CommitListener.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`
- HYPOTHESIS: `git-store/doc/usage.adoc`
- HYPOTHESIS: `git-store/doc/extending.adoc`
- HYPOTHESIS: `git-store/doc/design.adoc`
- HYPOTHESIS: `AGENTS.md`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/PersonQueryTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/TestPersonDirectory.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161VerifyTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampSecretsTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampConfigurationTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AttestationTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-19
- Runs after PLAN-19 (operator 2026-12-22): PLAN-19 rewrites the `git-store` main and test directories and its documents.
  Never in parallel with PLAN-19, PLAN-15 or PLAN-20 (each claims `git-store` files).

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Deliverable 3 also covers `ListenerDispatch.java:108-109` and `git-store/doc/design.adoc:2605-2607` (both "while its content is unchanged") and `StoreIndex.java:592`, which leaves out the commit condition.
2. The line numbers of the documents moved with #208: `usage.adoc` 815-817 (630-631 unchanged), `extending.adoc` 412-413, `design.adoc` 1073, 1185-1186, ~1257-1260, 2681, the `close` sentence ~1169-1171. The code lines are unchanged.
3. Deliverable 4 (the finder tests of `git-store`) is appended from `landings/PLAN-19.md`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-28-index-failure-containment.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
