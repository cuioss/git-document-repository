# PLAN-07: git-forms: output, search and tools, and test documents that hold real text

epic: quality-report
workstream: WS-03

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on generated output, search, deadlines, attachments and the tools of `git-forms`, and TEST-1: 30 test classes take the content of their documents from fixed ASCII words, and three defects of the review lay exactly there.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Output and attachments.** A linked fragment is refused when it is saved, not later by the check. `attach` and `detach` refuse a malformed `gdr.files` and a name with an unpaired surrogate. A blob is asked for its size before it is read.
   Findings: FORMS-C-6, FORMS-C-7, FORMS-C-10, NEW-forms-c-1.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **Search and tools.** A search over an index that lacks a collection is refused. The tools escape invisible characters, name the schema as the cause of its fault and lose the argument without effect. `Deadlines.Tracked` prints no value.
   Findings: FORMS-C-8, FORMS-C-12, FORMS-C-13, FORMS-C-14, FORMS-C-17.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Test documents hold generated text.** One generator of user text: umlauts, surrogate pairs, characters with a meaning in YAML and AsciiDoc, long lines. The shared content helpers use it, then the classes that assert on a literal.
   Findings: TEST-1, TEST-3, NEW-tests-1, FORMS-C-19, git-forms-output/tests-table.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents and Javadoc.** The corrections below; the text states what the code does.
   Findings: FORMS-C-9, FORMS-C-11, FORMS-C-15, FORMS-C-18, NEW-forms-c-2, git-forms-output/small/1, git-forms-output/small/2, git-forms-output/small/3, git-forms-output/small/4, git-forms-output/small/5, git-forms-output/small/6.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

- FORMS-C-9: do `false`, an empty list and an empty mapping meet a deadline? Recommendation: yes, keep the code and document it. Ask before deliverable 4.

## Standing Constraints

- TEST-1 starts at the helpers the classes share. Convert a class only when it asserts on the literal; stop before 80 files and name the classes left.
- A defect the generator finds is fixed here when it is small, and reported otherwise.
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

- The two shared content helpers draw from the generator, and the seed of a failure is printed.
- A save over a linked fragment is `MALFORMED` with nothing committed.
- `VerifyOutput` takes six arguments, and its guide and the CI example say so.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
- HYPOTHESIS: the classes that assert on a literal of the shared helpers fit beside the other files within 80 — confirm/refute by counting the users of `git-forms/src/test/java/de/cuioss/git/document/forms/IntegrityFixtures.java` § the content helpers (verify-at-outline).
- HYPOTHESIS: PLAN-66 closed FORMS-C-16 with its design text and a test for a linked `document.yaml` — confirm/refute at `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`; add what is missing (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `git-forms/doc/design.adoc`
- OBSERVED: `git-forms/doc/usage.adoc`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachment.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/CiChecksApplicationClausesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/CloneReaderTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DeadlineRulesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DocumentSearchTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTemplateTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTransitionsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/IntegrityFixtures.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/NameFieldTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckForgedReportTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/PersonalDataTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/WorkflowStagesTest.java`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/UserTexts.java` — new file

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `libraries-iteration-2` PLAN-64 (`DocumentTransitionsTest`, `IntegrityFixtures`) and PLAN-66 (`DocumentIndex`, `DocumentSearchTest`). Start when both have landed.
- Adjacent to: schema and workflow (PLAN-06)

## Verified Findings

Checked at `436cda02` against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### FORMS-C-6 | low | OPEN
- now: The save side still reads a linked fragment or part as its target text: the `Overlay` of `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java:986-1021` does not override `irregular`/`irregularPaths`, while `OutputCheck.java:346-349,402-408` refuses the same entry. Neither 64 nor 65 changes this.
- fix: Let `Overlay` report an entry whose `attempt.mode(path)` is `SYMLINK` as irregular (and `irregularPaths` from `attempt.modes(directory)`), except the paths the step itself writes. A save over a linked fragment or part then ends `MALFORMED <path>: not a regular file`, nothing committed.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/TransitionStep.java; git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTransitionsTest.java; git-forms/doc/design.adoc (GDR-FORMS-4, "The attempt is refused", about line 1196); doc/module-reference.adoc
- test: `DocumentTransitionsTest`: a draft with `narrative/summary.adoc` put with mode `SYMLINK`, then `submit`, expects `MALFORMED` and an unchanged branch (today `OK`).

#### FORMS-C-7 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java:522-527` calls `reader.open` and then `loader.getSize()`. `git-core` `RepositoryReader.readBlob(ObjectReader, AnyObjectId, int)` (`RepositoryReader.java:1093-1102`) asks the size first; `CloneReader.java:800` already uses it. `git-forms/doc/design.adoc:1247` says "refused unread".
- fix: Replace the block in `SnapshotFiles.content` by `RepositoryReader.readBlob(reader, id, MAX_FILE_BYTES)`; an empty result throws `Unreadable(path, tooLarge())`.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java; git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java
- test: add a committed file above 16 MiB to `OutputCheckTest` (only the generated output and the status bounds are tested today). It passes before the change too, since only the memory use differs; test only.
- note (same pattern, outside the finding): `KindConfiguration.java:281` also opens before it asks the size.

#### FORMS-C-10 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java:355-373` checks the recorded kind only; `Reserved.files`/`block` (`Reserved.java:86-109`) read a non-mapping as empty, so `attach` overwrites a `gdr` or `gdr.files` that is no mapping and `detach` removes a malformed `gdr.files`. The state check before reads the branch, not the draft.
- fix: In `changed`, answer `MALFORMED <path>: gdr: no mapping` (or `gdr.files: no mapping`) before `entry.accept`; nothing written. Note that `attach` has uploaded the binary by then, as for its other draft refusals.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java; git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentsTest.java; git-forms/doc/design.adoc (attached files); doc/module-reference.adoc
- test: `AttachmentsTest`: a draft with `gdr.files: text`, then `detach` and `attach`, expect `MALFORMED` and an unchanged draft (today `OK`).

#### NEW-forms-c-1 | low | OPEN
- now: `Attachment.java:216-220` (`isText`) accepts a lone surrogate; `YamlWriter.java:239-241` throws `IllegalArgumentException` after `Attachments.java:181-186` uploaded the content. No test.
- fix: Refuse code points in `MIN_SURROGATE..MAX_SURROGATE` in `isText`; `attach` answers `INVALID` naming the argument, nothing read. Adjust the wording "without a control character" in Javadoc and usage.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/Attachment.java; git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentTest.java; git-forms/doc/usage.adoc; git-forms/doc/design.adoc; doc/module-reference.adoc
- test: `AttachmentTest`: a name and a media type with `\uD800` give `INVALID`.

### Deliverable 2

#### FORMS-C-8 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java:436-455`: record `Tracked` has no `toString`, so it prints `due`; `DocumentIndex.Due` hides it (`DocumentIndex.java:525-529`).
- fix: Add `toString` to `Tracked` with key, state, the rule's simple name and the status, without `due`.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java; git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java
- test: `DeadlinesTest`: `tracked.toString()` does not contain `tracked.due().toString()`.

#### FORMS-C-12 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java:271-286` escapes backslash, ISO control, line and paragraph separator only. Used by `ListDocuments` and `VerifyFourEyes` too. No test with a format character in a printed name.
- fix: Iterate by code point and also escape `Character.FORMAT` and `SURROGATE` (unpaired), as `\uXXXX` per UTF-16 unit; adjust the class Javadoc.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java; git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java; git-forms/doc/design.adoc (about line 1295); doc/module-reference.adoc
- test: `printable("a‮b​")` with U+202E and U+200B returns the escaped form.

#### FORMS-C-13 | low | OPEN
- now: `VerifyOutput.java:160` requires `per-document|numbered`; `:219,:292-294` only set a `Numbering` that does not change any path. `VerifyOutputTest.java:236-243` runs `numbered` on a per-document entry and expects 0. Design (`:1254-1260`), usage (`:1317`) and `doc/module-reference.adoc:318` present the argument as meaningful.
- fix: Delete the layout argument (6 arguments), with the constants `PER_DOCUMENT` and `NUMBERED`; replace the `numbered` test by one where an entry `R-001` mismatches (exit 1).
- files: git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java; git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/CiChecksApplicationClausesTest.java; git-forms/doc/design.adoc; git-forms/doc/usage.adoc; doc/module-reference.adoc
- test: `VerifyOutputTest`: the six-argument command line exits 0 (today usage error, 2).

#### FORMS-C-14 | low | OPEN
- now: `VerifyOutput.java:232-239` prints `MALFORMED collection: not a name segment` for every `IllegalArgumentException`; `DocumentLayout.java:122-128` also throws `gdr-split: a split property that is no name segment`.
- fix: Print `MALFORMED ` plus the exception's message, which names a rule and no value.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java; git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java
- test: schema with split property `details/summary`: the diagnostic names `gdr-split`, not the collection.

#### FORMS-C-17 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java:139-154` does not check the index; `StoreIndex.collections()` (`StoreIndex.java:573`) already tells which collections have a contributor. `Deadlines.statuses` (`Deadlines.java:132-157`) has the same gap. Plan 66 edits `DocumentIndex` but adds no check.
- fix: In the `DocumentIndex` constructor (and in `statuses`) throw `IllegalArgumentException` when `index.collections()` lacks a searched collection. No git-store change.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java; git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java; git-forms/src/test/java/de/cuioss/git/document/forms/DocumentSearchTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java; git-forms/doc/design.adoc; doc/module-reference.adoc (after plan 66)
- test: a search for two kinds over an index opened with one kind's contributor throws (today `OK` and empty).

### Deliverable 3

#### TEST-1 | low | OPEN
- now: no user-text generator exists in `git-forms` test code; `IntegrityFixtures.java:149-157` writes `"A summary.\n"` and a literal title; `DocumentTransitionsTest` passes `"First"`/`"owner"`. `GitGenerators.distinctTexts()` gives ASCII only. `doc/README.adoc:284-285` names only the doubles. Only `git-forms` is affected; the other modules are justified in the report.
- fix: Add one generator of user text (umlauts, surrogate pairs, characters with a meaning in YAML and AsciiDoc, long lines) to the git-forms test code, use it in the two content helpers, then in the classes that assert on the literals. Take this after 64 and 65, which edit `DocumentTransitionsTest`, `IntegrityFixtures` and `LoadedFileEditTest`.
- files (git-forms only; all under git-forms/src/test/java/de/cuioss/git/document/forms/):
  - new and helpers:
    - git-forms/src/test/java/de/cuioss/git/document/forms/UserTexts.java (new)
    - git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTransitionsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/IntegrityFixtures.java
  - classes with literal user content (change those that assert on it):
    - git-forms/src/test/java/de/cuioss/git/document/forms/AccessCheckTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/ActSaveTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentChecksTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentsAccessTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/AttachmentsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DistinctFromAfterVersionTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DocumentDirectoryTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DocumentSearchTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DocumentStatusTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTransitionsFinalizeRetryTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/FinalizeResumeByTransitionTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/ForeignVersionTagTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/FourEyesTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/FrozenStateTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/IdentityVerificationTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/LoadedFileEditTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/OperationTrailerTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/OwnFilesTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/PossibleTransitionsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/ReservedDirectoryTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/ReservedKeyTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/ReviewedRevisionTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/RunningNumbersTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/StageOperationsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/StateMergeTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/StatusOnSaveTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/TransitionBranchFaultTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VerifyFourEyesCompletenessTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VerifyFourEyesTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VersionRulesTest.java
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
- part of this plan: the classes of `git-forms` only

#### NEW-tests-1 | low | PARTLY
- now: the two number cases are cured: #262 (merged after the reviewed commit) made the reader linear, and today's surefire reports in the 64 and 66 worktrees show 0.04 to 0.14 s for the 3 Mi digit cases (20 s limit). Left: `WorkflowStagesTest.java:247` keeps 3 s (0.24 to 0.47 s there today; the report's 1.8 s was with coverage), and `Rfc3161ObtainTest.java:336,444` keep the 800 ms deadline that must cover TLS and headers.
- fix: Raise the stages limit to 6 s and correct the Javadoc (`:229`); raise both timestamp deadlines to 3 s. `NumberBoundsTest` needs no change.
- files: git-forms/src/test/java/de/cuioss/git/document/forms/WorkflowStagesTest.java; git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java
- test: test only
- part of this plan: the limit of the stages test

#### FORMS-C-19 | low | OPEN
- now: all three bullets apply. (1) `DeadlinesTest.java:173-174` asserts `dueAt.minusMillis(1).isBefore(dueAt)`. (2) `DeadlineRulesTest.java:499-504` turns `statuses` into a map; no test asserts the order of `Deadlines.java:155` (sort by due, then key). (3) no `@EnableGeneratorController` on `ListDocumentsTest`, `NameFieldTest`, `PersonalDataTest`, `VerifyOutputTest` (also counted in TEST-3).
- fix: Delete the empty assertion; assert `statuses` as a list with two keys out of order; add the four annotations (do this once, under TEST-3).
- files: git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/DeadlineRulesTest.java; (3) see TEST-3
- test: test only

#### git-forms-output/tests-table | low | PARTLY
(Rows of the part's "Tests" table that no finding above covers; not a numbered finding.)
- now: still missing: `CloneReaderTest` has no read of a file above the size bound and no read of a link's content; `DocumentTemplateTest` (`:170-177`) has no template tags inside a value or fragment and no value that adds a heading; `OutputCheckTest` has no missing blob. The `when` row is covered by `WhenReachabilityTest`.
- fix: Add these tests with the findings that touch the classes.
- files: git-forms/src/test/java/de/cuioss/git/document/forms/CloneReaderTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/DocumentTemplateTest.java; git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java
- test: test only

## tests.adoc

### Deliverable 4

#### FORMS-C-9 | low | OPEN
- now: `git-forms/doc/usage.adoc:785-786` says "holds a value"; `DocumentEntries.java:180-196` counts everything but absent, `null` and `""`. `git-forms/doc/design.adoc:2649-2650` says "whatever the value" and does not name `false` or empty containers; `usage.adoc:1160` counts an empty list as no value (for personal data). No test of `met-by` with `false`.
- fix: State at `met-by` in the usage guide that every value but `null` and an empty text meets it, `false`, an empty list and an empty mapping included, and advise a date or text field. Keep the code.
- files: git-forms/doc/usage.adoc; git-forms/src/test/java/de/cuioss/git/document/forms/DeadlineRulesTest.java (pin the rule)
- test: document only; the pinning test passes today.

#### FORMS-C-11 | low | OPEN
- now: `git-forms/doc/usage.adoc:929-963` streams to `response` with no word on the name or media type; `Attachment.java:208-220` excludes control characters only.
- fix: Add one bullet to "Attach a file": serve as a download, take the response media type from an allow-list, encode the display name for the header, never use it as a path.
- files: git-forms/doc/usage.adoc
- test: document only

#### FORMS-C-15 | low | PARTLY
- now: the rule is now stated: `git-forms/doc/usage.adoc:1813-1820` and `git-forms/doc/design.adoc:1938-1969` (keep the state or declare `migrate`; such a document is listed and found but not written). Left: neither says that it has no deadline; `Deadlines.java:165` matches declared states only, so it leaves the due search and `statuses`.
- fix: One sentence in the usage Limits bullet and in "A State the Workflow Does Not Declare": such a document has no deadline and is in neither the due search nor `statuses`.
- files: git-forms/doc/usage.adoc; git-forms/doc/design.adoc
- test: document only

#### FORMS-C-18 | low | OPEN
- now: all six statements are still there (rows below); 64, 65 and 66 change none of them.
- fix: correct each row.
- files: git-forms/doc/design.adoc; doc/requirements/git-forms.adoc; git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java
- test: document only

#### NEW-forms-c-2 | low | OPEN
- now: `git-forms/doc/usage.adoc:1313-1342` (Check the output from CI) and Limits say nothing about a changed template; only the `MISMATCH` row (`:1583-1585`) names "another template". `VerifyOutput` takes one template and excludes no document.
- fix: Say in both places: after a template change every report not saved since mismatches until its next save; a frozen document is never saved again, so keep the template of a kind that has frozen documents, and use a new kind for a new layout.
- files: git-forms/doc/usage.adoc
- test: document only

#### git-forms-output/small/1 | low | OPEN
- now: `git-forms/doc/design.adoc:2725` "`due` and `statuses` read the index and the clone only"; `Deadlines` has no `due`.
- fix: "`statuses` and the due search".
- files: git-forms/doc/design.adoc
- test: document only

#### git-forms-output/small/2 | low | OPEN
- now: `git-forms/doc/design.adoc:2733` "By the lane design decision of PLAN-29".
- fix: Delete the reference to the plan; keep the rule.
- files: git-forms/doc/design.adoc
- test: document only

#### git-forms-output/small/3 | low | OPEN
- now: `git-forms/doc/design.adoc:2666-2667` "from the commit the index holds for the source (`StoreIndex.commitId`)"; `Deadlines` takes it from the published view it read (`SourceEntries.commitId`).
- fix: Name the published view instead of `StoreIndex.commitId`.
- files: git-forms/doc/design.adoc
- test: document only

#### git-forms-output/small/4 | low | OPEN
- now: `git-forms/doc/design.adoc:3520` "the indexes of the stages and the deadlines", `:3537` "both contributors".
- fix: One library index entry and one contributor.
- files: git-forms/doc/design.adoc
- test: document only

#### git-forms-output/small/5 | low | OPEN
- now: `doc/requirements/git-forms.adoc:334` "must replace the entry types of the deadlines and the stages", `:339` "replace `Deadlines.due`".
- fix: State what the entry and the search must provide; delete the "replace" clauses.
- files: doc/requirements/git-forms.adoc
- test: document only

#### git-forms-output/small/6 | low | OPEN
- now: `git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java:255` display name says `<collection>/<number>.adoc`.
- fix: `<collection>/<number>/report.adoc`.
- files: git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java
- test: test only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-07-forms-output-search-and-generators.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
