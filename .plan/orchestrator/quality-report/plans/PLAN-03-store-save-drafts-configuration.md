# PLAN-03: git-store: a save names its conflict, and a writer opens only with what it was configured for

epic: quality-report
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on save, finalize, drafts, binaries and configuration in `git-store`. A collision of two names ends as `NOT_FOUND`, a lock is reported as an existing version, a negative time deletes every draft, and a provider that does not fit the configuration is not noticed.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **A save and a finalize say what happened.** A conflict of two spellings names the path (GDR-STORE-4), also for two documents at a finalize. A submodule entry does not fail the save of a step. The cause of a local reference that did not move, and of a version reference that was not created, is logged and answered. The rules the write path states twice are stated once.
   Findings: STORE-A-6, STORE-A-10, STORE-A-11, STORE-A-12, STORE-A-15.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Opening and configuration.** `open` refuses a missing or foreign anchor provider. The constructors of the configuration refuse what the file refuses. The expiry removes the parts an interrupted upload left.
   Findings: NEW-STORE-B-1, STORE-B-11, SEC-A-6.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **The missing tests.** Each refusal or rule named below gets the test it lacks.
   Findings: STORE-A-16, STORE-B-9, STORE-B-13, STORE-B-17, STORE-B-20.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents and Javadoc.** The corrections below; the text states what the code does.
   Findings: STORE-A-7, STORE-A-17, STORE-B-8, STORE-B-10, STORE-B-12, STORE-B-18, STORE-B-19, NEW-STORE-B-2, save/small/1, save/small/2, save/small/3, save/small/4, save/small/5, drafts/small/1, drafts/small/2, drafts/small/4, drafts/small/5, drafts/small/6, drafts/small/7, drafts/small/8, drafts/small/9, drafts/small/10, DOCS-10, DOCS-11, SEC-C-2.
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

- Saving `a.md` beside `A.md` of `main` answers `CONFLICT` and names the path; so does a finalize.
- No constructor of a configuration record accepts a negative time.
- An expiry deletes a leftover `incoming_*.pack` older than the cutoff and keeps a younger one.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- OBSERVED: nothing in `git-core` or `git-store` deletes `incoming_*.pack`, `insert_*` or `noz*.tmp` — read by search at `436cda02`.
- HYPOTHESIS: under the exclusive lock of the expiry no upload of this process writes such a file — confirm/refute at `git-store/src/main/java/de/cuioss/git/document/store/DraftExpiry.java` § the lock it takes (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/adr/0015-Binary_content_is_streamed_never_held_in_memory.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `git-store/doc/LogMessages.adoc`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/doc/extending.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Binaries.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BinaryCheck.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BinaryRef.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Checkpoints.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneOpening.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftExpiry.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftFinder.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DraftQuery.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreConfiguration.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreProviders.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreReferences.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/VerifyAnchors.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/BinariesTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/BinaryLimitsTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ConcurrentWritersTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/ExplicitSaveTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/FinalizeRepeatTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryGuardTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryRegistryTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/SaveReceiptTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/SaveStepTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreConfigurationTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreReferencesTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/WritePathSecretsTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-01, PLAN-05
- Overlaps with: `libraries-iteration-2` PLAN-65, which changes the same classes and has landed (#314); the documents of `git-store` with PLAN-05 and PLAN-04, which run before and after
- Adjacent to: index, listeners and signatures (PLAN-04)

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### STORE-A-6 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java:170-194` compares exact paths; `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java:311-373` then refuses the second spelling as `edits: duplicate path`, so the save ends `NOT_FOUND` with that detail. No git-store document explains it. Plan 65 does not close it.
- fix: Name the colliding path in `Conflicting`, using git-core's comparison key through a public collision check there (no copy in git-store), directory spellings included; GDR-STORE-4 (`doc/requirements/git-store.adoc:86`) requires every conflicting path. The document-only alternative (usage outcome table) leaves the requirement unmet. The same class applies to two documents bringing such names to `main` at a finalize.
- files: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`, `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`, `git-store/src/test/java/de/cuioss/git/document/store/ExplicitSaveTest.java`, `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`, `doc/module-reference.adoc`
- test: `ExplicitSaveTest`: a draft path differing only in case from a path of the base ends `Conflicting` naming it.
- part of this plan: the conflict that names the path

#### STORE-A-10 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java:639-671` (`View.paths`) lists gitlinks; `:802-816` (`baseContent`) excludes only trees, so reading a gitlink fails with `UncheckedIOException` and the save is `FAILED`. The sibling methods (`:585-603`, `:616-637`, `:748-783`) already leave gitlinks out. Plan 65 does not change the two methods.
- fix: Leave `FileMode.GITLINK` out of `paths` and `baseContent`, so `content` answers empty.
- files: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`, `git-store/src/test/java/de/cuioss/git/document/store/SaveStepTest.java`
- test: `SaveStepTest`: a step reads `content` and `paths` over a gitlink of the tip; both leave it out.

#### STORE-A-11 | low | OPEN
- now: `SaveAttempt.java:668-677` (`moveLocal`) and `DocumentFinalization.java:1183-1197` (`moveMain`) log a failed `RefUpdate` result at DEBUG only; `GIT_STORE-103` is written for an `IOException` only (`SaveAttempt.java:564-570`, `git-store/doc/LogMessages.adoc:106-110`). A restart removes a leftover lock file (`git-store/doc/usage.adoc`, _Limits_), nothing warns before it.
- fix: Log `GIT_STORE-103` as WARN for a failed result too, and for `main` after a finalize; reword the template to "after the accepted push" and name the result.
- files: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`, `.../DocumentFinalization.java`, `.../GitStoreLogMessages.java` (same directory), `git-store/doc/LogMessages.adoc`, `git-store/doc/design.adoc`, `git-store/src/test/java/de/cuioss/git/document/store/ExplicitSaveTest.java`
- test: A `.lock` file beside the branch (works as root): the save is `Saved` and the WARN is logged; one case for a finalize.

#### STORE-A-12 | low | OPEN
- now: `DocumentFinalization.java:1145-1156` turns every result other than `NEW` into `false`; `:510-512`, `:543-545` report `<reference>: exists`. The `finalizeVersion` Javadoc (`StoreWriter.java:775-780`) does not list this `REJECTED` cause. `SaveReceiptTest:440-474` asserts the outcome only.
- fix: Carry the `RefUpdate.Result` into the detail (for example `<reference>: not created (LOCK_FAILURE)`) and list the cause in the Javadoc.
- files: `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java`, `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`, `git-store/src/test/java/de/cuioss/git/document/store/SaveReceiptTest.java`, `git-store/doc/design.adoc`
- test: `SaveReceiptTest`: the locked reference asserts the detail.

#### STORE-A-15 | low | OPEN
- now: All duplicates and the gap remain: `SaveTrees.java:468-480` (`isWritablePath`) beside the check of `InCoreWriter`; the retry loops `ExplicitSave.java:555-577` and `DocumentFinalization.java:354-376`; `SaveAttempt.moveLocal` and `DocumentFinalization.moveMain`; `getSimpleName` (`SaveAttempt.java:337-340`) and `getName` (`:360`, `DocumentFinalization.java:442`); `StoreReferences.java:341-346` (`checkpoint`) has no upper bound while `version` has (`:275-283`), so `Checkpoints.java:308` would build a tag that `checkpointNumber` (`:356-364`) does not parse.
- fix: One public path check in git-core, one retry loop, one move-branch method (closes STORE-A-11 with it), one class-name form; `Checkpoints` ends a due check at the highest number with a non-success, no exception.
- files: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`, `git-store/src/main/java/de/cuioss/git/document/store/{SaveTrees,ExplicitSave,DocumentFinalization,SaveAttempt,StoreReferences,Checkpoints}.java`, `git-store/src/test/java/de/cuioss/git/document/store/StoreReferencesTest.java`
- test: `StoreReferencesTest` / `CheckpointsTest`: a foreign `checkpoints/999999999` ends the due checkpoint as a non-success. The rest is refactoring under the existing tests.
- part of this plan: the callers and the three merges inside `git-store`

### Deliverable 2

#### NEW-STORE-B-1 | low | OPEN
- now: `CloneOpening.java:181-201` compares nothing between `providers` and `configuration.anchor().provider()`; `StoreProviders.java:50-53` and `StoreWriter.java:177-181` do not say both must come from one configuration; `usage.adoc:143` shows the public constructor.
- fix: `open` returns `MALFORMED` (naming `anchor.provider`) when the configuration names a provider and `providers.anchor()` is absent or has another id. State the one-configuration rule at `StoreProviders` and `open`, which also covers the equal-key check of `select`.
- files: `git-store/src/main/java/de/cuioss/git/document/store/{CloneOpening,StoreWriter,StoreProviders}.java`, a test in `git-store/src/test/java/de/cuioss/git/document/store/` (for example `StoreProvidersTest`), `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`, `doc/module-reference.adoc`
- test: `anchor.provider: signed` with `new StoreProviders(signing, persons, null)`: `open` is `MALFORMED` (today `OK`).

#### STORE-B-11 | low | OPEN
- now: `StoreConfiguration.java:545-547` (`Drafts`), `:564-566` (`Fetch`), `:642-646` (`Anchor`), `:678-680` (`Signed`) check for null only; `from` requires positive values and at most 100 years. Plan 65 does not add the checks (same file).
- fix: The constructors apply the rule of `from` and throw `IllegalArgumentException`, as `Save` does.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreConfiguration.java`, `git-store/src/test/java/de/cuioss/git/document/store/StoreConfigurationTest.java`
- test: `new Drafts(Period.ofDays(-1))`, a zero `Fetch` and negative `Anchor`/`Signed` durations throw.

#### SEC-A-6 | low | OPEN
- now: Nothing in git-core or git-store deletes objects/incoming_*.pack, insert_* or noz*.tmp; GDR-STORE-7 requires the expiry to delete an old upload.
- fix: Under the exclusive lock of the draft expiry delete these three patterns directly below objects/ that are older than the cutoff.
- files: git-store/src/main/java/de/cuioss/git/document/store/DraftExpiry.java, DraftExpiryTest, git-store/doc/usage.adoc, git-store/doc/design.adoc
- test: DraftExpiryTest: an old leftover temporary file is gone after expireDrafts, a young one stays

### Deliverable 3

#### STORE-A-16 | low | PARTLY
- now: The double exists (`git-store/src/test/java/de/cuioss/git/document/store/ScriptedRepositoryOperations.java:127-148`); covered are the save push (`LostAnswerSaveTest`), the version push (`FinalizeRepeatTest:128-135`, `:181-222`) and the numbered first save (`LostAnswerNumberingTest`). No test loses the answer of the finalize's push of `main`.
- fix: Add that case with its repeat: one version, no second version commit.
- files: `git-store/src/test/java/de/cuioss/git/document/store/FinalizeRepeatTest.java`
- test: test only

#### STORE-B-9 | low | OPEN
- now: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryGuardTest.java:207-214` still compares equal paths; `:191-205` uses try/catch and does not require the exception. No other test covers two spellings. Plan 66 adds a test to the file and changes neither.
- fix: Compare a directory with a symbolic link to it and with a `..` spelling; use `assertThrows` in `removedOnFailure`.
- files: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryGuardTest.java`
- test: test only

#### STORE-B-13 | low | OPEN
- now: `BinaryLimitsTest` (`Checks` `:272-311`, `Transforms` `:313-`) and `BinariesTest` have no check or transform that throws or returns null. Neither plan changes `BinaryLimitsTest`.
- fix: Tests in which `update`, `accepted` and `apply` throw a specific exception and `apply` returns `null`; each asserts the same exception (NPE for null) and no upload reference.
- files: `git-store/src/test/java/de/cuioss/git/document/store/BinaryLimitsTest.java`
- test: test only

#### STORE-B-17 | info | OPEN
- now: `Uploads.java:447-453` lets one call claim a handle again, so one draft can name it at two paths; `doc/requirements/git-store.adoc:627` ("only once") and `usage.adoc:277` ("accepted once") do not say it, no test covers it.
- fix: Say "by one call only; that call may name it at more than one path", and pin it.
- files: `doc/requirements/git-store.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/Binaries.java`, `git-store/doc/usage.adoc`, `git-store/src/test/java/de/cuioss/git/document/store/BinariesTest.java`
- test: test only (behaviour exists): one handle at two paths is `OK`, two files of one blob.

#### STORE-B-20 | low | PARTLY
- now: The expiry is part of the run now (`WritePathSecretsTest.java:336-339`). Left: `Secrets.all()` (`:204-207`) holds neither authority nor subject of a caller (`TestPersonDirectory.caller` generates both), and the run has no upload and no open. Plan 65 edits the file without adding them.
- fix: Add authority and subject of every caller to the searched values, and an upload, an open and the draft with the handle to the run.
- files: `git-store/src/test/java/de/cuioss/git/document/store/WritePathSecretsTest.java`
- test: test only

### Deliverable 4

#### STORE-A-7 | low | OPEN
- now: Neither `StoreWriter.java:690-785` (Javadoc of `finalizeVersion`), `git-store/doc/design.adoc:890-891` ("so it names the approver") nor `git-store/doc/usage.adoc:487-535` says that a repeated or repaired finalize returns a version naming the first caller, and that the later attestation is in no commit. Since #305 this also holds for a second finalize of an unchanged state.
- fix: State it in the three places.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`, `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`
- test: document only

#### STORE-A-17 | info | OPEN
- now: `DocumentFinalization.java:843-857` (`mergedVersion`, previous `null`) walks the whole first-parent chain of `main`, `:870-886` (`baseline`) walks it again for `NUMBERED`, on every attempt of a first finalize under the transport lock. `git-store/doc/design.adoc` states no such cost.
- fix: Name the cost in the design of GDR-STORE-6.
- files: `git-store/doc/design.adoc`
- test: document only

# Part 2: git-store-drafts.adoc

#### STORE-B-8 | low | OPEN
- now: The closed flag is read only by the draft search (`CloneWrites.java:307`), the anchoring (`AnchorEngine.java:109`) and the retry pauses (`ExplicitSave.java:570`, `DocumentFinalization.java:369`). `StoreWriter.java:1338-1343` speaks of operations running during a close, not of later calls; `usage.adoc`, _Close does not wait_, likewise.
- fix: The simpler option: state at `close` that later calls are not checked and may still write and push, so the application stops its calls before it closes.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`, `git-store/doc/usage.adoc`
- test: document only

#### STORE-B-10 | low | OPEN
- now: `CloneOpening.java:181-196` never reads `configuration.repositories()`; `git-store/doc/design.adoc:179` says "The registry lists the repositories a store may open". No requirement asks `open` to enforce it (`doc/requirements/git-store.adoc:13-20`).
- fix: The simpler option: reword the design: the registry validates and lists, the application chooses what it opens.
- files: `git-store/doc/design.adoc`
- test: document only

#### STORE-B-12 | low | OPEN
- now: Neither `git-store/doc/usage.adoc` (_Upload and download a binary_, _Limits_) nor `doc/duties.adoc:311-321` says that uploads are unbounded in number and total and can fill the clone's volume.
- fix: Add the limit and the duty: the application bounds rate and number of uploads per user and runs the expiry often enough.
- files: `git-store/doc/usage.adoc`, `doc/duties.adoc`
- test: document only

#### STORE-B-18 | info | OPEN
- now: `BinaryCheck.java:52` and `git-store/doc/extending.adoc:468-469` say the buffer is reused, not that it must stay unchanged; `Uploads.java:424-431` writes the same buffer.
- fix: One sentence in both: the check must not modify the buffer.
- files: `git-store/src/main/java/de/cuioss/git/document/store/BinaryCheck.java`, `git-store/doc/extending.adoc`
- test: document only

#### STORE-B-19 | info | OPEN
- now: No document or Javadoc of git-store, `doc/` or git-directory says the clone needs a case-sensitive file system for its references.
- fix: The simpler option: say it in `usage.adoc`, _Limits_.
- files: `git-store/doc/usage.adoc`
- test: document only

# Not findings (test-table rows without an id, not counted)

Still true at HEAD: `ExplicitSaveTest` class comment says "one squash commit" (`:95`) and its unmoved-branch test is skipped for root (`:962-992`); `SaveTreesTest:290-299` tests `overlapping` with an overlap only; `ExplicitSaveBlobBoundTest` has no blob of exactly the limit; `StoreReferencesTest` has no checkpoint bound (see STORE-A-15); `BinaryLimitsTest:209-222` asserts no detail; `BinaryStreamingTest` measures no finalize; `TypedLinkTest` has no DEL/C1 case. Not checked: the crash row of `ConcurrentWritersTest`.

#### NEW-STORE-B-2 | low | OPEN
- now: A line without `namespaces` counts for commits and proofs (`AllowedSigners.java:62-63`). Neither `VerifyAnchors.java:45-46`, `:71-72` nor `usage.adoc:1189-1200` says the anchor file must not list the commit-signing key.
- fix: Say in both that the anchor file lists anchor keys only, and advise `namespaces="git-document-anchor"` and `namespaces="git"` on the lines of the two files.
- files: `git-store/src/main/java/de/cuioss/git/document/store/VerifyAnchors.java`, `git-store/doc/usage.adoc`, `doc/duties.adoc`
- test: document only

#### save/small/1 (STORE-A-8, GIT_STORE-101) | low | OPEN
- now: `git-store/doc/LogMessages.adoc:98-102` and `git-store/doc/design.adoc:697-699` say the save ended without a commit on the remote, also logged for `UNREACHABLE` and `FAILED` of a push that may have arrived.
- fix: Say that for these two outcomes the remote may hold the commit.
- files: `git-store/doc/LogMessages.adoc`, `git-store/doc/design.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java` (Javadoc at `:174-181`)
- test: document only

#### save/small/2 (STORE-A-8, GIT_STORE-106) | low | OPEN
- now: `git-store/doc/LogMessages.adoc:126-130`, `git-store/doc/design.adoc:1115-1117` and `GitStoreLogMessages.java:224-232` say nothing of it is on the remote; `main` may hold the version commit.
- fix: Same exception.
- files: `git-store/doc/LogMessages.adoc`, `git-store/doc/design.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- test: document only

#### save/small/3 (STORE-A-14, StoreOutcome person search) | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java:75` says "(GDR-STORE-24, not yet implemented)"; `GitPersonDirectory.find` exists.
- fix: Delete the statement.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java`
- test: document only

#### save/small/4 (STORE-A-14, general.adoc) | low | OPEN
- now: `doc/requirements/general.adoc:173` says "GDR-STORE-24, not met".
- fix: Delete ", not met".
- files: `doc/requirements/general.adoc` (plan 65 changes this file)
- test: document only

#### save/small/5 (STORE-A-14, outcome cause lists) | low | OPEN
- now: `StoreOutcome.java:48-53` (`REFUSED` lacks held branch and highest version number) and `:87-93` (`MALFORMED` lacks attestation, message, expected blob id, gitlink) read as complete.
- fix: Give the meaning of each outcome only and point to the outcome tables.
- files: `git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java`
- test: document only

#### drafts/small/1 (STORE-B-14, BinaryRef) | low | OPEN
- now: `BinaryRef.java:22-23` links `StoreWriter#draft(Caller, DocumentKey, List, Map, String)`, which does not exist (`StoreWriter.java:285` has no binaries).
- fix: Link `Binaries#draft`.
- files: `git-store/src/main/java/de/cuioss/git/document/store/BinaryRef.java`
- test: document only

#### drafts/small/2 (STORE-B-14, design overloads) | low | OPEN
- now: `git-store/doc/design.adoc:373` says `draft` and `newDraft` each have an overload with binaries.
- fix: Name `Binaries.draft` and `Binaries.newDraft`.
- files: `git-store/doc/design.adoc`
- test: document only

#### drafts/small/4 (STORE-B-16, implemented list) | low | OPEN
- now: `git-store/doc/design.adoc:11-36` lacks GDR-STORE-25, -28, -29, and also -30 and -31.
- fix: Add them.
- files: `git-store/doc/design.adoc`
- test: document only

#### drafts/small/5 (STORE-B-16, finders) | low | OPEN
- now: `git-store/doc/design.adoc:2891-2893`: "the finders themselves are in the modules above"; `DraftFinder` is in git-store.
- fix: Name `DraftFinder`.
- files: `git-store/doc/design.adoc`
- test: document only

#### drafts/small/6 (STORE-B-16, removed method) | low | OPEN
- now: `doc/requirements/git-store.adoc:505`: "That search must replace `StoreWriter.drafts`".
- fix: Delete the bullet.
- files: `doc/requirements/git-store.adoc`
- test: document only

#### drafts/small/7 (STORE-B-16, duration bound) | low | OPEN
- now: GDR-STORE-20 (`doc/requirements/git-store.adoc:394-398`) states no upper bound; the code and `design.adoc:2828` bound the durations at 100 years, and `drafts.expiry` must be subtractable (`StoreConfiguration.java:72-75`, `:286`).
- fix: State the 100 years for the durations.
- files: `doc/requirements/git-store.adoc`
- test: document only

#### drafts/small/8 (STORE-B-16, ADR-0015) | low | OPEN
- now: `doc/adr/0015-Binary_content_is_streamed_never_held_in_memory.adoc:146` heads "A higher process-wide stream-file threshold" over a text about a lowered one. Plan 66 edits the file, not this heading.
- fix: "A lower process-wide stream-file threshold".
- files: `doc/adr/0015-Binary_content_is_streamed_never_held_in_memory.adoc`
- test: document only

#### drafts/small/9 (STORE-B-16, "a path") | low | OPEN
- now: `git-store/doc/LogMessages.adoc:17` and `GitStoreLogMessages.java:28` list "a path" among what a message names; no template names a document or file-system path (`GIT_STORE-123` names `packed-refs.lock` or a reference prefix).
- fix: Delete "a path".
- files: `git-store/doc/LogMessages.adoc`, `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- test: document only

#### drafts/small/10 (STORE-B-16, historical sentence) | low | OPEN
- now: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryRegistryTest.java:426-427`: "Before the query and fragment hardening ...".
- fix: Delete the sentence.
- files: `git-store/src/test/java/de/cuioss/git/document/store/RepositoryRegistryTest.java`
- test: test only

#### DOCS-10 | low | OPEN
- now: The Javadoc of the constants (git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java:35-70), doc/requirements/general.adoc:150-160 and git-store/doc/usage.adoc:1262-1263 enumerate raising operations incompletely: UNAVAILABLE omits the search over a stale source and a closed writer, REFUSED omits a held branch, an exhausted version number and a call from a callback, INCOMPLETE omits the due check. Branch 65 adds another REFUSED bullet and does not close this.
- fix: Describe each constant by its meaning and leave the operation lists to the methods.
- files: git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java, doc/requirements/general.adoc, git-store/doc/usage.adoc
- test: document only

#### DOCS-11 | low | OPEN
- now: "GDR-STORE-24, not met" at doc/requirements/general.adoc:173 and "not yet implemented" at git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java:75.
- fix: Delete both remarks.
- files: doc/requirements/general.adoc, git-store/src/main/java/de/cuioss/git/document/store/StoreOutcome.java
- test: document only

#### SEC-C-2 | low | PARTLY
- now: No access sentence at DraftFinder, DraftQuery (DraftQuery.java:18-30), StoreIndex.snapshot or Attachments.open (Attachments.java:87 says only that `open` asks nothing), nor at the draft search in the guide; doc/duties.adoc "Decide who may read a draft" states the duty. Branch 65 adds the warning at Binaries.open only (Javadoc, guide, requirement, duties).
- fix: Put "whether the user may read it is the application's decision" at the four methods and into the guide's draft search.
- files: git-store/src/main/java/de/cuioss/git/document/store/DraftFinder.java, DraftQuery.java, StoreIndex.java, git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java, git-store/doc/usage.adoc
- test: document only
- part of this plan: the methods and the guide of `git-store`

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-03-store-save-drafts-configuration.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
