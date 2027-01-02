# PLAN-10: The documents above the modules say what the code does, and the build checks its download

epic: quality-report
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on requirements, concepts, decisions, the index, the duties and the build. Some texts describe a state before the code, two contradict each other, and the duties after an erasure are not complete. This plan comes last, because the plans before it change what these documents describe.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Requirements, concepts and decisions.** Each statement agrees with the code and with the other documents.
   Findings: DOCS-5, DOCS-9, DOCS-13, DOCS-15, DOCS-16, DOCS-17, DOCS-18, DOCS-21, DOCS-22, NEW-DOCS-2, TEST-4.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Duties after an erasure.** One text names the drafts and uploads that keep personal data, and when an erasure is complete. The guides of `git-directory` and `git-messaging-inbox` link to it.
   Findings: DIR-A-10, MSG-16, SEC-C-8.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. **Index, entry documents and guides.** The state column lists what is open or limited, each module is described once, and the guides say where the artifacts come from.
   Findings: DOCS-8, DOCS-23, DOCS-27, DOCS-28, DOCS-24.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. **Javadoc of the entry points.** The contract stands in the first two paragraphs, with a link for the rest. Each class that checks no right says so.
   Findings: DOCS-25, SEC-C-5.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter
5. **Build.** The wrapper checks its download, and no comment names a version the build does not use.
   Findings: BUILD-2, BUILD-3.
   - Skills: pm-dev-java:java-core
   - Persona: implementer

## Questions to the Owner

- DOCS-23: may the rule in `AGENTS.md` say that a decision under `doc/adr` may name the client application? Five decisions do. Recommendation: yes.
- DOCS-18: are several application instances on one remote supported? Recommendation: yes; drafts stay with one instance, so a user is kept on it.
- TEST-4: is GDR-GEN-5 relaxed to "a double that only answers is built with EasyMock", instead of listing every other double per module? Recommendation: relax.
- SEC-C-8: is an operation wanted that discards the drafts of a pseudonym? Recommendation: not now; the duty is documented.

## Standing Constraints

- PLAN-04 can run beside this plan: leave the documents and classes of `git-store` to it.
- The questions of this spec are asked together, at the start.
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

- The Maven wrapper refuses a distribution with another checksum; the run that shows it stands in the pull request.
- The answers of the owner stand in the pull request.
- No document of this plan names a method, a plan or a state that does not exist at its head.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: `distributionSha256Sum` is honoured by the wrapper type `only-script` in use — confirm/refute at `mvnw` § the checksum branch (verify-at-outline).
- HYPOTHESIS: the checksum is the one the project publishes for the version in `.mvn/wrapper/maven-wrapper.properties` § `distributionUrl`; take it from the published checksum and compare it with the file downloaded (verify-at-outline).

## Expected Surface

- OBSERVED: `.mvn/wrapper/maven-wrapper.properties`
- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- OBSERVED: `doc/README.adoc`
- OBSERVED: `doc/adr/0002-Every_repository_has_a_remote_and_the_local_bare_clone_is_a_disposable_cache.adoc`
- OBSERVED: `doc/adr/0003-Drafts_are_per-user_references_that_are_never_pushed.adoc`
- OBSERVED: `doc/adr/0004-The_libraries_are_one_reactor_of_separately_consumed_modules_and_the_JGit_foundation_is_shared_with_its_clients.adoc`
- OBSERVED: `doc/adr/0005-A_technical_user_writes_and_the_application_signs_every_commit_with_the_user_claims_as_signed_trailers.adoc`
- OBSERVED: `doc/adr/0011-Git_terms_name_Git_objects_in_git-core_and_domain_terms_name_everything_above_it.adoc`
- OBSERVED: `doc/adr/0015-Binary_content_is_streamed_never_held_in_memory.adoc`
- OBSERVED: `doc/adr/0017-A_schema_marks_personal_data_and_the_library_finds_the_marked_fields_and_clears_none.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/concepts/evidence-and-companion-stores.adoc`
- OBSERVED: `doc/concepts/git-as-document-persistence.adoc`
- OBSERVED: `doc/concepts/identity-and-signing.adoc`
- OBSERVED: `doc/concepts/module-structure.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/concepts/storage-engine.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/resources/diagrams/document-workflow-states.svg`
- OBSERVED: `doc/resources/diagrams/storage-engine-overview.svg`
- OBSERVED: `doc/resources/diagrams/store-classes-and-listeners.svg`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-core/pom.xml`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java`
- OBSERVED: `git-directory/doc/design.adoc`
- OBSERVED: `git-directory/doc/usage.adoc`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-forms/doc/design.adoc`
- OBSERVED: `git-forms/doc/usage.adoc`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java`
- OBSERVED: `git-messaging-inbox/doc/design.adoc`
- OBSERVED: `git-messaging-inbox/doc/usage.adoc`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/DueNotifications.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowTasks.java`
- OBSERVED: `git-messaging/doc/usage.adoc`
- OBSERVED: `git-timestamp/doc/design.adoc`
- OBSERVED: `git-timestamp/doc/usage.adoc`
- OBSERVED: `pom.xml`

## Dependencies and Sequencing

- Depends on: PLAN-02, PLAN-03, PLAN-06, PLAN-08, PLAN-09
- Overlaps with: two concepts and `doc/requirements/git-store.adoc` with PLAN-04, when both run at once; whoever lands later takes `main` in
- Adjacent to: the documents of `git-store` (PLAN-04)

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### DOCS-5 | low | OPEN
- now: "The name only in the person entry; never in a document" (doc/requirements/general.adoc:333-334), doc/concepts/git-as-document-persistence.adoc:57, doc/concepts/evidence-and-companion-stores.adoc:49 and doc/concepts/data-protection.adoc:22-26 ignore fields marked gdr-personal.
- fix: Say that the libraries write no name into a document; a field the application marks as personal may hold one.
- files: doc/requirements/general.adoc, doc/concepts/git-as-document-persistence.adoc, doc/concepts/evidence-and-companion-stores.adoc, doc/concepts/data-protection.adoc
- test: document only

#### DOCS-9 | low | OPEN
- now: The GitOutcome table (doc/requirements/general.adoc:62-140, which claims to list exactly the constants) lacks PATH_NOT_FOUND, NO_COMMON_ANCESTOR, BINARY_FILE, RANGE_REFUSED and UNAVAILABLE (git-core GitOutcome.java:93-119); the NOT_FOUND row (:110) mentions "path".
- fix: Add the five rows from git-core/doc/usage.adoc:502-508 and correct NOT_FOUND.
- files: doc/requirements/general.adoc
- test: document only

#### DOCS-13 | low | OPEN
- now: doc/concepts/git-as-document-persistence.adoc:176 ("evidence files stay links, not blobs") and doc/concepts/schema-driven-documents.adoc:75 contradict the stored attached files (schema-driven-documents.adoc:64).
- fix: Say that attached files are stored as blobs and that links are for files kept elsewhere.
- files: doc/concepts/git-as-document-persistence.adoc, doc/concepts/schema-driven-documents.adoc
- test: document only

#### DOCS-15 | low | OPEN
- now: "signs every commit" at doc/concepts/git-as-document-persistence.adoc:52 (also :148-149), doc/concepts/identity-and-signing.adoc:9, :43, :109, ADR-0005 title and text, doc/resources/diagrams/document-workflow-states.svg:11, :77; draft commits are unsigned.
- fix: "signs every commit it pushes"; keep the ADR file name.
- files: doc/concepts/git-as-document-persistence.adoc, doc/concepts/identity-and-signing.adoc, doc/adr/0005-A_technical_user_writes_and_the_application_signs_every_commit_with_the_user_claims_as_signed_trailers.adoc, doc/resources/diagrams/document-workflow-states.svg
- test: document only

#### DOCS-16 | low | OPEN
- now: Listeners are still called the hook for the index at doc/concepts/git-as-document-persistence.adoc:151, doc/concepts/evidence-and-companion-stores.adoc:32, :153-155 and in doc/resources/diagrams/store-classes-and-listeners.svg:12.
- fix: Say that the index has its own contributor and that listeners are the application's callbacks (anchoring as implemented).
- files: doc/concepts/git-as-document-persistence.adoc, doc/concepts/evidence-and-companion-stores.adoc, doc/resources/diagrams/store-classes-and-listeners.svg
- test: document only

#### DOCS-17 | low | OPEN
- now: ADR-0002:30-31, doc/concepts/storage-engine.adoc:28 and doc/resources/diagrams/storage-engine-overview.svg:11, :56 say only drafts are lost with the clone; uploads and unpushed proofs are lost too.
- fix: Name drafts, unconsumed uploads and unpushed proofs.
- files: doc/adr/0002-*.adoc, doc/concepts/storage-engine.adoc, doc/resources/diagrams/storage-engine-overview.svg
- test: document only

#### DOCS-18 | low | OPEN
- now: `doc/concepts/storage-engine.adoc:124`, `doc/concepts/git-as-document-persistence.adoc:167`, `doc/adr/0003-Drafts_are_per-user_references_that_are_never_pushed.adoc:83` and the duty in `doc/duties.adoc:308-311` ("run one instance per repository") say one application instance per repository. `git-messaging-inbox/doc/usage.adoc:145`, the git-forms, messaging and git-store documents and `doc/duties.adoc:120` speak of several instances.
- fix: State once in `storage-engine.adoc` what several instances share (the remote, lease-protected saves) and what not (drafts per clone), and link it from the others. Reword the duty of `doc/duties.adoc` to that statement.
- files: doc/concepts/storage-engine.adoc, doc/concepts/git-as-document-persistence.adoc, doc/adr/0003-Drafts_are_per-user_references_that_are_never_pushed.adoc, doc/duties.adoc
- test: document only

#### DOCS-21 | low | PARTLY
- now: ADR-0012 is fixed. Left: ADR-0015:146 title "A higher process-wide stream-file threshold", ADR-0004:28-35 lacks git-messaging and git-messaging-inbox, ADR-0017 lacks the subsections doc/README.adoc:193-199 requires.
- fix: Correct the three records.
- files: doc/adr/0015-Binary_content_is_streamed_never_held_in_memory.adoc, doc/adr/0004-*.adoc, doc/adr/0017-*.adoc
- test: document only

#### DOCS-22 | low | OPEN
- now: Migration steps remain at doc/requirements/git-store.adoc:505 ("must replace StoreWriter.drafts") and doc/requirements/git-forms.adoc:334, :339 ("replace Deadlines.due"); neither method exists. Duties of others and design text stay in outcome tables.
- fix: Delete the migration sentences and point duties of others to doc/duties.adoc.
- files: doc/requirements/git-store.adoc, doc/requirements/git-forms.adoc
- test: document only

#### NEW-DOCS-2 | info | OPEN
- now: doc/concepts/module-structure.adoc:18 "form rendering", doc/concepts/schema-driven-documents.adoc:8 "person entries", doc/concepts/directory-and-catalogs.adoc:542 "SVG can carry script" without source, doc/requirements/git-core.adoc:233 GDR-CORE-20 stands before :261 GDR-CORE-16.
- fix: Correct the two words, cite or delete the SVG claim, reorder the requirements.
- files: doc/concepts/module-structure.adoc, doc/concepts/schema-driven-documents.adoc, doc/concepts/directory-and-catalogs.adoc, doc/requirements/git-core.adoc
- test: document only

## security-boundary.adoc

#### TEST-4 | low | OPEN
- now: `doc/requirements/general.adoc:369` unchanged; `git-core/doc/design.adoc:3297` still names three, `git-store/doc/design.adoc:4365-4368` four; `git-forms` and `git-directory` design name none; `doc/README.adoc:284-285` "met in part".
- fix: Relax GDR-GEN-5 to "a double that only answers must be built with EasyMock" (a double that records, signs or acts in a call may be a class). Rewrite no stateful double; then check `git-forms` for doubles that only answer and set the README status. Document change, no test class changes on this path.
- files: doc/requirements/general.adoc; doc/README.adoc
- test: document only

### Deliverable 2

#### DIR-A-10 | low | OPEN
- now: The erasure texts are silent on drafts: `doc/concepts/data-protection.adoc` (about :125-145), `git-directory/doc/design.adoc` GDR-DIR-6 (about :955-1010), `usage.adoc` "Erasure" (:728-763). Only the general draft text (`design.adoc` about :801) and "Limits" (an unconsumed image upload) mention them; `doc/duties.adoc` has no such line. `PersonSave` discards the author's own draft only; the module never calls `expireDrafts`.
- fix: Name the drafts and unconsumed uploads that keep personal data, and say that an erasure is complete only after `StoreWriter.expireDrafts` has run, after `drafts.expiry`, on the persons writer of every instance. Same sentence and files as MSG-16.
- files: git-directory/doc/usage.adoc, git-directory/doc/design.adoc, doc/concepts/data-protection.adoc, doc/duties.adoc
- test: document only

#### MSG-16 | low | OPEN
- now: `InboxWrites.OwnDraft` (`InboxWrites.java` about :117) leaves the draft when the process ends or the discard fails; `erase` changes the recipient's branch only. Neither the erasure steps (`git-messaging-inbox/doc/usage.adoc` "Erase a person's messages"), `doc/concepts/data-protection.adoc` nor `doc/duties.adoc:441-445` mention drafts.
- fix: Add the step: after `drafts.expiry`, run `expireDrafts` on every instance; until then a kept draft holds subject, text and link.
- files: git-messaging-inbox/doc/usage.adoc, git-messaging-inbox/doc/design.adoc, doc/concepts/data-protection.adoc, doc/duties.adoc
- test: document only

#### SEC-C-8 | low | OPEN
- now: doc/concepts/data-protection.adoc "What Has to Be Done Right" (:153-182) and doc/duties.adoc say nothing about the drafts of an erased person; no operation discards another user's drafts (StoreWriter.java:385 takes the Caller).
- fix: Add the duty: discard the person's drafts before the erasure, then run expireDrafts.
- files: doc/concepts/data-protection.adoc, doc/duties.adoc, git-directory/doc/usage.adoc
- test: document only

### Deliverable 3

#### DOCS-8 | low | OPEN
- now: The state column (doc/README.adoc:271-348) lists met requirements (GEN-3, 4, 7, NFR-1..4 at :281-295), omits GDR-CORE-16 "Met in part" (doc/requirements/git-core.adoc:274) and GDR-DIR-18 "Not met" (doc/requirements/git-directory.adoc:371), and GEN-5 names git-forms only although git-store has hand-written doubles. git-core/doc/design.adoc:16-17 says CORE-2 to CORE-16 are implemented and is silent on 17-23.
- fix: List only open or limited rows, add CORE-16 and DIR-18, correct GEN-5, and name the implemented range up to CORE-23.
- files: doc/README.adoc, git-core/doc/design.adoc
- test: document only

#### DOCS-23 | low | PARTLY
- now: #296 moved the module section to doc/module-reference.adoc. Left: AGENTS.md:22-24 says only the index names Audit-Notary, but ADR-0009, 0010, 0011, 0013 and 0016 name it; the module-reference entries keep their length.
- fix: Reword the rule in AGENTS.md so that decisions may name the client.
- files: AGENTS.md
- test: document only

#### DOCS-27 | low | OPEN
- now: The git-forms row of the root README.adoc omits tags, search, attached files and personal data; the glossary is duplicated in doc/README.adoc:100-126 and the table of ADR-0011.
- fix: One sentence per module in README.adoc; replace the table of ADR-0011 by a link.
- files: README.adoc, doc/adr/0011-*.adoc
- test: document only

#### DOCS-28 | low | OPEN
- now: No guide names the snapshot repository URL; README.adoc:96-99 shows a dependency, README.adoc:124 only says "Sonatype snapshot repository"; the guides give 0.1.0-SNAPSHOT, and git-forms also needs workflow-core 0.1.0-SNAPSHOT.
- fix: One sentence with the repository URL in README.adoc, linked from the usage guides.
- files: README.adoc, */doc/usage.adoc
- test: document only

#### DOCS-24 | low | OPEN
- now: Long sentences remain. A rough script count (method differs from the report, so not comparable) gives 32-44 % of sentences above 25 words in the git-core, git-store, git-forms and git-directory design documents.
- fix: Split sentences, usage guides first.
- files: git-core/doc/design.adoc, git-store/doc/design.adoc, git-store/doc/usage.adoc, git-forms/doc/design.adoc, git-directory/doc/design.adoc, git-directory/doc/usage.adoc, git-timestamp/doc/design.adoc
- test: document only
- part of this plan: the usage guides of the other modules, and a design document only where this plan edits a section

### Deliverable 4

#### DOCS-25 | info | OPEN
- now: Class Javadoc is still long: DocumentTransitions about 3200 words, StoreIndex 1800, GitPersonDirectory 1400, StoreWriter 1100, RepositoryReader 1100.
- fix: Contract in the first two paragraphs, link the design for the rest.
- files: git-forms/src/main/java/de/cuioss/git/document/forms/DocumentTransitions.java, git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java, git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java
- test: document only
- part of this plan: `DocumentTransitions`, `GitPersonDirectory` and `RepositoryReader`

#### SEC-C-5 | low | PARTLY
- now: The sentence is at AccessCheck, DocumentTransitions, Attachments, Messaging, Inbox, InboxQuery; doc/duties.adoc "Rights and Content" states the duty. It is missing at StoreWriter, Binaries, StoreIndex, DraftFinder, PersonDirectory, DocumentIndex, Deadlines, GitPersonDirectory (class), WorkflowTasks, DueNotifications.
- fix: One common sentence in these class Javadocs.
- files: git-store/src/main/java/de/cuioss/git/document/store/{StoreWriter,Binaries,StoreIndex,DraftFinder,PersonDirectory}.java, git-forms/src/main/java/de/cuioss/git/document/forms/{DocumentIndex,Deadlines}.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/{WorkflowTasks,DueNotifications}.java
- test: document only
- part of this plan: the classes of the other modules

### Deliverable 5

#### BUILD-2 | low | OPEN
- now: The build uses cui-java-parent 2.3.1 (pom.xml:9) and enforcer 3.7.0; older versions are named at git-core/pom.xml:129, git-core/doc/design.adoc:3326-3328, :3370, :3376-3377, git-timestamp/doc/design.adoc:50 and in comments at pom.xml:54, :62, :69. archunit 1.5.1 is still what cui-java-bom 2.3.1 manages.
- fix: Delete the version numbers, or state the current ones.
- files: pom.xml, git-core/pom.xml, git-core/doc/design.adoc, git-timestamp/doc/design.adoc
- test: document only

#### BUILD-3 | low | OPEN
- now: .mvn/wrapper/maven-wrapper.properties has no distributionSha256Sum (Maven 3.9.16).
- fix: Add the checksum of the distribution.
- files: .mvn/wrapper/maven-wrapper.properties
- test: none (build configuration)

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-10-documents-duties-and-build.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
