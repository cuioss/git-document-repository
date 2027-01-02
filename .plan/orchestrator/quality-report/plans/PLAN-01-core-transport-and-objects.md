# PLAN-01: git-core: transport and objects answer with a result, and say what they do not check

epic: quality-report
workstream: WS-01

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on transport, objects and notes in `git-core`. Some inputs still end in an unchecked exception or a wrong success, a few details can repeat a URL, and several limits are written nowhere. This plan also gives the other modules the three checks they copy today, so the plans after it only call them.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Transport fails closed and names no secret.** A URL given as a remote never appears in a detail or a `toString`. An address that is no URI, a path below `//`, and an origin with more than an origin are refused. No permissive default of the JVM reaches a connection of the library. A path that is no repository does not act on the one around it.
   Findings: CORE-A-6, NEW-CORE-A-2, CORE-A-15, CORE-A-16, CORE-A-24, SEC-A-4, NEW-SEC-A-1, SEC-A-11/2.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **Objects and notes end as a result.** A damaged notes tree, a signer without a signature, a path with an unpaired surrogate and the zero id each give a documented outcome. A note is read with the bound of `readFile`.
   Findings: CORE-B-3, CORE-B-5, CORE-B-9, CORE-B-10, CORE-B-15, STORE-E-13.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Three shared checks are public.** The path check, the check whether two names collide on a file system that ignores case, and one predicate for bidirectional formatting characters (U+202A to U+202E and U+2066 to U+2069). Each has its tests here. `git-core` uses them itself where it holds the rule today; the callers in the other modules change in PLAN-03, PLAN-04, PLAN-06 and PLAN-08.
   Findings: STORE-A-15, STORE-A-6, STORE-D-7.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
4. **The missing tests.** Each refusal or rule named below gets the test it lacks.
   Findings: CORE-A-26, CORE-B-11, CORE-B-14, TEST-3.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
5. **Documents and Javadoc.** The limits and corrections below. And `doc/duties.adoc` links three times into `doc/quality-report/` (SEC-A-9, SEC-B-6, SEC-A-10), which leaves `doc/`: delete the three links and keep each statement with the source it rests on.
   Findings: CORE-A-11, CORE-A-12, CORE-A-13, CORE-A-14, CORE-A-17, CORE-A-18, CORE-A-18, CORE-A-19, CORE-A-20, CORE-A-22, CORE-A-22, CORE-A-23, CORE-B-12, CORE-B-6, CORE-B-7, CORE-B-8, CORE-B-13, CORE-B-16, SEC-A-5, SEC-A-9, DOCS-30.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

None known. A question that comes up in the run goes to the owner through the question tool.

## Standing Constraints

- The name `TextChecks` is a proposal. An existing public type of `git-core` that fits is better than a new one.
- `STORE-E-13` changes what `NotesChain` and its test hold since PLAN-66: read both first.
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

- No input named in deliverables 1 and 2 ends in an unchecked exception; each has a test that names the outcome.
- `grep -rn "quality-report" doc *.adoc *.md` outside `doc/quality-report/` finds nothing.
- A connection of the library fails on an untrusted certificate while the JVM default accepts every certificate and host name.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- OBSERVED: `doc/duties.adoc` is the only file outside the report and the ledger that links into it — read by `git grep quality-report` at `436cda02`.
- HYPOTHESIS: `connection.configure(null, null, null)` restores the verifying defaults of the JDK — confirm/refute by a test at `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java` § `VerifyingSession` (verify-at-outline).
- HYPOTHESIS: a fixture exists that triggers the SHA-1 collision detection behind a blob header — confirm/refute at `git-core/src/test/java/de/cuioss/git/document/core/InCoreWriterTest.java` § `CORE-B-14`; without one the case is left out and named (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `git-core/README.adoc`
- OBSERVED: `git-core/doc/LogMessages.adoc`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/extending.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/BlobStreams.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitCommitSigning.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitCoreLogMessages.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitOutcome.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/ReferenceUpdater.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RemotePolicy.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/package-info.java`
- OBSERVED: `git-core/src/main/java/module-info.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/BlobStreamsTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/CredentialEndToEndTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/GitNotesLimitTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/GitNotesTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/InCoreWriterTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RedirectEndToEndTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/ReferenceUpdaterTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RemotePolicyTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RepositoryOperationsRecordsTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderBlameTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/TrustedServerCertificate.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AnchorVerificationTest.java`
- HYPOTHESIS: `git-core/src/main/java/de/cuioss/git/document/core/TextChecks.java` — new file
- HYPOTHESIS: `git-core/src/test/java/de/cuioss/git/document/core/TextChecksTest.java` — new file
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/NotesChain.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/NotesChainTest.java`
- OBSERVED: `git-store/doc/design.adoc`

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `libraries-iteration-2` PLAN-65 (`InCoreWriter`, the documents of `git-core`) and PLAN-66 (`GitNotes`, the new `NotesChain`). Both have landed (#314, #315).
- Adjacent to: the package `worktrees` and `git-testing` (PLAN-02)

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### CORE-A-6 | low | OPEN
- now: an unknown remote renders its raw value: `checkRemote` returns NOT_FOUND `remote <value>` (JGitRepositoryOperations.java:1734-1741); the same value is in `target` of fetch, push and advertised, and in `transportFailure` (:1778-1802). `FetchInput.toString` and `PushInput.toString` print it (git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java, both records). No test passes a URL as remote.
- fix: one helper that renders `remote` only if `refs/remotes/<remote>` is a valid ref name, else a fixed placeholder; use it in every detail and both `toString` methods. A URL then never appears; `origin` renders as before.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java, git-core/src/test/java/de/cuioss/git/document/core/RepositoryOperationsRecordsTest.java, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: fetch and push with `https://user:token@host/repo.git` as remote: neither detail nor `toString` contains the token.

#### NEW-CORE-A-2 | low | OPEN
- now: `createClone` runs `git.fetch()` in the staging directory with no gc setting (JGitRepositoryOperations.java:813-848), then `publish` moves it. Checked in JGit 8.0.0 bytecode: `Transport.fetch` calls `Repository.autoGC`, and a background `GC.gc()` takes `gc.log.lock` before it checks whether collection is needed. No doc of git-core mentions the background collection.
- fix: write `gc.autoDetach=false` into the staging config before the fetch and unset it before publish (`gc.auto=0` alone is not enough: the lock is taken first). Describe the collection in design GDR-CORE-7 and the usage guide.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/doc/design.adoc, git-core/doc/usage.adoc, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: with `GC.setExecutor` set to an executor that never runs its tasks, a clone leaves no `gc.log.lock` (deterministic; restore the executor).

#### CORE-A-15 | low | OPEN
- now: `openRepository` still walks up with `findGitDir` for open, log, fetch and push (JGitRepositoryOperations.java:1818-1831). git-core/doc/usage.adoc:129 says "A path that holds no repository is NOT_A_REPOSITORY"; the `root` Javadoc of log, fetch, push names no walk-up. No design text accepts it.
- fix: walk up in `open` only; log, fetch and push end NOT_A_REPOSITORY for a path that is no working-tree root or git directory (the rule of the worktree operations, design.adoc ~1670). Fail closed; the store passes `clone.gitDir()` and is not affected. The smaller alternative is a document-only correction.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java, git-core/doc/usage.adoc, git-core/doc/design.adoc, doc/module-reference.adoc, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: push (and log, fetch) with a missing directory below a checkout is NOT_A_REPOSITORY and the remote is unchanged.

#### CORE-A-16 | low | OPEN
- now: `removeStaging` logs a failed removal at DEBUG without the path rule of a log record (JGitRepositoryOperations.java:776); the staging name is `.<clone>.staging-*` (:741). The usage guide does not name the leftovers.
- fix: log the failed removal at WARN with the path through a new `GitCoreLogMessages` record; describe in the guide that an ended process leaves `.<name>.staging-*` beside the clone and that they may be deleted while no clone runs.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/src/main/java/de/cuioss/git/document/core/GitCoreLogMessages.java, git-core/doc/LogMessages.adoc, git-core/doc/usage.adoc, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: a staging directory that cannot be removed logs the WARN record with its path.

#### CORE-A-24 | info | OPEN
- now: git-core/src/main/java/de/cuioss/git/document/core/RemotePolicy.java:55-63 accepts any path, query and user information; the class Javadoc only says "that host and port". No main code outside git-core calls `httpsOrigin`.
- fix: refuse an origin with a path other than empty or `/`, a query, a fragment or user information with IllegalArgumentException, naming no part of it (fail closed; smaller alternative: a Javadoc sentence).
- files: git-core/src/main/java/de/cuioss/git/document/core/RemotePolicy.java, git-core/src/test/java/de/cuioss/git/document/core/RemotePolicyTest.java, doc/module-reference.adoc
- test: `httpsOrigin(https://host/org)` throws; `https://host/` is accepted.

## git-core-objects.adoc

#### SEC-A-4 | low | PARTLY
- now: The credentials provider and http.sslVerify=false are closed. Left: a permissive JVM default HostnameVerifier or SSLSocketFactory still applies (git-core JGitRepositoryOperations.java:2172-2222 sets neither), while the Javadoc (:2166-2170), the guide and GDR-CORE-2 say every connection is verified.
- fix: In VerifyingSession.configure also call `connection.configure(null, null, null)` and set a hostname verifier that returns false (both exist on JGit 8.0.0 HttpConnection; the JDK calls the verifier only after its own name check failed). Mind the BoundConnection of TransferDeadline.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core tests and their TrustedServerCertificate helper (it sets the default socket factory, so tests need another way to trust the test certificate), git-core/doc/usage.adoc
- test: with a permissive JVM default verifier and factory, a fetch from a server with a wrong certificate is refused

#### NEW-SEC-A-1 | low | OPEN
- now: git-core JGitRepositoryOperations.java:2225 `new URIish(url)` in `checked`; JGit 8.0.0 URIish(URL) throws a raw RuntimeException for a URL that is no URI.
- fix: Call `url.toURI()` first, catch URISyntaxException and refuse the URL with RemoteRefusedException (needs a form that takes no URIish). No broad catch.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/src/main/java/de/cuioss/git/document/core/RemoteRefusedException.java
- test: JGitRepositoryOperationsTest: a URL with a blank or `|` is refused, no RuntimeException

#### SEC-A-11/2 (//host/share) | info | PARTLY
- now: A local-only policy still admits a path starting `//` for fetch and push (git-core RemotePolicy.java:95-96); only storing it for a bare clone is refused (git-core/doc/design.adoc:302-304).
- fix: Refuse a path starting `//` in `permits` for local-only.
- files: git-core/src/main/java/de/cuioss/git/document/core/RemotePolicy.java, RemotePolicyTest, git-core/doc/design.adoc
- test: RemotePolicyTest: `//host/share` is not permitted

## security-integrity.adoc

### Deliverable 2

#### CORE-B-3 | low | OPEN
- now: `NoteMap.read` (git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java:158) and `NoteMap.readTree` (:240) run outside `RepositoryReader`; read and write catch no ArrayIndexOutOfBoundsException. No cut-notes-tree test for read or write.
- fix: run both NoteMap sequences (load, get, set, writeTree) inside `RepositoryReader.read`, giving FAILED `CorruptObjectException`. This also turns the large-tree detail `LargeObjectException` into `CorruptObjectException` (as the writer does): update GitNotesTest.largeNotesTree, the Javadoc and design.
- files: git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java, git-core/src/test/java/de/cuioss/git/document/core/GitNotesTest.java, git-core/doc/design.adoc, doc/module-reference.adoc
- test: read and write on a cut root and a cut fan-out directory, both `TreeCut` values, return FAILED and leave the ref.

#### CORE-B-5 | low | OPEN
- now: `sign` calls `signObject` and checks nothing after it (git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java:566-568; same place in plan 65, shifted).
- fix: when `commit.getGpgSignature()` is null after signing, return FAILED (fixed detail, no commit inserted); state the rule in GitCommitSigning.
- files: git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java, git-core/src/main/java/de/cuioss/git/document/core/GitCommitSigning.java, git-core/doc/design.adoc, git-core/src/test/java/de/cuioss/git/document/core/InCoreWriterTest.java
- test: a signer that sets no signature yields FAILED, not OK.

#### CORE-B-9 | low | OPEN
- now: `GitNotes.read` returns `reader.open(note).getBytes()` unbounded (GitNotes.java:163); usage Limits has no note bound (the `MAX_NOTES` limit counts notes, not size).
- fix: read through `RepositoryReader.readBlob` with the 16 MiB of readFile; above it REFUSED_BY_POLICY.
- files: git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java, git-core/src/main/java/de/cuioss/git/document/core/GitOutcome.java, git-core/doc/usage.adoc, git-core/doc/design.adoc, doc/module-reference.adoc, git-core/src/test/java/de/cuioss/git/document/core/GitNotesTest.java
- test: a note one byte above the limit is REFUSED_BY_POLICY.

#### CORE-B-10 | low | OPEN
- now: `isValidPath` (RepositoryReader.java:2090-2100) and `InCoreWriter.checkEdit` (:355) do not look at surrogates; no test. Plan 65 edits InCoreWriter's overlap checks but not this.
- fix: one package-shared check for an unpaired surrogate: `isRepositoryPath` answers false, a delete or put is `edits: invalid path`. Say in the usage guide that a name that is not UTF-8 is listed decoded and cannot be used to read it back.
- files: git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java, git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java, git-core/doc/usage.adoc, git-core/src/test/java/de/cuioss/git/document/core/InCoreWriterTest.java, git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderTest.java
- test: delete of `a` + lone high surrogate beside a file `a?` is refused and `a?` stays.

#### CORE-B-15 | info | OPEN
- now: (1) `compareAndDelete` accepts the zero id (git-core/src/main/java/de/cuioss/git/document/core/ReferenceUpdater.java:353-400), an absent ref then falls to REJECTED `NEW`; no test. (2) a non-ASCII signature: `writeCommit` does not catch IllegalArgumentException, Javadoc names the signer only. (3) `RepositoryReader.read` (RepositoryReader.java:424) also converts an ArrayIndexOutOfBoundsException of the caller's code, not said. (4) damaged delta IllegalArgumentException is not in the failure analysis. (2)-(4) checked against code and docs, not reproduced.
- fix: refuse the zero id as NOT_FOUND on `expectedOldId`; document (2)-(4) in the design failure analysis and the Javadoc.
- files: git-core/src/main/java/de/cuioss/git/document/core/ReferenceUpdater.java, git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java, git-core/doc/design.adoc, git-core/src/test/java/de/cuioss/git/document/core/ReferenceUpdaterTest.java
- test: compareAndDelete of an absent ref with the zero id is NOT_FOUND.

#### STORE-E-13 | low | OPEN
- now: `git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java` `walkLevel`/`walkEntry` (:313-335) hands every note entry to a map, so the last entry of one object wins; the `GitNotes` Javadoc does not say so. `NotesChain` is on main and keeps the rule: its Javadoc (:40-42) states it, and `advance` reads a commit in full when an object has two paths (`isUnambiguous`, `readInFull`). `git-core/doc/design.adoc:1563-1565` and `git-store/doc/design.adoc:2570-2572` describe that full read; neither says such a tree is wrong. `NotesChainTest.twoPathsOfOneObject` (:228) pins "the last of them". `AnchorVerification.storedProofs` reads through `NotesChain`.
- fix: A second note entry for one object makes the notes tree malformed (`CorruptObjectException`) in `GitNotes` and `NotesChain`. `NotesChain` then throws where `isUnambiguous` is false instead of reading in full; remove the fallback (`known`, and `readInFull` if unused). Change the two design texts and the `NotesChain` Javadoc with it.
- files: git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java, git-core/src/main/java/de/cuioss/git/document/core/NotesChain.java, git-core/src/test/java/de/cuioss/git/document/core/GitNotesTest.java, git-core/src/test/java/de/cuioss/git/document/core/NotesChainTest.java, git-store/src/test/java/de/cuioss/git/document/store/AnchorVerificationTest.java, git-core/doc/design.adoc (GDR-CORE-10), git-store/doc/design.adoc (Cost of the verification), doc/module-reference.adoc
- test: flat and fan-out entry for one commit; today the report is clean with `proofs=1`. `twoPathsOfOneObject` then expects `CorruptObjectException`.

### Deliverable 3

#### STORE-A-15 | low | OPEN
- now: All duplicates and the gap remain: `SaveTrees.java:468-480` (`isWritablePath`) beside the check of `InCoreWriter`; the retry loops `ExplicitSave.java:555-577` and `DocumentFinalization.java:354-376`; `SaveAttempt.moveLocal` and `DocumentFinalization.moveMain`; `getSimpleName` (`SaveAttempt.java:337-340`) and `getName` (`:360`, `DocumentFinalization.java:442`); `StoreReferences.java:341-346` (`checkpoint`) has no upper bound while `version` has (`:275-283`), so `Checkpoints.java:308` would build a tag that `checkpointNumber` (`:356-364`) does not parse.
- fix: One public path check in git-core, one retry loop, one move-branch method (closes STORE-A-11 with it), one class-name form; `Checkpoints` ends a due check at the highest number with a non-success, no exception.
- files: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`, `git-store/src/main/java/de/cuioss/git/document/store/{SaveTrees,ExplicitSave,DocumentFinalization,SaveAttempt,StoreReferences,Checkpoints}.java`, `git-store/src/test/java/de/cuioss/git/document/store/StoreReferencesTest.java`
- test: `StoreReferencesTest` / `CheckpointsTest`: a foreign `checkpoints/999999999` ends the due checkpoint as a non-success. The rest is refactoring under the existing tests.
- part of this plan: the public path check of `git-core`

#### STORE-A-6 | low | OPEN
- now: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java:170-194` compares exact paths; `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java:311-373` then refuses the second spelling as `edits: duplicate path`, so the save ends `NOT_FOUND` with that detail. No git-store document explains it. Plan 65 does not close it.
- fix: Name the colliding path in `Conflicting`, using git-core's comparison key through a public collision check there (no copy in git-store), directory spellings included; GDR-STORE-4 (`doc/requirements/git-store.adoc:86`) requires every conflicting path. The document-only alternative (usage outcome table) leaves the requirement unmet. The same class applies to two documents bringing such names to `main` at a finalize.
- files: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`, `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`, `git-store/src/test/java/de/cuioss/git/document/store/ExplicitSaveTest.java`, `git-store/doc/design.adoc`, `git-store/doc/usage.adoc`, `doc/module-reference.adoc`
- test: `ExplicitSaveTest`: a draft path differing only in case from a path of the base ends `Conflicting` naming it.
- part of this plan: the public collision check of `git-core`

#### STORE-D-7 | low | OPEN
- now: `.../IdentityTrailers.java:106-110,344` and `git-forms/src/main/java/de/cuioss/git/document/forms/StageSet.java:94-98,593` (successor of `Workflow.java`) refuse U+202A-202E only. 65 does not change this.
- fix: add U+2066-2069 at both places; the simplest without a second copy is one public predicate in `git-core` used by both.
- files: the two classes above (plus a `git-core` class if shared), `.../Attestation.java:30` Javadoc; `git-store/src/test/java/de/cuioss/git/document/store/AttestationTest.java`, a `git-forms` `StageSet` test; `git-store/doc/design.adoc:2043`, `git-forms/doc/design.adoc:1572-1573`
- test: each isolate in a trailer value and in a transition id is refused.
- part of this plan: the public predicate of `git-core`

### Deliverable 4

#### CORE-A-26 | low | OPEN
- now: the only tests with `insteadOf` are about user information (UrlUserInformationEndToEndTest); no test sets `insteadOf`, `pushInsteadOf` or `pushurl` to a URL outside the policy.
- fix: add the three cases, each expecting REFUSED_BY_POLICY.
- files: git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: test only

#### CORE-B-11 | low | OPEN
- now: git-core/src/test/java/de/cuioss/git/document/core/ReferenceUpdaterTest.java:482 still `succeeded.isEmpty() || succeeded.contains(head.name())`.
- fix: assert that `succeeded` is not empty and holds the head.
- files: git-core/src/test/java/de/cuioss/git/document/core/ReferenceUpdaterTest.java
- test: test only

#### CORE-B-14 | low | OPEN
- now, per bullet: note too large to read: missing (only a large notes tree is tested); notes ref at a non-commit: missing; compare-and-swap and delete of a packed ref: missing; compare-and-swap against a real lock file: missing (the `.lock` files at :1023, :1077, :1099 are all for delete); blob-stream collision: missing; `copy` into a failing target: missing; blame over a cut tree: missing.
- fix: add the tests; `MalformedObjects.truncatedTree` and the lock-file helper exist. The large-note case follows CORE-B-9. A collision fixture that triggers detection behind a blob header may not exist; treat that case as optional.
- files: git-core/src/test/java/de/cuioss/git/document/core/GitNotesTest.java, git-core/src/test/java/de/cuioss/git/document/core/ReferenceUpdaterTest.java, git-core/src/test/java/de/cuioss/git/document/core/BlobStreamsTest.java, git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderBlameTest.java
- test: test only

#### TEST-3 | low | OPEN
- now: all ten named classes still lack `@EnableGeneratorController`; three more lack it at HEAD (`GitNotesLimitTest` draws through `TestCommits.name()`, `HermeticGitConfigurationTest` through `GitGenerators.distinctTexts()`, `OutputCheckForgedReportTest` through `OutputCheckTest.Document.generate()`). Plan 66 edits `Rfc3161VerifyTest` without adding it.
- fix: Add the annotation to the 13 classes.
- files:
  - git-core (1): git-core/src/test/java/de/cuioss/git/document/core/GitNotesLimitTest.java
  - git-testing (1): git-testing/src/test/java/de/cuioss/git/document/testing/HermeticGitConfigurationTest.java
  - git-forms (5):
    - git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/NameFieldTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/PersonalDataTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckForgedReportTest.java
  - git-timestamp (5):
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161AnchoringTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161VerifyTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampConfigurationTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampSecretsTest.java
  - git-messaging (1): git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingConfigurationTest.java
- test: test only
- part of this plan: the class of `git-core` only

### Deliverable 5

#### CORE-A-11 | low | OPEN
- now: `NoRemoteRepositoryException` and every other transport failure are UNREACHABLE (JGitRepositoryOperations.java:1788-1801). RepositoryOperations.java:297 says "if the remote did not answer"; git-core/doc/usage.adoc:498 "retry later"; doc/requirements/general.adoc:84 "cannot be reached". Only `fetchOverTransport` calls `setCheckFetchedObjects(true)`; no guide says so.
- fix: state that UNREACHABLE also covers an answer that cannot be used (no repository, incomplete, refused object), so a retry need not help; name in the guide that only fetchCommit switches the object check on.
- files: git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java, git-core/src/main/java/de/cuioss/git/document/core/GitOutcome.java, git-core/doc/usage.adoc, doc/requirements/general.adoc
- test: document only

#### CORE-A-12 | low | OPEN
- now: the wrong reason stands at JGitRepositoryOperations.java:2023-2028, git-core/doc/design.adoc:2827-2829 (GDR-CORE-21) and git-core/src/test/java/de/cuioss/git/document/core/CredentialEndToEndTest.java:72. Checked in JGit 8.0.0 bytecode: `TransportHttp` resets `authMethod` to NONE when the redirect host differs (or the URL has user info). No test redirects to another port.
- fix: say JGit drops the authentication for another host but keeps it for another port of the same host, and a new host could ask the provider again; add the port redirect test.
- files: git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java, git-core/doc/design.adoc, git-core/src/test/java/de/cuioss/git/document/core/CredentialEndToEndTest.java, git-core/src/test/java/de/cuioss/git/document/core/RedirectEndToEndTest.java
- test: test only (a redirect to another port gets no request; it passes today)

#### CORE-A-13 | low | OPEN
- now: git-core/doc/usage.adoc does not mention `http.extraHeader` or cookies. git-core/doc/design.adoc:1065 accepts them in GDR-CORE-7; GDR-CORE-21 says the fetch without credentials "is anonymous" and does not link it.
- fix: add a Limits bullet (configured headers and cookies are sent, also by an anonymous fetchCommit) and a link from design GDR-CORE-21.
- files: git-core/doc/usage.adoc, git-core/doc/design.adoc
- test: document only

#### CORE-A-14 | low | OPEN
- now: documented: a pinned commit is answered without contact (RepositoryOperations Javadoc of fetchCommit, design GDR-CORE-8). No document says a cache is one trust domain.
- fix: one sentence in Limits, design GDR-CORE-8 and the Javadoc: OK does not show that this URL serves the commit or that these credentials may read it; callers with different rights must not share a cache.
- files: git-core/doc/usage.adoc, git-core/doc/design.adoc, git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java, doc/duties.adoc
- test: document only

#### CORE-A-17 | low | OPEN
- now: git-core/doc/extending.adoc:24 and :78 name only FetchInput, PushInput, CloneInput. Same as CORE-B-13.
- fix: add `GitFetchCommitInput` in both places with a link to GDR-CORE-21.
- files: git-core/doc/extending.adoc
- test: document only

#### CORE-A-18 (a, range) | low | OPEN
- now: git-core/doc/design.adoc:16-17 "GDR-CORE-2 to GDR-CORE-16 are implemented".
- fix: delete that range statement; keep the remark on the GDR-CORE-1 limit.
- files: git-core/doc/design.adoc
- test: document only

#### CORE-A-18 (b, module texts) | low | OPEN
- now: git-core/doc/design.adoc:47 (RepositoryReader row) and git-core/src/main/java/module-info.java omit merge base and blame; module-info also omits blob streams and says "a file of a cached commit"; git-core/src/main/java/de/cuioss/git/document/core/package-info.java omits merge, compare-and-swap, notes.
- fix: name them; say readFile reads any git directory.
- files: git-core/doc/design.adoc, git-core/src/main/java/module-info.java, git-core/src/main/java/de/cuioss/git/document/core/package-info.java
- test: document only

#### CORE-A-19 | low | OPEN
- now: "before any contact" / "nothing was sent" also covers refused redirects: GitCoreLogMessages.java:88, git-core/doc/LogMessages.adoc:44-46, GitOutcome.java:67-69, RepositoryOperations.java:175 (fetch) and :246 (push).
- fix: "before any contact with the refused host".
- files: git-core/src/main/java/de/cuioss/git/document/core/GitCoreLogMessages.java, git-core/doc/LogMessages.adoc, git-core/src/main/java/de/cuioss/git/document/core/GitOutcome.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java
- test: document only

#### CORE-A-20 | low | OPEN
- now: the REFUSED_BY_POLICY Javadoc (GitOutcome.java:66-80) and git-core/doc/usage.adoc:499 still read as complete and lack fetch destination outside refs/, credentials without https, no URL, push spec outside mirrored namespaces, and also user info in the URL, remoteRef, foreign directory, non-smart server.
- fix: describe the kinds (remote or URL, destination or reference name, capability, directory, size limit) and refer to the operations instead of listing.
- files: git-core/src/main/java/de/cuioss/git/document/core/GitOutcome.java, git-core/doc/usage.adoc
- test: document only

#### CORE-A-22 (a, history) | low | OPEN
- now: git-core/doc/design.adoc:883 "The set replaces the limit ... 2026-11-24"; design.adoc:3305 "That recursion was the StackOverflowError"; git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java:1986 "the case that once recursed".
- fix: delete the historical parts; keep the current rule and why the double never handles its own delegate URL.
- files: git-core/doc/design.adoc, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: document only

#### CORE-A-22 (b, plan ids) | low | OPEN
- now: 17 `PLAN-02` references: JGitRepositoryOperationsTest (14), RedirectEndToEndTest, RemotePolicyTest, RepositoryOperationsRecordsTest (1 each).
- fix: delete the plan ids from names and comments.
- files: git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java, git-core/src/test/java/de/cuioss/git/document/core/RedirectEndToEndTest.java, git-core/src/test/java/de/cuioss/git/document/core/RemotePolicyTest.java, git-core/src/test/java/de/cuioss/git/document/core/RepositoryOperationsRecordsTest.java
- test: test only

#### CORE-A-23 | info | OPEN
- now: design GDR-CORE-7 has no sentence on a tracking reference that did not follow a push.
- fix: add it: push is OK when the remote took the update, also when the local tracking reference (in a library clone the branch itself) could not be written; the next fetch brings it.
- files: git-core/doc/design.adoc
- test: document only

#### CORE-B-12 | low | OPEN
- now: BlobStreams relies on `SHA1.newInstance().setDetectCollision(true)` and its Javadoc says a colliding content is caught (git-core/src/main/java/de/cuioss/git/document/core/BlobStreams.java, `PackStream`, ~:436). `sha1Implementation` appears nowhere in git-core.
- fix: state in the class Javadoc and in Limits that detection needs JGit's default SHA-1; `core.sha1Implementation=jdkNative` or the system property switches it off.
- files: git-core/src/main/java/de/cuioss/git/document/core/BlobStreams.java, git-core/doc/usage.adoc
- test: document only

#### CORE-B-6 | low | OPEN
- now: `git-core/README.adoc:14-16` and `git-core/doc/usage.adoc:19-20` name only the merge as the exception to `GitResult`. Plain values with checked exceptions: static members of `RepositoryReader`, `GitNotes.notes`, `InCoreMerger.mergedFiles`, and `NotesChain.advance` (public, returns a `SortedMap`, throws `IOException`).
- fix: name these as the second deviation, `NotesChain` included.
- files: git-core/README.adoc, git-core/doc/usage.adoc
- test: document only

#### CORE-B-7 | low | OPEN
- now: git-core/doc/design.adoc:545 "Nothing is inserted in either case." (GitCommitSigning Javadoc is correct.)
- fix: "No commit is inserted; blobs and tree stay as loose objects", link the Javadoc.
- files: git-core/doc/design.adoc
- test: document only

#### CORE-B-8 | low | OPEN
- now: git-core/doc/design.adoc:700 names `newMerger(repository)`; InCoreMerger.mergeTrees calls `newMerger(inserter, repository.getConfig())`.
- fix: state the call as it is, and that the caller owns and closes inserter and reader.
- files: git-core/doc/design.adoc
- test: document only

#### CORE-B-13 | low | OPEN
- now: as CORE-A-17 (git-core/doc/extending.adoc:24, :78); one fix closes both.
- fix: add `GitFetchCommitInput` in both places with a link to GDR-CORE-21.
- files: git-core/doc/extending.adoc
- test: document only

#### CORE-B-16 | info | OPEN
- now: design GDR-CORE-6 does not say the merged tree is unchecked; design.adoc:443 "One strictness everywhere keeps every written tree portable" stands.
- fix: one sentence in GDR-CORE-6: the merged tree is not checked for portable names; a commit through InCoreWriter's edits is.
- files: git-core/doc/design.adoc
- test: document only

#### SEC-A-5 | low | OPEN
- now: No document or code names Negotiate, Kerberos or useSubjectCredsOnly.
- fix: One limit bullet in git-core/doc/usage.adoc.
- files: git-core/doc/usage.adoc
- test: document only

#### SEC-A-9 | low | PARTLY
- now: doc/duties.adoc:291-294, :353-364 name javax.net.debug; the limit "Credentials in the JDK's HTTP log" in git-core/doc/usage.adoc names the logger only.
- fix: One sentence there.
- files: git-core/doc/usage.adoc
- test: document only

#### DOCS-30 | info | OPEN
- now: No design document has a section for GDR-GEN-6, 7 or 8.
- fix: Three short sections in git-core/doc/design.adoc.
- files: git-core/doc/design.adoc
- test: document only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-01-core-transport-and-objects.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
