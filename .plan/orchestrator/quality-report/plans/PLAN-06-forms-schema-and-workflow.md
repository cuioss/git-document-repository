# PLAN-06: git-forms: a schema the library cannot apply is refused when it is loaded

epic: quality-report
workstream: WS-03

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on schema, kinds, workflow and running numbers in `git-forms`. Several schema faults are accepted at load and then check nothing, or throw at first use. Two readers of blobs exist beside the shared one.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Schema and kinds.** A reserved key, a duplicate anchor, a format at a place where it checks nothing, a split property with an unusable name, a reserved collection and a size limit above `int` each end as `MALFORMED` at load, naming the rule and no value.
   Findings: FORMS-B-7, FORMS-B-8, FORMS-B-9, FORMS-B-10, FORMS-B-11, FORMS-B-12, FORMS-B-17, DIR-B-11.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **Workflow.** A stage name refuses direction isolates through the check of `git-core`. A changed file mode of a completed stage is the same violation as changed content.
   Findings: FORMS-A-16/2, FORMS-A-16/3.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The missing tests.** A generator drives the YAML readers with random and mutated input; no input ends in an undocumented exception.
   Findings: FORMS-B-13, SEC-D-7/3.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents, Javadoc and the diagram of a transition.** The corrections below; the text states what the code does.
   Findings: FORMS-B-14/small/1, FORMS-B-15/small/3, FORMS-B-15/small/4, FORMS-B-15/small/5, FORMS-B-15/small/6, FORMS-B-15/small/7, FORMS-B-16/small/8, FORMS-B-16/small/9, FORMS-B-16/small/10, FORMS-B-19/small/11, FORMS-B-19/small/12, FORMS-A-6, FORMS-A-10, FORMS-A-11, FORMS-A-12/small/2, FORMS-A-13/small/4, FORMS-A-16/5, DOCS-14, DOCS-26, NEW-DOCS-1, DOCS-29, SEC-B-14, SEC-C-2, SEC-C-7, NEW-STORE-A-1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

None known. A question that comes up in the run goes to the owner through the question tool.

## Standing Constraints

- FORMS-A-5 is closed: #317 removed `distinct-from`.
- FORMS-A-13 and DOCS-14 are one diagram: change it once.
- SEC-D-7/3: `ReviewRecords.decode`, new with #317, is one more reader of YAML; the generator run covers it.
- PLAN-07 lands first and makes the change in `OutputCheck` that FORMS-B-12 names, and the two sentences of DOCS-26 and NEW-DOCS-1. What is done is named as done.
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

- Each schema fault of deliverable 1 has a test that loads it and reads `MALFORMED` and the reason.
- A schema whose `examples` hold an object with `$anchor` still loads.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: the accepted schemas of FORMS-B-7 to FORMS-B-11 and B-17 behave as read — they were not reproduced again; confirm/refute by the failing test first at `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java` § `problem` (verify-at-outline).
- OBSERVED: the review rule of #317 compares pseudonyms — read at `7dded25e`, `git-forms/src/main/java/de/cuioss/git/document/forms/ReviewUnit.java` and `TransitionGuards.java`.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: ReviewUnit.java:176-199, TransitionGuards.java:471-476

## Expected Surface

- OBSERVED: `doc/adr/0008-Documents_are_schema-driven_YAML_data_with_AsciiDoc_fragments_and_generated_output.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/resources/diagrams/transition-run.svg`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `git-forms/doc/LogMessages.adoc`
- OBSERVED: `git-forms/doc/design.adoc`
- OBSERVED: `git-forms/doc/extending.adoc`
- OBSERVED: `git-forms/doc/usage.adoc`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/AccessRequest.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentLayout.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/FormSchema.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/GitFormsLogMessages.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ListDocuments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaResources.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/StageChecks.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/StageSet.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerificationRequest.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/package-info.java`
- OBSERVED: `git-forms/src/main/java/module-info.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/CatalogFieldCheckTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ConfigurationNamesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DocumentLayoutTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/KindConfigurationTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ReservedKeyTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/SchemaResourceReferencesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/SchemaValidatorTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/StageOperationsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/StageSetTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ValidationSecretsTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/YamlDocumentCodecTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/YamlReaderTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/ReviewUnitTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-01, PLAN-07
- Overlaps with: `libraries-iteration-2` PLAN-64, which changes the transitions and their documents and has landed (#317); the documents of `git-forms` with PLAN-07, which lands first
- Adjacent to: `distinct-from` (FORMS-A-5), which PLAN-64 removes

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### FORMS-B-7 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java:588-601` takes split parts from the root's own `properties` only; `declaresReserved` (`:608-630`) reads `properties` and `required`, not `dependentRequired`. `ReservedKeyTest` has neither case.
- fix: For every split property name, check the property schema of that name in the root and in every schema applied in place to it. Let `declaresReserved` also refuse `gdr` as a key or a listed name of `dependentRequired`. Both end as `MALFORMED` with the existing `RESERVED` reason.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java; git-forms/src/test/java/de/cuioss/git/document/forms/ReservedKeyTest.java
- test: two new rows of `ReservedKeyTest.declaring()`: a split part described through `allOf` of the root, and `dependentRequired` naming `gdr`; both load today.

#### FORMS-B-8 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaResources.java:107` (`$id`) and `:130` (`$anchor`, `$dynamicAnchor`) keep the first by `putIfAbsent`; no check refuses a second. No test.
- fix: In `SchemaChecks.problem`, over the schema objects only (`index` also walks literal values of `examples` etc., so a check there would refuse data), refuse a second `$anchor`/`$dynamicAnchor` of one name in one resource and a second `$id` of one resolved URI, the root's included. Result `MALFORMED` with a reason that quotes nothing.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java, SchemaResources.java (expose the resolved base/id); git-forms/src/test/java/de/cuioss/git/document/forms/SchemaResourceReferencesTest.java; git-forms/doc/design.adoc; git-forms/doc/usage.adoc
- test: duplicate `$id` and duplicate `$anchor` expected `MALFORMED`; both load today.

#### FORMS-B-9 | low | OPEN
- now: only the personal mark is position-checked (`git-forms/src/main/java/de/cuioss/git/document/forms/SchemaFields.java:601-607`, `holdsUnreachableMark`); the formats `gdr-person`, `gdr-tag`, `gdr-link` are checked for spelling only (`SchemaChecks.checkPrefix`).
- fix: Apply the same "applied but describes no field" walk to a schema with one of the three formats and refuse it at load with its own reason. `gdr-catalogs` is covered, since it stands only beside `gdr-link`.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/SchemaFields.java, SchemaChecks.java; git-forms/src/test/java/de/cuioss/git/document/forms/CatalogFieldCheckTest.java (or ConfigurationNamesTest.java); git-forms/doc/design.adoc; git-forms/doc/usage.adoc
- test: `gdr-person` below `propertyNames` and `gdr-tag` below `not` expected `MALFORMED`; both load today.

#### FORMS-B-10 | low | OPEN
- now: `FormSchema.parse` accepts any split name; `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentLayout.java:126-130` throws `IllegalArgumentException` (`isSegment`, `:459`). `git-forms/doc/design.adoc:848-849` documents the throw; ADR-0008:228 still says any name but `gdr`.
- fix: Refuse the name in `FormSchema.parse` as `MALFORMED` (`gdr-split: a split property that is no name segment`), delete the split-property loop of the constructor, and correct both documents.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java, DocumentLayout.java, FormSchema.java (Javadoc); git-forms/src/test/java/de/cuioss/git/document/forms/DocumentLayoutTest.java, SchemaValidatorTest.java; git-forms/doc/design.adoc; git-forms/doc/usage.adoc; doc/adr/0008-Documents_are_schema-driven_YAML_data_with_AsciiDoc_fragments_and_generated_output.adoc
- test: split property `details/summary` expected `MALFORMED` from `FormSchema.parse`; today `OK`.

#### FORMS-B-11 | low | OPEN
- now: `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java:351` checks the name pattern only. `DocumentEntries.java:94-101` throws; `ListDocuments.java:343-346` has its own guard (`NO_COLLECTION`).
- fix: Ask `DocumentCollection.of` in `KindConfiguration.kind` and refuse with its detail as `MALFORMED`. Then delete the guard of `ListDocuments` (unreachable, since it reads through `kinds.yaml`) and name `main` and `checkpoints` at `git-forms/doc/design.adoc:108-110`; adjust `:3581-3582`.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java, ListDocuments.java; git-forms/src/test/java/de/cuioss/git/document/forms/KindConfigurationTest.java, ListDocumentsTest.java (`reservedCollection`, `:321-335`); git-forms/doc/design.adoc; git-forms/doc/usage.adoc
- test: `collection: main` and `collection: checkpoints` expected `MALFORMED` at load; today `OK`.

#### FORMS-B-12 | low | OPEN
- now: own blob reads at `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java:280-290` and `OutputCheck.java:521-527`; `CloneReader` and `ListDocuments` already use `RepositoryReader.readBlob`.
- fix: Call `RepositoryReader.readBlob(reader, blob, MAX_FILE_BYTES)` at both places; an empty answer is the existing "too large" refusal. A JGit unchecked failure then arrives as `CorruptObjectException`, hence as a result.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java, OutputCheck.java
- test: existing size-limit tests of `KindConfigurationTest` and `OutputCheckTest` (refactoring).

#### FORMS-B-17 | low | OPEN
- now: no check of a size limit's range in `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java` (`problem`, `:173-215`); no test.
- fix: Refuse `minLength`, `maxLength`, `minItems`, `maxItems`, `minProperties`, `maxProperties`, `minContains`, `maxContains` above `Integer.MAX_VALUE` as `MALFORMED`, reason `<pointer>/<keyword>: a size limit beyond 2147483647`.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java; git-forms/src/test/java/de/cuioss/git/document/forms/SchemaValidatorTest.java; git-forms/doc/design.adoc; git-forms/doc/usage.adoc
- test: `"minLength": 3000000000` expected `MALFORMED`; today it loads.

#### DIR-B-11 | low | PARTLY
- now: The number bound copy is now recorded as deliberate (`design.adoc` about :255, `DirectoryYaml` Javadoc). The path rule is still copied: `DirectoryConfiguration.java:379-389` and `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java` (about :468), beside the public `RepositoryReader.isRepositoryPath` (`git-core` `RepositoryReader.java:2085-2105`).
- fix: Both call `RepositoryReader.isRepositoryPath` and keep only their extra refusals (backslash, control characters); delete the copied segment rule.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryConfiguration.java, git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java
- test: test only (refactoring; existing configuration tests)
- part of this plan: the caller in `git-forms`

### Deliverable 2

#### FORMS-A-16/2 (bidirectional isolates) | info | PARTLY
- now: ids of states and transitions are ASCII words now (`usage.adoc:376`). Names of stages and deadlines still refuse U+202A to U+202E only (`StageSet.java:93-98,593`; `design.adoc:1571-1573`), and stage names go into trailers.
- fix: Refuse U+2066 to U+2069 as well in `StageSet.breaksName` and name them in the design.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/StageSet.java; git-forms/src/test/java/de/cuioss/git/document/forms/StageSetTest.java; git-forms/doc/design.adoc
- test: a stage name with U+2066 expected `MALFORMED`; today accepted.

#### FORMS-A-16/3 (file mode passes a completed stage) | info | OPEN
- now: `StageChecks.check` (`StageChecks.java:216-219`) refuses a completed stage only when its part differs as data or `fragmentsChanged` (`:286`) finds other bytes. Neither a fragment's mode nor the part file's mode is compared. A save can make a part file executable (`StageOperationsTest.autosavedModeBeforeStagingWriteIsKept` does it through `edit`). Since #317 the part file's mode is content (`ContentRevision.java:38-40`, `:95`; `StageChecks.keptMode`).
- fix: Compare the mode on tip and attempt (`attempt.tipModes(directory)` against `attempt.mode(path)`) for each fragment and for the part file of a completed stage. A changed mode is the same violation as changed content.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/StageChecks.java, git-forms/src/test/java/de/cuioss/git/document/forms/StageOperationsTest.java, git-forms/doc/design.adoc (about line 2554, "the part compared deeply, a fragment byte for byte")
- test: a save that only makes a fragment executable, and one that only makes the part file executable, of a completed stage are `INVALID`; today both pass.

### Deliverable 3

#### FORMS-B-13 | low | OPEN
- now: all four in place: tilde secret (`git-forms/src/test/java/de/cuioss/git/document/forms/ValidationSecretsTest.java:75-77`), `assertNoLogLine` passes on no record (`:88-92`), unseeded `Collections.shuffle` (`YamlDocumentCodecTest.java:250`), no text above 3,145,728 characters is given to the reader (only `encode` is tested, `:346-357`).
- fix: Secret without `~` and `/`; assert the expected number of log records (zero, where that is the contract) before the content check; shuffle with a `Random` seeded from a generator; add a refused text one character above the limit.
- files: git-forms/src/test/java/de/cuioss/git/document/forms/ValidationSecretsTest.java, YamlDocumentCodecTest.java, YamlReaderTest.java
- test: test only

#### SEC-D-7/3 (fuzzing) | info | OPEN
- now: Malformed-input tests exist, random input only for the DER reader; no lasting generator run over the other parsers.
- fix: Generator-driven tests with cui-test-generator over the YAML readers (together with FORMS-B-1).
- files: git-forms and git-directory parser tests
- test: test only

## security.adoc (overview)
All chains and "What Matters Most" measures name findings of some part; no open item without a finding was found. Outside the chains, the "missing tests" table of security-identity.adoc lists one item with no finding id (permissions of a new clone on POSIX); ForeignDirectoryTest.java:290-307 covers the cache directory.

## Side note for the move of the report
doc/duties.adoc:362, :371 and :562 link into doc/quality-report/; moving the directory off main breaks these three links.

### Deliverable 4

#### FORMS-B-14 (forms-schema/small/1) | low | PARTLY
- now: unchanged at `doc/requirements/general.adoc:309` ("the only file that holds a name") and `git-forms/doc/design.adoc:210-213` ("Documents hold no personal data beyond pseudonyms"). `doc/concepts/data-protection.adoc:31-32` now names the mark; `:26` still says names stay out of documents.
- fix: Say that the libraries write no name into a document, and that an application's schema may hold personal data in fields marked `gdr-personal` (GDR-FORMS-21).
- files: doc/requirements/general.adoc; git-forms/doc/design.adoc; doc/concepts/data-protection.adoc
- test: document only

#### FORMS-B-15 (forms-schema/small/3, table of reasons) | low | PARTLY
- now: `git-forms/doc/design.adoc:219-283` now has `$schema`; still missing `required: not an array of unique strings`, the `gdr-split` reasons, the `gdr-title` reasons (listed only at `:3459-3466`) and the reserved key `gdr` (`:957`). The list in `usage.adoc:807-847` is not complete either (no `required` array).
- fix: Add the missing rows to the design table (or one row linking `:3459`), and add the `required` rule to the usage list.
- files: git-forms/doc/design.adoc; git-forms/doc/usage.adoc
- test: document only

#### FORMS-B-15 (forms-schema/small/4, keywords followed for gdr) | low | OPEN
- now: `git-forms/doc/design.adoc:958` says "`$ref` and the branches of `allOf`"; Javadoc `SchemaChecks.java:578-582` says "references or lists in `allOf`". The code follows every `InPlaceCycles.IN_PLACE` keyword (`usage.adoc:811-813` is right).
- fix: Name every keyword applied to the same value at both places. Same change as FORMS-B-7.
- files: git-forms/doc/design.adoc; git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java
- test: document only

#### FORMS-B-15 (forms-schema/small/5, gdr- markers) | low | OPEN
- now: `git-forms/doc/usage.adoc:86-89` names `gdr-split`, `gdr-title`, `gdr-link`, `gdr-person`.
- fix: Add `gdr-tag`, `gdr-catalogs`, `gdr-personal`.
- files: git-forms/doc/usage.adoc
- test: document only

#### FORMS-B-15 (forms-schema/small/6, size limit of a YAML text) | low | PARTLY
- now: `git-forms/doc/usage.adoc:1754` gives 3,145,728 code points for "a data file" (document and part); the schema file is not named, although the same reader limits it.
- fix: "A data file and a schema file".
- files: git-forms/doc/usage.adoc
- test: document only

#### FORMS-B-15 (forms-schema/small/7, Failure analysis) | low | PARTLY
- now: the table from `git-forms/doc/design.adoc:4887` has rows for `YamlReader` and `SchemaValidator.prepare`; none for `KindConfiguration` (`IOException`, `NoSuchFileException`), `SchemaResources` (`IllegalArgumentException` of `URI.create`/decoding, `NumberFormatException`), `SchemaChecks` (`PatternSyntaxException`).
- fix: One row each. Do it after FORMS-B-12, which changes the `KindConfiguration` row.
- files: git-forms/doc/design.adoc
- test: document only

#### FORMS-B-16 (forms-schema/small/8, module and package Javadoc) | low | OPEN
- now: `git-forms/src/main/java/module-info.java` and `.../forms/package-info.java` describe kinds, validation, layout, codec only; `DocumentTransitions`, `DocumentUnits` (replaces `Workflow`), `DocumentIndex`, `Attachments`, `OutputCheck` are not named as entry types.
- fix: List the entry types by task, as `git-forms/README.adoc` does.
- files: git-forms/src/main/java/module-info.java; git-forms/src/main/java/de/cuioss/git/document/forms/package-info.java
- test: document only

#### FORMS-B-16 (forms-schema/small/9, log message sentence) | low | OPEN
- now: `git-forms/doc/LogMessages.adoc:14-15` and `GitFormsLogMessages.java:27-28` say "a number, a directory or a commit id"; messages also name a mechanism and an outcome.
- fix: Add both.
- files: git-forms/doc/LogMessages.adoc; git-forms/src/main/java/de/cuioss/git/document/forms/GitFormsLogMessages.java
- test: document only

#### FORMS-B-16 (forms-schema/small/10, counts and exponent bound) | low | OPEN
- now: `FormSchema.java:39,48,49` "reads three things ... A fourth ... A fifth"; `YamlReaderTest.java:60` "exponent beyond the range of {@code int}" (bound is 1000).
- fix: Drop the count; name the bound of 1000.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/FormSchema.java; git-forms/src/test/java/de/cuioss/git/document/forms/YamlReaderTest.java
- test: document only

#### FORMS-B-19 (forms-schema/small/11, y and n) | low | OPEN
- now: `git-forms/doc/design.adoc:1102-1105` says PyYAML or SnakeYAML 1.x read `y` and `n` as booleans.
- fix: Drop `y` and `n`, or say that only the YAML 1.1 type page lists them.
- files: git-forms/doc/design.adoc
- test: document only

#### FORMS-B-19 (forms-schema/small/12, kinds of collection) | low | OPEN
- now: `doc/concepts/schema-driven-documents.adoc:242` "A collection is one of two kinds".
- fix: "A collection of `git-forms` is one of two kinds".
- files: doc/concepts/schema-driven-documents.adoc
- test: document only

## git-forms: Workflow, Transitions and Running Numbers

#### FORMS-A-6 | low | OPEN
- now: `VerificationRequest.java` carries no commit or revision; `git-forms/doc/extending.adoc:106-138` says nothing of the content. PLAN-64 does not change the request; it turns the reviewed commit into a revision (`Change.ofRevision`).
- fix: State in `extending.adoc` that the verification covers the operation, not the content, and that a call binds the content with `Change.reviewed` (after PLAN-64: `ofRevision`). Do not add a component to the record.
- files: git-forms/doc/extending.adoc
- test: document only

#### FORMS-A-10 | low | OPEN
- now: no sentence in `git-forms/doc/usage.adoc` (limits at `:1783` ff.) says that a second pseudonym of one person passes the rule. PLAN-64 replaces `distinct-from` by `review.independent`, which still compares pseudonyms; its spec does not name the limit.
- fix: After PLAN-64, one sentence in the limits of `usage.adoc`: the review rules compare pseudonyms, and a person with a second pseudonym (e.g. after an erasure and a new login) passes them.
- files: git-forms/doc/usage.adoc
- test: document only

#### FORMS-A-11 | low | OPEN
- now: `TransitionStep.java:354-358` looks at the files of the tip only; no document says the counter must never be lowered (`usage.adoc`, _Number entries_, `:1193`).
- fix: The simplest option: state in _Number entries_ that the counter must never be lowered by hand or restore, since a used number, versions included, would be given again.
- files: git-forms/doc/usage.adoc
- test: document only

#### FORMS-A-12 (forms-workflow/small/2, INVALID) | low | PARTLY
- now: `git-forms/doc/usage.adoc:1576-1577` now names the completed stage; tag fields, `gdr-catalogs` restricted links and attached files are missing there and in `FormsOutcome.java:32-36`, which also lacks the completed stage.
- fix: Name them in both places.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java; git-forms/doc/usage.adoc
- test: document only

#### FORMS-A-13 (forms-workflow/small/4, diagram) | low | OPEN
- now: `doc/resources/diagrams/transition-run.svg` shows no access check and no rule for every writer; it also still says "draft: edits + file with state = to", although the state lies in the status. The same diagram is a row of the documentation part (`doc/quality-report/documentation.adoc:681`): plan it once.
- fix: After PLAN-64, add the access check before the verification, add frozen state, reviewed revision and review rules to the per-attempt box, correct the draft label and the alt text.
- files: doc/resources/diagrams/transition-run.svg; git-forms/README.adoc (alt text, line 12)
- test: document only

#### FORMS-A-16/5 ("JLS 21") | info | OPEN
- now: `TransitionSave.java:359` and `git-forms/doc/design.adoc:2503`.
- fix: Cite JLS 25, 14.20.3.1, after checking the section number.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/TransitionSave.java; git-forms/doc/design.adoc
- test: document only

## Appendix: test-table rows of the workflow report without a finding id (not counted)

- `AccessCheckTest`/`ReopenOnSaveTest`, right of a finalized state for `gdr-reopen` with edits: moot with PLAN-64, which removes `gdr-reopen`.
- `VersionHistoryTest`, a chain of several versions: `VersionHistoryTest.java:104-145` reads several bounds of one reading, no chain of version tags; PLAN-64 rewrites this area.
- `WorkflowTest`, weak assertion: the class no longer exists.
- `WorkflowApplicationFileTest`: the resource is still a copy that nothing compares with the application's file (another repository).

#### DOCS-14 | low | OPEN
- now: `doc/resources/diagrams/transition-run.svg` (untouched by #317) and its alt text at `git-forms/README.adoc:12` lack the frozen state, the access check, the reviewed revision and the review rules. The rule on distinct performers no longer exists (`distinct-from` is gone from `src/main`).
- fix: Add the four: frozen state, access check, reviewed revision (or commit), review by other persons. One change with FORMS-A-13.
- files: doc/resources/diagrams/transition-run.svg, git-forms/README.adoc
- test: document only

#### DOCS-26 | low | OPEN
- now: git-forms/doc/design.adoc:2733 "By the lane design decision of PLAN-29".
- fix: Delete the clause.
- files: git-forms/doc/design.adoc
- test: document only

#### NEW-DOCS-1 | low | OPEN
- now: git-forms/doc/design.adoc:2725 names a method `due`; Deadlines has only `statuses` (Deadlines.java:135).
- fix: Delete `due`.
- files: git-forms/doc/design.adoc
- test: document only

#### DOCS-29 | info | OPEN
- now: doc/requirements/git-forms.adoc:49-50 "only the library checks link targets"; ADR-0008:233-236 names only gdr-link.
- fix: Name the checks as they are.
- files: doc/requirements/git-forms.adoc, doc/adr/0008-*.adoc
- test: document only

#### SEC-B-14 | low | PARTLY
- now: doc/duties.adoc:261-273 takes <configuration-dir> from trusted CI. Left: "the repository of the documents does not hold the workflow" at git-forms/doc/usage.adoc:1431-1432 and git-forms/doc/design.adoc:4196-4197, against doc/concepts/directory-and-catalogs.adoc:35-40.
- fix: Say that the check reads the workflow from <configuration-dir> only, not from the history, and that this directory comes from the trusted CI configuration.
- files: git-forms/doc/usage.adoc, git-forms/doc/design.adoc
- test: document only

#### SEC-C-2 | low | PARTLY
- now: No access sentence at DraftFinder, DraftQuery (DraftQuery.java:18-30), StoreIndex.snapshot or Attachments.open (Attachments.java:87 says only that `open` asks nothing), nor at the draft search in the guide; doc/duties.adoc "Decide who may read a draft" states the duty. Branch 65 adds the warning at Binaries.open only (Javadoc, guide, requirement, duties).
- fix: Put "whether the user may read it is the application's decision" at the four methods and into the guide's draft search.
- files: git-store/src/main/java/de/cuioss/git/document/store/DraftFinder.java, DraftQuery.java, StoreIndex.java, git-forms/src/main/java/de/cuioss/git/document/forms/Attachments.java, git-store/doc/usage.adoc
- test: document only
- part of this plan: `Attachments.open`

#### SEC-C-7 | low | OPEN
- now: AccessRequest and VerificationRequest name no repository and neither their Javadoc nor git-forms/doc/extending.adoc says that a check belongs to one repository.
- fix: Say so in extending.adoc and in the Javadoc of both records (simpler than adding the alias).
- files: git-forms/doc/extending.adoc, git-forms/src/main/java/de/cuioss/git/document/forms/AccessRequest.java, VerificationRequest.java
- test: document only

#### NEW-STORE-A-1 | medium | PARTLY
- now: The double number is fixed (#305): `git-forms/src/main/java/de/cuioss/git/document/forms/FormerEntry.java:38-52` uses `formerSave`; `git-forms/src/test/java/de/cuioss/git/document/forms/LostAnswerNumberingTest.java`. The limit (other clone, clone made anew, draft discarded or expired) is documented: `doc/requirements/git-store.adoc:62-63`, `git-forms/doc/usage.adoc:1667-1668`. Left: `git-forms/doc/usage.adoc:1286` still comments an empty receipt commit as "nothing pushed: no number was allocated", the claim the finding quotes.
- fix: Reword the comment: no commit is known; after `UNREACHABLE` or `FAILED` the push may have arrived, and the number with it.
- files: `git-forms/doc/usage.adoc`
- test: document only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-06-forms-schema-and-workflow.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
