# PLAN-04: git-store: an index never claims to be current when it is not, and a signature is read as OpenSSH reads it

epic: quality-report
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on index, listeners, schedules and signatures in `git-store`. An index of a closed writer still says it is current, a held commit can reach a listener, a fetch runs on after `close`, and the allowed signers accept lines that OpenSSH rejects.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Index, listeners and fetch.** A move whose reach is unknown on a held branch is queued and not delivered. An index of a closed writer is stale, and `isStale()` reads one state. `anchor()` inside a contributor and `fetch` after `close` are refused. A branch that a fetch rewinds is logged, and a shallow clone is told.
   Findings: STORE-C-7, STORE-C-9, STORE-C-10, STORE-C-11, STORE-C-13, STORE-C-14, SEC-B-12, SEC-B-15.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Signatures and trailers.** The store refuses what OpenSSH rejects, gives the right reason for an unsigned commit, treats an unreadable time as outside the validity, reads the key file bounded, and refuses direction isolates and unpaired surrogates through the check of `git-core`.
   Findings: STORE-D-4, STORE-D-5, STORE-D-6, STORE-D-7, STORE-D-8, STORE-D-18, STORE-D-20.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **The missing tests.** The helpers that exist several times become one.
   Findings: STORE-C-18, STORE-C-19, STORE-D-11, STORE-D-14, STORE-D-15, STORE-D-16, STORE-D-17, STORE-D-21, CORE-C-27, tests/small/1.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents and Javadoc.** The failure contract of index and listeners stands in one table.
   Findings: STORE-C-5, STORE-C-12, STORE-C-17, STORE-C-15, STORE-C-15, STORE-C-16, STORE-C-20/1, STORE-C-20/2, STORE-C-20/3, STORE-C-20/4, STORE-C-20/5, STORE-C-20/6, NEW-STORE-C-1, STORE-D-13, STORE-D-9, STORE-D-10, STORE-D-12, STORE-D-19, SEC-B-11, SEC-C-5, DOCS-24, DOCS-25.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

None known. A question that comes up in the run goes to the owner through the question tool.

## Standing Constraints

- **A finding is checked again before its fix.** One that no longer applies is named in the landing with what was read, and nothing is built for it. A finding that turns out larger than its text is reported, not grown.
- **Report file.** The quality report moves from `doc/quality-report/` into the ledger of this epic. Do not edit, move or link it, at either place: the landing message lists every finding of this spec as fixed, not applicable or left, and the orchestrator marks the report.
- **At most 80 changed files**, rewrites of the quality gate included. Count before the pull request is opened and before each push to it; when the plan would pass 80, leave the document-only findings to a follow-up and name them under Residue.
- Each change of behaviour starts with a test that asserts the right behaviour and fails before the change. A finding marked "test only" changes no main code; show that its test fails without the condition it holds.
- Write the smallest fix that closes the finding. A text that is written or changed states the current state, in sentences of at most 25 words.
- A change of behaviour updates the requirement, the design, the usage guide and the module's section in `doc/module-reference.adoc` in the same pull request.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method, `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`. Shared readers and checks live in `git-core`; no copy per module.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `isStale()` of an index answers `true` after its writer was closed.
- `ssh-keygen -Y verify` and the store agree on every line of allowed signers the tests hold.
- No commit of a held branch reaches a listener when its tip cannot be read, and none is lost.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: JGit 8.0.0 gives the time 0 for a committer line without a time — confirm/refute by a test at `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java` § the read of the committer time (verify-at-outline).
- OBSERVED: `BranchHold` is the one place that sees a fetched branch move, since saves, finalizes, due checks and the open fetch through it; `StoreWriter.fetch` only delegates — read at `7dded25e`, `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java` § `settle`.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: BranchHold.fetchFor called in SaveAttempt:173, DocumentFinalization:412, AnchorEngine:424, CloneSchedules:179

## Expected Surface

- OBSERVED: `doc/adr/0009-The_libraries_record_the_attestation_of_an_application_and_call_its_verifier_and_never_interpret_either.adoc`
- OBSERVED: `doc/concepts/evidence-and-companion-stores.adoc`
- OBSERVED: `doc/concepts/identity-and-signing.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `git-store/doc/LogMessages.adoc`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/doc/extending.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AllowedSigners.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorEngine.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Attestation.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Binaries.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CommitListener.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftFinder.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/FileSigningKeySource.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreClone.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreEvents.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AllowedSignersTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AttestationTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/CommitListenerTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ConcurrentWritersTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/FileSigningKeySourceTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/IndexInCallbackTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ScheduleFailureTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationOversizedTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreWriterSignatureTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/TagCriteriaTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/VerifySignaturesTest.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneOpening.java`

## Dependencies and Sequencing

- Depends on: PLAN-03
- Overlaps with: `libraries-iteration-2` PLAN-65 and PLAN-66, which have landed (#314, #315); the documents of `git-store` with PLAN-03, which lands first
- Adjacent to: anchoring (PLAN-05)

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### STORE-C-7 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java:475-478` `reaches` answers `true` on an `IOException`, also while held (`:453`, `:873`). The class Javadoc (`:73-74`) claims no held commit reaches a listener; `git-store/doc/design.adoc:1739-1740` states "delivered to as before", not as an accepted limit.
- fix: let `reaches` tell "unknown". `forMove` still queues the move; `walkOrDrop` treats unknown on a held branch like an unread walk (requeue, `missed`), so nothing is delivered and nothing is lost.
- files: `git-store/src/main/java/de/cuioss/git/document/store/ListenerDispatch.java`; `git-store/src/test/java/de/cuioss/git/document/store/CommitListenerTest.java`; `git-store/doc/design.adoc`
- test: held branch, unreadable tip, move the branch does not reach: nothing delivered; delivered once the branch reaches it again.

#### STORE-C-9 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java:257-263`: the task handed to `executor.execute` has no completion flag and logs nothing; a `ScheduledExecutorService` keeps the exception in a future nobody holds. `usage.adoc:1000-1002` and `design.adoc:2290` are now correct about the schedule going on, but say "logs no end".
- fix: completion flag plus `finally` in the handed task, one WARN with the alias (new record, next free `GIT_STORE-128`); no catch. The periodic anchoring goes on.
- files: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java`, `.../GitStoreLogMessages.java`; `git-store/src/test/java/de/cuioss/git/document/store/ScheduleFailureTest.java`; `git-store/doc/LogMessages.adoc`, `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: a throwing provider, a save with a registered schedule: the WARN is logged once.

#### STORE-C-10 | low | OPEN
- now: `isStale()` (`.../StoreIndex.java:674-675`) reads the index's own `closed`, set only by `StoreIndex.close()` (`:823-826`). `StoreClone.close()` (`.../StoreClone.java:247-265`) touches no index. `staleOnceClosed` covers closing the index only.
- fix: `StoreClone.close()` marks its `StoreEvents` closed; `isStale()` reads that flag too, so an index of a closed writer is stale for good.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreClone.java`, `.../StoreEvents.java`, `.../StoreIndex.java`; `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`; `git-store/doc/design.adoc` (GDR-STORE-22)
- test: open index, `writer.close()`, `assertTrue(index.isStale())`.

#### STORE-C-11 | low | OPEN
- now: `.../StoreIndex.java:675` reads `stale` then `holdsFailedDocument`; `refresh()` writes `holdsFailedDocument` first, `stale` second (`:895-896`). Reordering alone does not close both directions.
- fix: hold both flags in one volatile record, written once per change and read once by `isStale()`; where it turns stale, write it before `current.set` (`:891`).
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- test: none deterministic (a window of a few instructions); existing staleness tests guard it.

#### STORE-C-13 | low | OPEN
- now: a contributor runs after the clone locks are released, so `.../AnchorEngine.java:257` (`insideCallback()`) does not refuse it. `.../StoreWriter.java:1046-1050`, `.../AnchorEngine.java:223-224` and `git-store/doc/design.adoc:2584-2588` still say it is refused; `usage.adoc:1443` lists `anchor()` under refused calls.
- fix: make the code match the documents: `dueCheck` also answers `REFUSED` `anchor: refused inside a callback that holds a lock of the clone` while the thread holds the clone's index lock. This also covers a listener delivered under that lock; say so.
- files: `git-store/src/main/java/de/cuioss/git/document/store/AnchorEngine.java` (probe from `StoreEvents.indexLock()`), Javadoc of `StoreWriter.java`; `git-store/src/test/java/de/cuioss/git/document/store/IndexInCallbackTest.java`; `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: a contributor calls `writer.anchor()` during the refresh after a save: `REFUSED` (today `OK`).

#### STORE-C-14 | low | OPEN
- now: `.../CloneSchedules.java:150-173` `fetch` never reads `closed` (nor does `BranchHold`); a forgotten `FetchSchedule` goes on after `close()`.
- fix: `fetch` answers `REFUSED` `fetch: the writer is closed` once the clone is closed, before anything is fetched, as `anchor()` does.
- files: `git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java`, `.../StoreWriter.java` (Javadoc); `git-store/src/test/java/de/cuioss/git/document/store/ScheduleFailureTest.java`; `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: run the scheduled fetch after `writer.close()`: no transport call, `REFUSED`.

#### SEC-B-12 | low | PARTLY
- now: The key per repository and environment is stated (`doc/duties.adoc`, about lines 229-240). Left: a fetch that rewinds a branch logs nothing; only anchoring references are warned about (`GIT_STORE-120`, `FetchedAnchoring`). `StoreWriter.fetch` (`StoreWriter.java:1002-1004`) only delegates: `CloneSchedules.mirror` calls `BranchHold`, which moves each branch in `settle`/`move`. Saves, finalizes, due checks and `open` fetch through the same hold.
- fix: Log a WARN with alias and reference kind where the hold of a fetch moves a branch to a commit that does not contain the former tip (`BranchHold.settle`), so every fetching operation is covered.
- files: git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java, git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java, git-store/doc/LogMessages.adoc, git-store/doc/usage.adoc
- test: fetch after a rewound remote branch logs the record (unchanged)

#### SEC-B-15 | info | OPEN
- now: Only the CI verifications check for a shallow boundary (`AnchorVerification.java:333`, `SignatureVerification.java:325`, `VerifyFourEyes.java:375`); no fetch or open of the store does, and no document accepts this. `StoreWriter.java` only delegates: the fetch runs in `CloneSchedules.mirror` and `BranchHold`, the open in `CloneOpening`.
- fix: After a fetch or open, answer a non-success (`INCOMPLETE`, history is shallow) when the clone has a shallow boundary (unchanged).
- files: git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java, git-store/src/main/java/de/cuioss/git/document/store/CloneSchedules.java, git-store/src/main/java/de/cuioss/git/document/store/CloneOpening.java, git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java (Javadoc of the outcomes), git-store/doc/usage.adoc, git-store/doc/design.adoc
- test: set a shallow boundary on the clone, fetch is not OK (unchanged)

## security-identity.adoc

### Deliverable 2

#### STORE-D-4 | low | OPEN
- now: `.../AllowedSigners.java`: the principal field is never read (`parseLine`); `unquote` accepts unquoted values; `text.lines()` (`:232`) splits at a bare CR; `strip`/`Character.isWhitespace` take U+2003. The claim "never accepts a key OpenSSH would reject" stands in `git-store/doc/design.adoc:2127-2129` and the Javadoc `:62-66`, there said of namespaces.
- fix: refuse as `MALFORMED` a `!` in the principals, an unquoted option value, a CR that does not end a line and non-ASCII whitespace outside quotes; document that the principal is required and not compared.
- files: `git-store/src/main/java/de/cuioss/git/document/store/AllowedSigners.java`; `git-store/src/test/java/de/cuioss/git/document/store/AllowedSignersTest.java`; `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: one case per line shape expecting `MALFORMED` (today `VALID`).

#### STORE-D-5 | low | OPEN
- now: `.../SignatureVerification.java:678-686` takes `getRawGpgSignature()`, which also finds a message line; only `gpgsigHeaders(raw) > 1` is checked.
- fix: `gpgsigHeaders(raw) == 0` gives `UNSIGNED` before the JGit call.
- files: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`; `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationTest.java`
- test: unsigned commit with a message line `gpgsig abc` after text: `UNSIGNED` (today `NOT_SSH`).

#### STORE-D-6 | low | OPEN
- now: `committerTime` (`.../SignatureVerification.java:718-724`) is empty only for `CorruptObjectException`; a line without a time reads as epoch 0 (report's reproduction, not re-run). `usage.adoc:1484-1486` speaks only of a time that "cannot be read".
- fix: treat `Instant.EPOCH` as unreadable, so `OUTSIDE_VALIDITY` (also refuses a literal time 0); say so in design and usage.
- files: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`; `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationTest.java`; `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: `committer a <a>` signed with a key that has `valid-before` in the past: `OUTSIDE_VALIDITY`.

#### STORE-D-7 | low | OPEN
- now: `.../IdentityTrailers.java:106-110,344` and `git-forms/src/main/java/de/cuioss/git/document/forms/StageSet.java:94-98,593` (successor of `Workflow.java`) refuse U+202A-202E only. 65 does not change this.
- fix: add U+2066-2069 at both places; the simplest without a second copy is one public predicate in `git-core` used by both.
- files: the two classes above (plus a `git-core` class if shared), `.../Attestation.java:30` Javadoc; `git-store/src/test/java/de/cuioss/git/document/store/AttestationTest.java`, a `git-forms` `StageSet` test; `git-store/doc/design.adoc:2043`, `git-forms/doc/design.adoc:1572-1573`
- test: each isolate in a trailer value and in a transition id is refused.
- part of this plan: the trailers and the attestation; `StageSet` is FORMS-A-16/2 of PLAN-06

#### STORE-D-8 | low | OPEN
- now: `.../FileSigningKeySource.java:135-139` `Files.size` then `Files.readAllBytes`; no text on key file permissions. 66 adds a size-bound test only.
- fix: require a regular file (else `UNAVAILABLE` `signing: key unavailable`) and read bounded into one own buffer that is cleared (not `readNBytes(int)`, which leaves unzeroed chunks); one sentence on permissions (owner-readable only) in the guide.
- files: `git-store/src/main/java/de/cuioss/git/document/store/FileSigningKeySource.java`; `git-store/src/test/java/de/cuioss/git/document/store/FileSigningKeySourceTest.java`; `git-store/doc/usage.adoc`, `git-store/doc/design.adoc`
- test: a FIFO as key file returns within a deadline.

#### STORE-D-18 | info | OPEN
- now: `CommitHeader.accept` (`.../SignatureVerification.java:928-935`) takes every header line starting `parent `.
- fix: take parents only until the first other line after `tree`.
- files: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`; `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationOversizedTest.java`
- test: a commit above 16 MiB with a `parent` line after `committer`: it is not walked.

#### STORE-D-20 | low | OPEN
- now: `violatedByValue` (`.../IdentityTrailers.java:338-351`) does not test surrogates; 65 does not change it.
- fix: an unpaired surrogate in a value (attestation or operation) is `MALFORMED` (`value not valid Unicode`).
- files: `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java`; `git-store/src/test/java/de/cuioss/git/document/store/AttestationTest.java`; `git-store/doc/design.adoc`
- test: value `x` + U+D83D is `MALFORMED` (today saved as `x?`).

### Deliverable 3

#### STORE-C-18 | info | PARTLY
- now: a failed reference listing is tested now (`StoreIndexTest` 784-1000). The four tests `unreadableNewSourceStaysOut` (500), `truncatedTreeNewSourceStaysOut` (532), `truncatedTreeMovedSourceKeepsItsEntries` (568), `malformedCommitMovedSourceKeepsItsEntries` (607) still assert no `isStale()`; 66 does not add it.
- fix: add `assertTrue(index.isStale())` to the four (after 66 merges).
- files: `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`
- test: test only

#### STORE-C-19 | low | PARTLY
- now: the healthy commit after a failed walk is covered (`CommitListenerTest:848-885`). No test for: a listener closing its own subscription inside its call; a subscribed branch deleted and created again as its own listener sees it (the test at 2363 listens on `main`; `returnedBranch*` cover a branch taken out, not a deletion); a forced move onto an unrelated history; an index beside concurrent savers (`ConcurrentWritersTest` has no `StoreIndex`); a failing read in `reaches`, `tipOf`/`start` with an unreadable tip, `advanced`.
- fix: one test per point, starting with the self-closing listener.
- files: `git-store/src/test/java/de/cuioss/git/document/store/CommitListenerTest.java`, `.../ConcurrentWritersTest.java`
- test: test only

#### STORE-D-11 | low | OPEN
- now: `StoreWriter` has four `save` (511,539,587,613) and four `finalizeVersion` (786,807,850,875); `StoreWriterSignatureTest:323-380` calls two of each. `git-store/doc/design.adoc:2022` "two `save` and two `finalizeVersion`", `:2739` "both forms"; ADR 0009 line 38 "The four save and finalize methods".
- fix: call all eight; write "every `save` and `finalizeVersion`".
- files: `git-store/src/test/java/de/cuioss/git/document/store/StoreWriterSignatureTest.java`; `git-store/doc/design.adoc`; `doc/adr/0009-The_libraries_record_the_attestation_of_an_application_and_call_its_verifier_and_never_interpret_either.adoc`
- test: test only

#### STORE-D-14 | low | OPEN
- now: `assumeTrue` still at `git-store/src/test/java/de/cuioss/git/document/store/SshSignaturesTest.java:320-321`, `FileSigningKeySourceTest.java:148` (and 149, POSIX), `SignedAnchorProviderTest.java:712-713`; also `AllowedSignersTest.java:484-487` (`mkfifo`). 66 keeps them.
- fix: use `ExternalTools.assumeCrossCheck` for the `ssh-keygen` checks.
- files: the three test classes (after 66 merges)
- test: test only

#### STORE-D-15 | low | OPEN
- now: no symlink, gitlink or mode-change case in `SignatureVerificationTest`.
- fix: parameterised case over the three, each `OUTSIDE_PATHS`.
- files: `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationTest.java`
- test: test only

#### STORE-D-16 | low | OPEN
- now: every `VerifySignaturesTest` run passes one reference; `VerifySignatures.java:147-160` carries the code across them.
- fix: unsigned+valid in both orders gives `1`; unsigned+unknown gives `2`.
- files: `git-store/src/test/java/de/cuioss/git/document/store/VerifySignaturesTest.java`
- test: test only

#### STORE-D-17 | low | OPEN
- now: `AllowedSignersTest.validityInSystemZone` (~155) uses the machine zone; `oversizedFile` (422-437) has no file of exactly 64 KiB.
- fix: set and restore a non-UTC default zone; add the exact size, which is accepted.
- files: `git-store/src/test/java/de/cuioss/git/document/store/AllowedSignersTest.java`
- test: test only

#### STORE-D-21 | info | OPEN
- now: `SourceSignerTest.java:104`, `CommitSignatureTest.java:215` strip signatures; `SignatureVerificationTest.java:565`, `BranchHoldTest.java:376-380` write `gpgsig` by hand.
- fix: one package-private test helper beside `TestKeys`, independent of main code.
- files: a new `git-store/src/test/java/de/cuioss/git/document/store/` helper and the four test classes
- test: test only

#### CORE-C-27 | low | OPEN
- now: raw shapes remain in `git-store/src/test/java/de/cuioss/git/document/store/SignatureVerificationTest.java:379-383, :424-428`, `AnchorVerificationTest.java:1546-1556` and `BranchHoldTest.java:351-359` (`truncatedTree`, used also by `SignatureVerificationTest`:790). Neither 65 nor 66 changes these places.
- fix: Use `invalidTreeIdCommit`, `endsAfterTreeLineCommit`, `parentIsItsTreeCommit` and `truncatedTree(repo, name, TreeCut.IN_ID)` of `MalformedObjects`; keep raw text only where none fits; delete the local helpers.
- files: the three tests above (merge after 65 and 66, which edit `BranchHoldTest` and `AnchorVerificationTest`)
- test: test only.

#### tests/small/1 | low | OPEN
(Observations in the prose of tests.adoc, not numbered findings.)
- now: `git-store/src/test/java/de/cuioss/git/document/store/TagCriteriaTest.java:50` lowers with the host locale.
- fix: `toLowerCase(Locale.ROOT)`.
- files: git-store/src/test/java/de/cuioss/git/document/store/TagCriteriaTest.java
- test: test only

### Deliverable 4

#### STORE-C-5 | low | OPEN
- now: `git-store/doc/usage.adoc:730-750` (build and read the index) names neither `isStale()` nor `view()`; the method table `git-store/doc/design.adoc:1376-1385` lacks `isStale()`, `view()`, `snapshot()`, `close()`.
- fix: two bullets in the guide (ask `isStale()` before an answer that must be current; read several sources from one `view()`) and four table rows.
- files: `git-store/doc/usage.adoc`, `git-store/doc/design.adoc`
- test: document only

#### STORE-C-12 | low | PARTLY
- now: the two-writers-of-one-clone deadlock is moot: the index lock is per clone (`.../StoreEvents.java:165`, `RepositoryGuard.indexLock`), and `IndexContributor.java:83-92` states the limit (a writer of another clone waits). Left: `git-store/doc/extending.adoc:268-269` still says "never waits for a CommitListener" without it.
- fix: in the guide say "through a writer of the same clone", and that a contributor calls no writer of another clone; use the same words in the Javadoc ("through the writer of its index").
- files: `git-store/doc/extending.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- test: document only

#### STORE-C-17 | low | OPEN
- now: the contract is still told in `StoreIndex`, `IndexContributor`, `CommitListener`, `StoreEvents`, `ListenerDispatch` Javadoc, `design.adoc` (GDR-STORE-9/10), `usage.adoc`, `extending.adoc`; no normative table exists.
- fix: one table in `git-store/doc/extending.adoc` (what threw; what the caller sees; what the index holds; who is called when); cut the other guide texts to their own duty plus a link.
- files: `git-store/doc/extending.adoc`, `git-store/doc/usage.adoc`, `git-store/doc/design.adoc`, Javadoc of the classes above
- test: document only

#### STORE-C-15 (row 1, also small/1) | low | OPEN
- now: `git-store/doc/design.adoc:1904-1907` "the emission then ends before the listener dispatch", unqualified; `:1530` and `:1796` say listeners are called first for a recorded document.
- fix: name both cases or link to the one place.
- files: `git-store/doc/design.adoc`
- test: document only

#### STORE-C-15 (row 2, also small/2) | low | OPEN
- now: `git-store/doc/design.adoc:1403-1404` "Only a failure to read the clone's references keeps the whole previous index"; a contributor exception does too (`StoreIndex.java:898-904`).
- fix: name the contributor exception as well.
- files: `git-store/doc/design.adoc`
- test: document only

#### STORE-C-16 | low | OPEN
- now: `git-store/doc/design.adoc:1474-1475` "so the record names no pseudonym" and `:1652` "No message names a path, content, id or pseudonym"; `StoreIndex` logs the full source and `<collection>/<id>` (`GIT_STORE-117`), and an inbox source is `refs/heads/inbox/<pseudonym>`. `LogMessages.adoc:198-204` is correct; GDR-NFR-3 does not forbid pseudonyms.
- fix: state that `GIT_STORE-117` names source and key, with a per-key collection the readable key.
- files: `git-store/doc/design.adoc`
- test: document only

#### STORE-C-20/1 | info | OPEN
- now: `doc/concepts/evidence-and-companion-stores.adoc:154` "in-process listeners, such as the index".
- fix: "to the index and then to its in-process listeners".
- files: `doc/concepts/evidence-and-companion-stores.adoc`
- test: document only

#### STORE-C-20/2 | info | OPEN
- now: `.../StoreIndex.java:417-422` does not say that `OK` can be an index with an unread source, `isStale()` true.
- fix: add the sentence to `@return`.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- test: document only

#### STORE-C-20/3 | info | OPEN
- now: when the local branch cannot follow an accepted push (`.../SaveAttempt.java:568,675`) the listener gets the commit (`design.adoc:1736-1739`), the index reads the old tip and `isStale()` stays false (`behindFetched` is used by `AliasDocuments` only); no text says so for the index.
- fix: one sentence in the `isStale()` Javadoc and GDR-STORE-22: the index follows the local branches, which such a save leaves behind until the next fetch.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`, `git-store/doc/design.adoc`
- test: document only

#### STORE-C-20/4 | info | OPEN
- now: `.../StoreClone.java:213-215` turns `refs/tags/x` into `refs/heads/refs/tags/x`, which never fires.
- fix: state in the `subscribe` Javadoc that any name not below `refs/heads/` is taken as a branch name (or refuse a `refs/` name that is not `refs/heads/` with `IllegalArgumentException`).
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- test: document only

#### STORE-C-20/5 | info | OPEN
- now: a move with no new id is skipped (`.../ListenerDispatch.java:436-437`); `CommitListener` Javadoc does not say that a deletion calls no listener.
- fix: one sentence.
- files: `git-store/src/main/java/de/cuioss/git/document/store/CommitListener.java`
- test: document only

#### STORE-C-20/6 | info | OPEN
- now: `IndexContributor.java:113` states it for `reads`; nothing says `contribute` must depend on the document only.
- fix: one sentence on `contribute`.
- files: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- test: document only

#### NEW-STORE-C-1 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/StoreClone.java:230-234` "each logged at debug level"; an unread index source logs WARN `GIT_STORE-113` (`StoreIndex.java:931`), and an unread listener walk now logs WARN `GIT_STORE-127` and keeps the move.
- fix: name both WARNs and that the move stays queued.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreClone.java`
- test: document only

#### STORE-D-13 | low | PARTLY
- now: `git-store/doc/usage.adoc:1207-1220` and `doc/duties.adoc:81-83` now say which references to pass (main, newest checkpoint tag, notes, every branch with saves to verify). Left: `doc/concepts/identity-and-signing.adoc` ("check every commit on `main`") and no command that lists the branches.
- fix: add `git for-each-ref --format='%(refname)' refs/heads/` to the guide and link it from the concept.
- files: `git-store/doc/usage.adoc`, `doc/concepts/identity-and-signing.adoc`
- test: document only

#### STORE-D-9 | low | OPEN
- now: `git-store/doc/design.adoc:2044-2045` "tested before the list is copied"; `Attestation.of` (`.../Attestation.java:94-96`) copies first. Same words in the `IdentityTrailers` Javadoc `:48`.
- fix: limit the sentence to an attestation the application implements itself.
- files: `git-store/doc/design.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java`
- test: document only

#### STORE-D-10 | low | OPEN
- now: `git-store/doc/design.adoc:424-425`, `IdentityTrailers.java:97` and the `checkMessage` Javadoc say Git reads any line starting with `---` as the end. 65 moves the design text into a rules table and keeps the claim.
- fix: "the store's own rule, stricter than Git: Git ends at `---` followed by nothing or white space; the store refuses every line that starts with `---`".
- files: `git-store/doc/design.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java` (after 65)
- test: document only

#### STORE-D-12 | low | OPEN
- now: `doc/adr/0009-...adoc:21-27` describes ADR-0005 in the present tense with the dropped trailers; `:125` "as before"; `git-store/doc/design.adoc:422` "as before" (report's :403).
- fix: name lines 21-27 as the state ADR-0009 replaced; delete both "as before".
- files: `doc/adr/0009-The_libraries_record_the_attestation_of_an_application_and_call_its_verifier_and_never_interpret_either.adoc`, `git-store/doc/design.adoc`
- test: document only

#### STORE-D-19 | info | OPEN
- now: only `gpgsig ` headers are stripped (`.../SignatureVerification.java:137`); `git-store/doc/design.adoc:2183-2185` (Header form) does not name `gpgsig-sha256`.
- fix: name the difference there.
- files: `git-store/doc/design.adoc`
- test: document only

#### SEC-B-11 | low | OPEN
- now: The section "Restrict a signing key to paths" (git-store/doc/usage.adoc:811-856) does not say that an unsigned commit escapes the restriction; only doc/concepts/identity-and-signing.adoc:163 says "restricts what a restricted key signs, not who can push".
- fix: Put that sentence at the top of the section, with what does restrict a push (server rules per branch, required signatures).
- files: git-store/doc/usage.adoc
- test: document only

#### SEC-C-5 | low | PARTLY
- now: The sentence is at AccessCheck, DocumentTransitions, Attachments, Messaging, Inbox, InboxQuery; doc/duties.adoc "Rights and Content" states the duty. It is missing at StoreWriter, Binaries, StoreIndex, DraftFinder, PersonDirectory, DocumentIndex, Deadlines, GitPersonDirectory (class), WorkflowTasks, DueNotifications.
- fix: One common sentence in these class Javadocs.
- files: git-store/src/main/java/de/cuioss/git/document/store/{StoreWriter,Binaries,StoreIndex,DraftFinder,PersonDirectory}.java, git-forms/src/main/java/de/cuioss/git/document/forms/{DocumentIndex,Deadlines}.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/{WorkflowTasks,DueNotifications}.java
- test: document only
- part of this plan: the classes of `git-store`

#### DOCS-24 | low | OPEN
- now: Long sentences remain. A rough script count (method differs from the report, so not comparable) gives 32-44 % of sentences above 25 words in the git-core, git-store, git-forms and git-directory design documents.
- fix: Split sentences, usage guides first.
- files: git-core/doc/design.adoc, git-store/doc/design.adoc, git-store/doc/usage.adoc, git-forms/doc/design.adoc, git-directory/doc/design.adoc, git-directory/doc/usage.adoc, git-timestamp/doc/design.adoc
- test: document only
- part of this plan: the usage guide of `git-store`, and the design only where this plan edits a section

#### DOCS-25 | info | OPEN
- now: Class Javadoc is still long: DocumentTransitions about 3200 words, StoreIndex 1800, GitPersonDirectory 1400, StoreWriter 1100, RepositoryReader 1100.
- fix: Contract in the first two paragraphs, link the design for the rest.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java, git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java, git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java
- test: document only
- part of this plan: `StoreIndex` and `StoreWriter`

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-04-store-index-and-signatures.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
