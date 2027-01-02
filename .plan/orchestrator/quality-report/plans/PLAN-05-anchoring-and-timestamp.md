# PLAN-05: Anchoring and RFC 3161 timestamps: a proof is checked against more than our own encoder

epic: quality-report
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on the anchoring of `git-store` and on `git-timestamp`. A provider named `checkpoints` loses its proofs, an empty note restarts a chain, a pushed checkpoint can name any path, every trusted certificate acts as a CA, and all tests read only tokens the tests made themselves.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Anchoring.** The highest checkpoint number, a provider called `checkpoints`, an empty note and a pushed name that is no reference name each end as documented, and the other pending versions are still anchored.
   Findings: STORE-E-10, STORE-E-11, STORE-E-12, SEC-D-4.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **Timestamps.** Only a CA certificate anchors a path, an unknown key of the section `timestamp` is refused, and a failed TLS check is told from an outage. `obtain` parses a token once.
   Findings: TS-4, TS-13, TS-16, TS-17.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **The missing tests.** Tokens made by OpenSSL are verified, and the refusals of the module each have a test.
   Findings: STORE-E-19, STORE-E-20, TS-2, TS-11, TS-12, TEST-3, NEW-tests-1.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents and Javadoc.** The runbook of the anchoring, the change of a provider, and the known gaps of `git-timestamp`, with the steps to verify a stored proof by OpenSSL.
   Findings: STORE-E-6, STORE-E-15, STORE-E-21, git-store-anchoring/small/1, git-store-anchoring/small/2, git-store-anchoring/small/3, git-store-anchoring/small/4, git-store-anchoring/small/5, git-store-anchoring/small/6, git-store-anchoring/small/7, TS-5, TS-6, TS-7, TS-8, TS-9, TS-18, TS-10, TS-15, TS-19, git-timestamp/small/1, git-timestamp/small/2, git-timestamp/small/3, git-timestamp/small/4, BUILD-4.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

None known. A question that comes up in the run goes to the owner through the question tool.

## Standing Constraints

- TS-17 applies the rule for unknown keys that `libraries-iteration-2` PLAN-65 gave the shared configuration: take its form and wording.
- A committed token comes with its certificate and without a private key.
- TS-17: `MessagingConfiguration` names an unknown key only when it matches `[A-Za-z0-9_.-]{1,64}`. Take the same form.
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

- A token made by OpenSSL verifies, and the same token with one changed octet does not.
- A checkpoint line that names no valid reference is `CHECKPOINT_UNREADABLE`, and the name is neither looked up nor printed.
- The OpenSSL steps of the guide were run once; the output stands in the pull request.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: an OpenSSL token can be committed and verified at any later date, because the verification judges the certificates at the time of the token — confirm/refute at `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimeStampTokens.java` § the path validation (verify-at-outline).
- OBSERVED: the sentences on the cost of the notes were updated by #315; nothing is left to correct — read at `7dded25e`, `git-store/doc/design.adoc` § _Cost of the notes_.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: git-store/doc/design.adoc:2563-2573

## Expected Surface

- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-timestamp.adoc`
- OBSERVED: `git-store/doc/LogMessages.adoc`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorEngine.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorNotes.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/AnchorVerification.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Checkpoints.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreConfiguration.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AnchorInterleavingTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/AnchorNotesTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/CheckpointsTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/SignedAnchorProviderTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreConfigurationTest.java`
- OBSERVED: `git-timestamp/README.adoc`
- OBSERVED: `git-timestamp/doc/design.adoc`
- OBSERVED: `git-timestamp/doc/extending.adoc`
- OBSERVED: `git-timestamp/doc/usage.adoc`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/Rfc3161AnchorProvider.java`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/SharedHttpClient.java`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimeStampRequests.java`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimeStampTokens.java`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimestampConfiguration.java`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimestampTransport.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/DerTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/ProductionTransportTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161AnchoringTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161VerifyTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TestTimestampAuthority.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampConfigurationTest.java`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampSecretsTest.java`
- HYPOTHESIS: `git-timestamp/src/test/resources/openssl/token.tsr` — new file
- HYPOTHESIS: `git-timestamp/src/test/resources/openssl/ca.pem` — new file

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `libraries-iteration-2` PLAN-65 (`StoreConfiguration`, documents of `git-store`) and PLAN-66 (`AnchorVerification`, tests). Both have landed (#314, #315).
- Adjacent to: a second note for one object (STORE-E-13), which PLAN-01 takes in `git-core`

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### STORE-E-10 | low | OPEN
- now: `store/Checkpoints.java:308` takes `latest.number() + 1` without a bound; `store/StoreReferences.java:174` reads at most nine digits; `checkpoint(int)` refuses only `< 1`. No test.
- fix: When the newest number is `MAX_VERSION_NUMBER` (999999999), make no checkpoint, log `GIT_STORE-118` with a named detail, anchor the pending versions and end `INCOMPLETE`.
- files: store/AnchorEngine.java (or store/Checkpoints.java); store-test/CheckpointsTest.java; git-store/doc/usage.adoc, design.adoc; doc/module-reference.adoc
- test: a remote with tag `checkpoints/999999999` and changed references; today `refs/tags/checkpoints/1000000000` is pushed.

#### STORE-E-11 | low | OPEN
- now: `retainedProofs` = `refs/anchoring/<provider>/proofs/` and `retainedCheckpoints` = `refs/anchoring/checkpoints/` (`store/StoreReferences.java:385-396`); `Checkpoints.repair` lists the latter as a prefix and deletes what is not the next number (`:348, 364-366`). `StoreConfiguration.java:365-372` accepts `anchor.provider: checkpoints`. No refusal, no test.
- fix: Refuse `anchor.provider` `checkpoints` as `MALFORMED` in `StoreConfiguration`.
- files: store/StoreConfiguration.java (also edited by 65); store-test/StoreConfigurationTest.java; git-store/doc/design.adoc:87-88, usage.adoc
- test: `StoreConfiguration.from` with provider `checkpoints` is `OK` today.

#### STORE-E-12 | low | OPEN
- now: `store/AnchorNotes.java:323-330` returns an empty array for an empty note, so `current()` (:272) gives a tip with an empty proof, which `signed` takes as the start of a chain (`store/SignedAnchorProvider.java` `obtain`, `previous.length > 0`).
- fix: `decode` returns `null` for an empty result, so the due check ends `INCOMPLETE` (no predecessor identified); extend the runbook line "not base64" by "or empty". The verification already rejects the note and exits 1.
- files: store/AnchorNotes.java; store-test/AnchorNotesTest.java; git-store/doc/usage.adoc:1298
- test: push an empty note as newest; today a second "sequence 1" proof is signed.

#### SEC-D-4 | low | OPEN
- now: `listedReference` passes the name of a pushed checkpoint to RepositoryReader.reference (git-store AnchorVerification.java:752-764); for a name JGit's isValidRefName refuses, CheckedReferences.exact hands it on to JGit's exactRef unchanged (git-core CheckedReferences.java:186-189). Branch 66 changes another method of this class.
- fix: Treat a line whose name does not start with refs/ or fails Repository.isValidRefName as unreadable (return false, which yields CHECKPOINT_UNREADABLE); the name is then neither looked up nor printed.
- files: git-store/src/main/java/de/cuioss/git/document/store/AnchorVerification.java, AnchorVerificationTest or VerifyAnchorsTest, git-store/doc/design.adoc
- test: a checkpoint listing `refs/../../x` (an existing file) or a name with control characters yields CHECKPOINT_UNREADABLE and exit 1

### Deliverable 2

#### TS-4 | low | OPEN
- now: `ts/TimeStampTokens.java` `parameters` (about :875-900) makes every `timestamp.trust` certificate a `TrustAnchor`; `checkPath` does no CA or validity check of an anchor. Neither `usage.adoc:128-133` nor `design.adoc` "certification path" says so (the recorded limit of 2026-11-30 is about algorithm constraints only).
- fix: Anchor paths only at certificates with `getBasicConstraints() >= 0` (direct comparison of the others stays), so a signer below a pinned non-CA certificate is untrusted; document that an anchor's validity is not checked. A v1 root without basic constraints would no longer anchor a path: say so.
- files: ts/TimeStampTokens.java; ts-test/Rfc3161VerifyTest.java; git-timestamp/doc/usage.adoc, design.adoc; doc/module-reference.adoc
- test: signer issued by a pinned non-CA certificate is `OK` today.

#### TS-13 | low | OPEN
- now: `TimeStampRequests.token` parses the `TSTInfo` (`ts/TimeStampRequests.java:180`) and `obtain` parses it again with a dead `catch` (`ts/Rfc3161AnchorProvider.java:222-228`); X.509 factory at `TimeStampTokens.java:346` and `TimestampConfiguration.java:179`; digest at `TimeStampRequests.java:118` and `TimeStampTokens.java:1006`.
- fix: `token` returns token octets and parsed `TstInfo`; delete the second parse and catch; one factory and one digest helper in the package.
- files: ts/TimeStampRequests.java, Rfc3161AnchorProvider.java, TimeStampTokens.java, TimestampConfiguration.java; ts-test/Rfc3161ObtainTest.java (callers of `token`)
- test: refactoring, existing tests

#### TS-16 | info | OPEN
- now: `ts/TimestampTransport.java:309` answers `rfc3161: authority unreachable` for any `IOException`; the class is nowhere logged.
- fix: append the simple class name of the exception to the detail at that place.
- files: ts/TimestampTransport.java; ts-test/Rfc3161ObtainTest.java, ProductionTransportTest.java; git-timestamp/doc/usage.adoc, design.adoc
- test: an authority with an untrusted TLS certificate; the detail names no exception today.

#### TS-17 | info | OPEN
- now: `ts/TimestampConfiguration.from` (:119-145) reads `url`, `trust`, `credentials` and ignores every other key. Branch 65 makes `git-store` refuse unknown keys in its own sections only (`<key> is unknown`); it does not reach `timestamp`, and its `ConfigurationTree` is package-private.
- fix: Same rule: any other key in the section `timestamp` is `MALFORMED`, `timestamp.<key> is unknown`. Plan after 65.
- files: ts/TimestampConfiguration.java; ts-test/TimestampConfigurationTest.java; git-timestamp/doc/usage.adoc, design.adoc; doc/requirements/git-timestamp.adoc; doc/module-reference.adoc
- test: a section with `credential` is `OK` today.

### Deliverable 3

#### STORE-E-19 | low | OPEN
- now: `store-test/SignedAnchorProviderTest.java:564-577` `defensiveCopy` unchanged; no test where the remote refuses a note push because another clone was faster (66's `noteOnAnotherTipIsTakenBack` moves the local tip, a different case); `Long.MAX_VALUE` is tested for `obtain` only (:276-290), not for the guard in `verify` (`store/SignedAnchorProvider.java:365`).
- fix: Delete `defensiveCopy`; add the two-writer race (second writer anchors in `beforePushTo`) and the verify case with a predecessor of sequence `Long.MAX_VALUE`.
- files: store-test/SignedAnchorProviderTest.java, AnchorNotesTest.java (or AnchorInterleavingTest.java)
- test: test only

#### STORE-E-20 | info | OPEN
- now: `MovableClock` is declared in six test classes (AnchorEngineTest, AnchorInterleavingTest, AnchorVerificationTest, CheckpointsTest, ScheduleFailureTest, SignedAnchorProviderTest).
- fix: one package-private fixture class for the clock and the repeated helpers.
- files: store-test/ (the six classes, one new)
- test: test only

#### TS-2 | low | OPEN
- now: `git-timestamp/src/test` holds Java only, no token of an independent tool; `TestTimestampAuthority` writes tokens with the main writer and constants; the design does not say the tokens are self-made.
- fix: Commit one or two OpenSSL-made tokens with their CA certificate (no private key), verify them, compare one request with a hex literal, and say in the design that all other tokens are self-made.
- files: git-timestamp/src/test/resources/ (new); ts-test/Rfc3161VerifyTest.java, Rfc3161ObtainTest.java; git-timestamp/doc/design.adoc
- test: test only

#### TS-11 | low | PARTLY
- now: at HEAD none of the listed cases has a test (no `NO_TOKEN`, `GRANTED_WITH_MODS`, other encapsulated content type, other imprint hash, `obtain` without nonce, non-CA intermediate, 16/256 bounds in `ts-test/`). Branch 66 closes the 256-path bound (`shouldExamineAtMost256Paths`).
- fix: Add the remaining seven cases: grant without token, `grantedWithMods`, content type other than `id-ct-TSTInfo`, imprint of another hash algorithm, `obtain` with a reply without nonce, non-CA intermediate, and 16 against 17 certificates.
- files: ts-test/Rfc3161ObtainTest.java, Rfc3161VerifyTest.java, TestTimestampAuthority.java
- test: test only

#### TS-12 | low | OPEN
- now: `ts-test/DerTest.java` `shouldSurviveRandomInput` still draws from `SecureRandom`; missing: BIT STRING without first octet, more than seven unused bits, empty with unused bits, BOOLEAN of wrong length, too large OID arc on reading, 60 seconds.
- fix: Draw the octets from a `cui-test-generator` generator and add the six cases.
- files: ts-test/DerTest.java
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
- part of this plan: the classes of `git-timestamp` only

#### NEW-tests-1 | low | PARTLY
- now: the two number cases are cured: #262 (merged after the reviewed commit) made the reader linear, and today's surefire reports in the 64 and 66 worktrees show 0.04 to 0.14 s for the 3 Mi digit cases (20 s limit). Left: `WorkflowStagesTest.java:247` keeps 3 s (0.24 to 0.47 s there today; the report's 1.8 s was with coverage), and `Rfc3161ObtainTest.java:336,444` keep the 800 ms deadline that must cover TLS and headers.
- fix: Raise the stages limit to 6 s and correct the Javadoc (`:229`); raise both timestamp deadlines to 3 s. `NumberBoundsTest` needs no change.
- files: git-forms/src/test/java/de/cuioss/git/document/forms/WorkflowStagesTest.java; git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java
- test: test only
- part of this plan: the two deadlines of `git-timestamp`

### Deliverable 4

#### STORE-E-6 | medium | PARTLY
- now: the reason reaches `Anchoring.reason()` and `GIT_STORE-111` (`store/AnchorEngine.java` `obtain`/`anchor`, `usage.adoc:985-991`). The runbook (`usage.adoc:1324-1340`) gives the repair only for `no proof predecessor is identified` and `BlobTooLargeException`. It names neither `signed: previous proof unreadable` nor `signed: clock behind the previous proof` (`store/SignedAnchorProvider.java:87,90`) as endings that never end by themselves, and not what stays over.
- fix: Add both refusals to the runbook with the same repair (set the notes reference back to the commit before the unusable note), and say that a checkpoint made under a clock that was ahead stays pending until its date.
- files: git-store/doc/usage.adoc
- test: document only

#### STORE-E-15 | low | PARTLY
- now: `git-store/doc/usage.adoc:1222` says `VerifyAnchors` verifies `signed` only (so does `git-timestamp/doc/usage.adoc:189`). No document describes a change of `anchor.provider` (searched git-store and git-timestamp docs).
- fix: Add a short usage section: after a change every subject is pending and is proven with that day's time; the former notes verify only with the former provider, which then reports `NO_PROOF` for newer subjects.
- files: git-store/doc/usage.adoc
- test: document only

#### STORE-E-21 | info | OPEN
- now: the statement (`design.adoc:2506-2516`) names no repository, and no document says a chain verifies in a fork or restored copy.
- fix: one sentence in the design with the advice of one anchor key per repository.
- files: git-store/doc/design.adoc
- test: document only

## git-timestamp

#### git-store-anchoring/small/1 | low | OPEN
- now: `git-store/doc/design.adoc:2692` "a listed Git tag, a version or a checkpoint tag"; `StoreReferences.listedByCheckpoint` excludes checkpoint tags.
- fix: "a listed Git tag, for example a version".
- files: git-store/doc/design.adoc
- test: document only

#### git-store-anchoring/small/2 | low | OPEN
- now: `design.adoc:2688` lists `SIGNATURE_INVALID` as a finding kind.
- fix: delete the row; add to `PROOF_REJECTED` (:2684): also a note that is no base64, outcome `SIGNATURE_INVALID`.
- files: git-store/doc/design.adoc
- test: document only

#### git-store-anchoring/small/3 | low | OPEN
- now: `design.adoc:2261` "no proof (a subject without a stored proof)" among the answers of _Verify_; a provider is never asked for such a subject.
- fix: delete it.
- files: git-store/doc/design.adoc
- test: document only

#### git-store-anchoring/small/4 | low | OPEN
- now: `design.adoc:2430` "the note on the newest anchored checkpoint or version", against `:2649` "the proof the newest notes commit added".
- fix: use the wording of :2649.
- files: git-store/doc/design.adoc
- test: document only

#### git-store-anchoring/small/5 | low | OPEN
- now: `store/StoreWriter.java:1034-1036` "A refusal of the provider or a failed push ... is logged once (GIT_STORE-111)"; a failed push is `GIT_STORE-112` (`store/AnchorNotes.java:455`).
- fix: name both records.
- files: store/StoreWriter.java
- test: document only

#### git-store-anchoring/small/6 | low | OPEN
- now: `store/StoreWriter.java:1061-1063` says the detail covers a JGit `LargeObjectException`; `RepositoryReader` converts it (`store/AnchorEngine.java` Javadoc of `prepare`).
- fix: name `CorruptObjectException` for an object too large to load.
- files: store/StoreWriter.java
- test: document only

#### git-store-anchoring/small/7 | low | OPEN
- now: `git-store/doc/LogMessages.adoc:59` "a copy of the chain outside Git", `design.adoc:2526-2527` "a copy outside Git"; ADR-0007:47 was corrected.
- fix: "the log pipeline can keep the hash of every proof".
- files: git-store/doc/LogMessages.adoc, design.adoc
- test: document only

#### TS-5 | low | PARTLY
- now: the time is visible since TS-1, and a time far from the commit is no finding by the owner's decision of 2026-12-27 (`git-store/doc/design.adoc:2448-2452`). `obtain` still compares the time with nothing (`ts/Rfc3161AnchorProvider.java:212-240`), and no git-timestamp document says that a wrong time stays for good.
- fix: Document it (the report's second option): an authority with a wrong clock gives a wrong time, the store never replaces the proof, the caller compares `Report.times()`.
- files: git-timestamp/doc/usage.adoc (Known gaps, :297)
- test: document only

#### TS-6 | low | OPEN
- now: accuracy is checked for its form and dropped (`ts/TimeStampRequests.java` `TstInfo.optionalFields`/`accuracy`); no document contains "accuracy"; policy is only said not to be requested (`design.adoc:160`).
- fix: Name both under Known gaps: neither is evaluated or reported, both can be read from the stored token.
- files: git-timestamp/doc/usage.adoc
- test: document only

#### TS-7 | low | OPEN
- now: "the token holds no revocation status of the time of stamping" still at `usage.adoc:299-300`, `design.adoc:460`, `ts/TimeStampTokens.java:101-102` and `:897`.
- fix: Write in all four places that a revocation list carried in the token is not evaluated.
- files: git-timestamp/doc/usage.adoc, design.adoc; ts/TimeStampTokens.java
- test: document only

#### TS-8 | low | OPEN
- now: `usage.adoc:128` "Trust an authority" and Known gaps say nothing about old certificates or renewal; `doc/duties.adoc:532` only says to pin the chosen authority.
- fix: "Add new certificates and never remove one a stored proof needs"; name the missing renewal under Known gaps.
- files: git-timestamp/doc/usage.adoc; doc/duties.adoc
- test: document only

#### TS-9 | low | PARTLY
- now: `usage.adoc:189` says `VerifyAnchors` verifies `signed` only. No document gives the steps to verify an `rfc3161` proof with a standard tool, although ADR-0007 says proofs are verifiable without the application.
- fix: Name the gap under Known gaps and give the steps (`git notes --ref=anchors/rfc3161 show`, base64 decode, `openssl ts -verify ... -token_in`, `-attime` for old tokens), with the OpenSSL manual cited and the commands run once.
- files: git-timestamp/doc/usage.adoc
- test: document only

#### TS-18 | low | OPEN
- now: `usage.adoc:54` and `design.adoc:140` say "read without following a symbolic link"; `NOFOLLOW_LINKS` covers the last element only (`ts/TimestampConfiguration.java:210-215`).
- fix: "the file itself must not be a symbolic link", naming a mounted secret as the common case (also the Javadoc at `TimestampConfiguration.java:58-59` and `Rfc3161AnchorProvider.java:108`).
- files: git-timestamp/doc/usage.adoc, design.adoc; ts/TimestampConfiguration.java, Rfc3161AnchorProvider.java
- test: document only

#### TS-10 | info | OPEN
- now: no document says that the proof is bound to a SHA-1 object id (searched `doc/`, module docs).
- fix: one sentence under Limits.
- files: git-timestamp/doc/usage.adoc (:289)
- test: document only

#### TS-15 | info | PARTLY
- now: the design names unused CRLs (:376), unevaluated further certificate identifiers and uninterpreted extension values (:283). Not named: versions, `digestAlgorithms`, unsigned attributes, `issuerSerial` and policies of the signing certificate attributes, serial number, `ordering`, `critical`.
- fix: list these once in the design, with the RFC 3161 sentence on extensions.
- files: git-timestamp/doc/design.adoc
- test: document only

#### TS-19 | info | OPEN
- now: `design.adoc:276-282` does not say that a defined `failInfo` beside a granted status is ignored; `ts-test/Rfc3161ObtainTest.java:664-666` asserts it.
- fix: say in the design that the status alone decides the grant.
- files: git-timestamp/doc/design.adoc
- test: document only

#### git-timestamp/small/1 (TS-14) | low | OPEN
- now: `git-timestamp/README.adoc:46-47` omits EasyMock (`git-timestamp/pom.xml:74-78`).
- fix: add EasyMock.
- files: git-timestamp/README.adoc
- test: document only

#### git-timestamp/small/2 (TS-14) | low | OPEN
- now: `git-timestamp/doc/extending.adoc:64-67` "Such a token is SIGNATURE_INVALID", without the condition on `tsa`.
- fix: use the sentence of `usage.adoc` (a token whose `tsa` is not a distinguished name).
- files: git-timestamp/doc/extending.adoc
- test: document only

#### git-timestamp/small/3 (TS-14) | low | OPEN
- now: "RFC 5035, 5.4" at `ts/TimeStampTokens.java:73, 389, 429`.
- fix: "RFC 5035, 2", as `design.adoc:417-418` cites it.
- files: ts/TimeStampTokens.java
- test: document only

#### git-timestamp/small/4 (TS-14) | low | OPEN
- now: `ts/SharedHttpClient.java:36-37` "stays reachable, as it was over the JDK default HttpClient".
- fix: "is reachable".
- files: ts/SharedHttpClient.java
- test: document only

#### BUILD-4 | low | OPEN
- now: git-timestamp has no META-INF/services file (module-info.java:43 `provides` only) and git-timestamp/doc/usage.adoc:104-109 does not say that on the class path StoreProviders.load finds nothing.
- fix: Add the sentence (or the services file).
- files: git-timestamp/doc/usage.adoc
- test: document only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-05-anchoring-and-timestamp.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
