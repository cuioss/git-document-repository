# PLAN-08: git-directory: names, keys and dates that mislead are refused

epic: quality-report
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on persons, catalogs, tags and images in `git-directory`, and the one rule on direction overrides for names and message subjects. A name can imitate that of another member, an empty subject is an identity, a misspelt key is ignored, and a date in the future is never due.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Names and subjects.** A name with control or direction characters, or without a visible character, is refused, and so is a message subject with direction characters, through the check of `git-core`.
   Findings: SEC-C-6, MSG-18.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **Persons and catalogs.** A blank subject or authority is refused. One budget covers the matches of a whole contact list. A `confirmed` after today is due. An unknown key below `directory` is refused. A pseudonym that is a member and erased is logged. No record renders a name, a tag or a hash.
   Findings: DIR-A-9, DIR-A-12, DIR-A-13, DIR-A-18, NEW-dir-a-1, DIR-B-10, DIR-B-11.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
3. **One helper for each repeated sequence, and the missing tests.** No behaviour changes here.
   Findings: DIR-A-14, DIR-B-15.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents and Javadoc.** The index of `doc/README.adoc` loses the remarks on defects that no longer exist.
   Findings: DIR-A-11, DIR-A-6, DIR-A-7, DIR-A-15, DIR-A-16, DIR-A-17, DIR-A-19, DIR-B-3, DIR-B-5, DIR-B-9, DIR-B-6, DIR-B-7/1, DIR-B-7/2, DIR-B-7/3, DIR-B-7/4, DIR-B-7/5, DIR-B-7/6, DIR-B-7/7, DIR-B-8, DIR-B-14, DIR-B-13, DIR-B-16, DOCS-6, DOCS-7, BUILD-1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
5. What the landing of PLAN-09 left in messaging (landings/PLAN-09.md). (a) No test holds the bound a message file is read with: without `isWithinBound` in `MessageFile.isSendable` every test passes, because `MessageBody.refusal()` already refuses the one case; decode a file with a link, and one with a document link, longer than `MAX_LENGTH`. (b) `git-messaging-inbox/doc/usage.adoc` says an empty list of holders means that nobody holds the role; it is also empty when only entries without a login hold it, and when the state names no role. (c) ADR-0014 D28 and the Javadoc of `Dispatch` say that a dropped delivery has a channel that serves the recipient; the delivery on that channel can have failed. Say what the design says. (d) 'No message' has two meanings in the inbox design, in `doc/module-reference.adoc` and in the text of `GIT_MESSAGING_INBOX-103`: a file that cannot be read, and one no send writes; the record counts both. (e) MSG-5: one inbox test that a truncated tree on one recipient branch stops only that inbox. (f) The sentence on mail headers in `git-messaging/doc/extending.adoc` cites RFC 5322 or goes
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-documentation
   - Persona: implementer

## Questions to the Owner

- MSG-18: are the bidirectional formatting characters U+202A to U+202E and U+2066 to U+2069 refused in message subjects too, as in trailers and names? Recommendation: yes. Characters that only look blank stay allowed in a subject.

## Standing Constraints

- DIR-A-14 comes last: it merges what the other changes of `GitPersonDirectory` touched.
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

- A first login with a name that holds U+202E or only invisible characters is `MALFORMED` and binds nothing.
- A misspelt key below `directory` and below `directory.persons` stops the start and is named; `directory.persons.repository` and `.provider` do not.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- A message file with a link longer than the bound is foreign, and the test fails without the bound

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: every caller of `SubjectHash.of` can pass a refusal on as a result — confirm/refute at `git-directory/src/main/java/de/cuioss/git/document/directory/SubjectHash.java` § `of` (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/README.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/requirements/git-messaging.adoc`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `git-directory/doc/LogMessages.adoc`
- OBSERVED: `git-directory/doc/design.adoc`
- OBSERVED: `git-directory/doc/extending.adoc`
- OBSERVED: `git-directory/doc/usage.adoc`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/CatalogEntry.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/CatalogSnapshot.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/Contacts.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryConfiguration.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryYaml.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitDirectoryLogMessages.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/Initials.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/MainTip.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/PersonIndex.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/PersonSave.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/PersonYaml.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/Pseudonyms.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/SearchText.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/SubjectHash.java`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/package-info.java`
- OBSERVED: `git-directory/src/main/java/module-info.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/CatalogCheckTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/CatalogsTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/ContactsTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/DirectoryConfigurationTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/DirectorySecretsTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/DirectoryYamlTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/FirstLoginTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/PersonResolutionTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/PersonSaveTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/PersonSearchTest.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/SubjectHashTest.java`
- OBSERVED: `git-messaging/doc/design.adoc`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/MessageBody.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/MessageModelTest.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/PersonQuery.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/MessageFileTest.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/InboxBranchFaultTest.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/GitMessagingInboxLogMessages.java`
- OBSERVED: `git-messaging-inbox/doc/LogMessages.adoc`
- OBSERVED: `git-messaging-inbox/doc/design.adoc`
- OBSERVED: `git-messaging-inbox/doc/usage.adoc`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/Dispatch.java`
- OBSERVED: `git-messaging/doc/extending.adoc`
- OBSERVED: `doc/adr/0014-Messaging_is_a_sending_API_with_a_channel_SPI_and_a_local_inbox_kept_per_recipient_in_Git.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-01, PLAN-09
- Overlaps with: `libraries-iteration-2` PLAN-66 (`GitPersonDirectory`, `Catalogs`), which has landed (#315)
- Adjacent to: the drafts of an erased person (DIR-A-10, SEC-C-8), which PLAN-10 takes

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### SEC-C-6 | low | OPEN
- now: `checkEntered` refuses only a blank name or an unpaired surrogate (git-directory GitPersonDirectory.java:2100-2108); no guide says names are not unique.
- fix: Refuse control and bidirectional formatting characters and a name without a visible character as MALFORMED naming the rule; say in the guide that names are not unique and to show the initials.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, FirstLoginTest, git-directory/doc/usage.adoc, doc/module-reference.adoc
- test: FirstLoginTest: a name with a direction override, a line break or invisible characters only is refused

#### MSG-18 | info | OPEN
- now: `MessageBody.refusal` (now public) refuses ISO controls, U+2028 and U+2029 only, as the table in `git-messaging/doc/design.adoc` § GDR-MSG-1 states; U+202E passes and a no-break space alone is not blank. Besides `Messaging.send`, the inbox now asks it: `MessageFile.isSendable` (git-messaging-inbox `MessageFile.java:126-128`) treats a stored message that breaks a body rule as foreign, and `Inbox.deliver` refuses such a body as `FAILED` (`git-messaging-inbox/doc/design.adoc`, "A body or a link no send makes"). `IdentityTrailers` refuses U+202A-U+202E in a trailer value. GDR-MSG-1 records no decision.
- fix: Decide once; recommended: refuse the bidirectional formatting characters in a subject too, with one predicate in `git-core` shared with the trailers, and record it in GDR-MSG-1. Put the rule into `MessageBody.refusal`; the inbox then refuses such a delivery and leaves such a stored message out of its searches, with no code change there.
- files: git-core (the shared predicate), git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java, git-messaging/src/main/java/de/cuioss/git/document/messaging/MessageBody.java, doc/requirements/git-messaging.adoc, git-messaging/doc/design.adoc, doc/module-reference.adoc, git-messaging/src/test/java/de/cuioss/git/document/messaging/MessageModelTest.java, git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/MessageFileTest.java
- test: `MessageModelTest`: a subject with U+202E is refused. `MessageFileTest#refusesWhatNoSendWrites`: one case for a stored subject with U+202E.

### Deliverable 2

#### DIR-A-9 | low | PARTLY
- now: `usage.adoc:504` and the Javadoc limit the claim to `create`. `git-directory/doc/design.adoc:570` still says "so an erased pseudonym never names a member again"; a read that finds a pseudonym both as member and in `erasures.yaml` logs nothing (`PersonIndex.java` read; precedence pinned by `PersonResolutionTest#shouldPreferMemberOverErasureItem`).
- fix: Reword the design sentence to "`create` never writes one again". Log a new warning `GIT_DIRECTORY-105` from `PersonIndex.read` for a pseudonym that is both a member and erased; the member still wins.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/PersonIndex.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitDirectoryLogMessages.java, git-directory/doc/LogMessages.adoc, git-directory/doc/design.adoc, doc/module-reference.adoc, git-directory/src/test/java/de/cuioss/git/document/directory/PersonResolutionTest.java
- test: `PersonResolutionTest`: a member that is also in `erasures.yaml` logs the warning.

#### DIR-A-12 | low | OPEN
- now: `git-directory/src/main/java/de/cuioss/git/document/directory/Contacts.java:143-149` gives every contact a fresh match budget (:193-200), the list is unbounded, and the size check follows the loop. `design.adoc:1656` says "the lock is held briefly".
- fix: Share one match budget (one counter) over the whole contact list, so a list costs no more than one value; the refusal stays `MALFORMED`.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/Contacts.java, git-directory/src/main/java/de/cuioss/git/document/directory/BoundedValue.java (if the counter moves), git-directory/doc/design.adoc, git-directory/doc/usage.adoc, doc/module-reference.adoc, git-directory/src/test/java/de/cuioss/git/document/directory/ContactsTest.java
- test: `ContactsTest`: two contacts, each just below the budget, are refused (`shouldBoundCostlyMatch` covers one value only).

#### DIR-A-13 | low | OPEN
- now: `PersonIndex.java:936` `record Entry`, `GitPersonDirectory.java:1887` `Entered`, about :2573 `Confirmed` and a newer `Renamed` (about :2989) have the default `toString` with names, tags or the subject hash; only `Reading` (:971) overrides it.
- fix: Override `toString` in the four records with the type and counts only.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/PersonIndex.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-directory/src/test/java/de/cuioss/git/document/directory/DirectorySecretsTest.java
- test: `DirectorySecretsTest`: the rendering of `PersonIndex.Entry` holds no subject hash (the other three records are private, no test).

#### DIR-A-18 | low | OPEN
- now: `PersonIndex` only parses `confirmed`; `GitPersonDirectory.java:1336-1346` asks `confirmed.isBefore(before)`, so `9999-12-31` is never due. `doc/requirements/git-directory.adoc:113` still says "`confirmed` date, else `since`", although a bound entry without `confirmed` does not read. No test with a future date.
- fix: Treat a `confirmed` after today as due (one condition in `matches`, with the provider's clock), and delete ", else `since`" from GDR-DIR-5.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java, git-store/src/main/java/de/cuioss/git/document/store/PersonQuery.java (Javadoc :36-37), doc/requirements/git-directory.adoc, git-directory/doc/design.adoc, git-directory/doc/usage.adoc, doc/module-reference.adoc, git-directory/src/test/java/de/cuioss/git/document/directory/PersonSearchTest.java
- test: `PersonSearchTest`: an entry with `confirmed: 9999-12-31` is found by the search for due entries.

#### NEW-dir-a-1 | low | OPEN
- now: `SubjectHash.java:67-89` accepts an empty or blank authority and subject (it refuses a line feed and unpaired surrogates only); GDR-DIR-2 lists those two refusals only; `SubjectHashTest` has no case.
- fix: Refuse a blank authority and a blank subject as `MALFORMED` in `SubjectHash.of`, and add both to GDR-DIR-2; check that every caller passes the result on (pseudonym, login, create, bind, drop).
- files: git-directory/src/main/java/de/cuioss/git/document/directory/SubjectHash.java, doc/requirements/git-directory.adoc, git-directory/doc/design.adoc, doc/module-reference.adoc, git-directory/src/test/java/de/cuioss/git/document/directory/SubjectHashTest.java, git-directory/src/test/java/de/cuioss/git/document/directory/FirstLoginTest.java
- test: `SubjectHashTest`: empty and blank authority or subject give `MALFORMED`.

#### DIR-B-10 | low | OPEN
- now: `DirectoryConfiguration.java:188-215` reads the known keys of `directory` and `directory.persons` only; the item and tag sections refuse unknown keys.
- fix: Refuse an unknown key in both sections as `MALFORMED` naming the key; `directory.persons.repository` and `.provider` (read by `git-store`) are known. No further provider keys are documented.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryConfiguration.java, git-directory/doc/design.adoc, git-directory/doc/usage.adoc, doc/module-reference.adoc, git-directory/src/test/java/de/cuioss/git/document/directory/DirectoryConfigurationTest.java
- test: `DirectoryConfigurationTest`: a misspelt key below `directory` is refused.

#### DIR-B-11 | low | PARTLY
- now: The number bound copy is now recorded as deliberate (`design.adoc` about :255, `DirectoryYaml` Javadoc). The path rule is still copied: `DirectoryConfiguration.java:379-389` and `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java` (about :468), beside the public `RepositoryReader.isRepositoryPath` (`git-core` `RepositoryReader.java:2085-2105`).
- fix: Both call `RepositoryReader.isRepositoryPath` and keep only their extra refusals (backslash, control characters); delete the copied segment rule.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/DirectoryConfiguration.java, git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java
- test: test only (refactoring; existing configuration tests)
- part of this plan: the caller in `git-directory`

### Deliverable 3

#### DIR-A-14 | low | OPEN
- now: `GitPersonDirectory.java` is 3903 lines; the `PersonSave.Result` switch is repeated about 10 times (:2247 to :3747), `if (!namesBound(tip, author` 9 times; the folding loop and `MARKS` twice (`Initials.java:77,211`, `SearchText.java:50,88`); `hasUnpairedSurrogate` in `SubjectHash.java:92`, `PersonYaml.java:928`, `DirectoryYaml.java:230`; `Initials.PSEUDONYM_PREFIX` beside `Pseudonyms.PREFIX`; `".yaml"` in four classes; the `PersonSave.save` overload without uploads (`PersonSave.java:359`) is called by tests only.
- fix: One helper for the result mapping and one for the author check, one folding and one surrogate check within the module, one constant each for prefix and suffix; delete the test-only overload. Do it after 66 has merged, and after the other edits of this file.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/{GitPersonDirectory,Initials,SearchText,SubjectHash,PersonYaml,DirectoryYaml,Pseudonyms,PersonIndex,MainTip,CatalogSnapshot,PersonSave}.java, git-directory/src/test/java/de/cuioss/git/document/directory/PersonSaveTest.java
- test: test only (refactoring, existing tests stay green)

#### DIR-B-15 | low | OPEN
- now: All gaps are there: no second-attempt case in `CatalogCheckTest`; `Catalogs.retired` while stale after a failed re-read untested (`CatalogsTest.java:588` covers before attach and unreadable; 66's `MainFaultTest` covers the taken-out `main` only); no lone-surrogate case in `DirectoryYamlTest` (`DirectoryYaml.java:228-233` refuses it); no application catalog named `communication-type` in `DirectoryConfigurationTest`; several rows of `shouldRefuseNamingKeyPathOnly` pass a `planted` value that is not in the configuration; `assertTimeoutPreemptively` at `CatalogsTest.java:1103,1122`.
- fix: Add the four cases, plant the value in each row or drop the parameter there, replace the preemptive timeout by `@Timeout`/`assertTimeout`.
- files: git-directory/src/test/java/de/cuioss/git/document/directory/{CatalogCheckTest,CatalogsTest,DirectoryYamlTest,DirectoryConfigurationTest}.java
- test: test only

### Deliverable 4

#### DIR-A-11 | low | PARTLY
- now: `usage.adoc` (about :1063) and `doc/duties.adoc` (about :472) say that no write checks the role. The class Javadoc (`GitPersonDirectory.java:95-99`) and the method Javadocs (:2484, :2516, :2548, :2696, :2790, :2903, :3146, :3260, :3354, erase about :3583) still say "the person or an administrator may call it" without that. The missing `saveUnbound` in the usage list is moot (it names no entry by pseudonym).
- fix: State once in the class Javadoc that the directory checks only that the author names a bound entry, never who the author is, and that this is the application's decision; reword the method sentences to "the application decides who may call it".
- files: git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java
- test: document only

#### DIR-A-6 | low | OPEN
- now: The "open defect" is moot: every `StoreWriter`/`Binaries` write takes a `Caller`, and `git` resolves bound entries only (`PrefilledEntryTest#shouldRefuseLoginHoldingUnboundPseudonymAsAuthor`). The note still stands at `doc/requirements/git-directory.adoc:155-157`, `git-directory/doc/design.adoc:24-25`, `doc/README.adoc:336-337`.
- fix: Delete the NOTE, the design bullet and the index line.
- files: doc/requirements/git-directory.adoc, git-directory/doc/design.adoc, doc/README.adoc
- test: document only

#### DIR-A-7 | low | OPEN
- now: `git-directory/doc/design.adoc:26-27` still says that document tags (GDR-DIR-11) do not exist; :21 leaves 11 out of the implemented list; `doc/README.adoc:333-337` names GDR-DIR-7 only for `git-directory`, not the partly met GDR-DIR-18.
- fix: Delete the bullet, count GDR-DIR-11 as implemented, and name GDR-DIR-18 in the index instead of GDR-DIR-7 (with DIR-A-6; DIR-B-6 is the same text).
- files: git-directory/doc/design.adoc, doc/README.adoc
- test: document only

#### DIR-A-15 | low | PARTLY
- now: Fixed: `usage.adoc:18-20` and the `save` Javadoc list tags. Left without tags: class Javadoc `PersonYaml.java:48-52` and `block()` (about :583), the `attach` Javadoc (`GitPersonDirectory.java` about :592, catalogs only for communication types), the `prefilledOnTip` Javadoc (:2361-2366).
- fix: Add the tags in the four places.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/PersonYaml.java, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java
- test: document only

#### DIR-A-16 | low | PARTLY
- now: `git-directory/doc/LogMessages.adoc:36-42` now says "such as" before seven operations; `saveContacts`, `saveTags`, `saveInitials`, `saveImage`, `removeImage` and the links to GDR-DIR-12/16/17/18 are still missing (the code logs 12).
- fix: List all operations and link their requirements (same row as DIR-B-8).
- files: git-directory/doc/LogMessages.adoc
- test: document only

#### DIR-A-17 | low | OPEN
- now: `git-directory/README.adoc:119` lists the test dependencies without EasyMock, which `git-directory/pom.xml` (about :77-83) declares.
- fix: Add EasyMock (same as DIR-B-7/7).
- files: git-directory/README.adoc
- test: document only

#### DIR-A-19 | info | OPEN
- now: `usage.adoc` (about :1061) names the drop duty and the refusal, not that it hits every new user and does not expire until a restart; :1041 says a rewind leaves the last published state, not that removed names are still answered until the next commit or restart; the guessable subject is only in `data-protection.adoc:159`; that authority and subject are hashed as given is said nowhere.
- fix: One sentence each in `usage.adoc` "Limits" / "What the application owes".
- files: git-directory/doc/usage.adoc
- test: document only

# git-directory-catalogs.adoc

#### DIR-B-3 | low | OPEN
- now: No document of `git-directory`, the concepts or `doc/duties.adoc` names `nosniff` or the media type for serving a stored image.
- fix: Two sentences under "Set the profile image" (`usage.adoc:868`): serve with the media type of `PersonEntry.Image.format()` and `X-Content-Type-Options: nosniff`, because the kept chunks can carry arbitrary bytes.
- files: git-directory/doc/usage.adoc
- test: document only

#### DIR-B-5 | low | OPEN
- now: `CatalogSnapshot.java:959` checks `order` against the published entries only (`checkOrder` about :1161), so an `order` naming a left-out entry makes the catalog unreadable, while `design.adoc:225` says "the rest of the catalog stays served" (also `extending.adoc` about :83). GDR-DIR-9 requires the refusal of an order that names no entry.
- fix: Document the exception: an `order` that lists a left-out entry makes the whole catalog unreadable (simplest; no code change).
- files: git-directory/doc/design.adoc, git-directory/doc/extending.adoc
- test: document only (`CatalogSearchTest#shouldRefuseOrder` covers the refusal)

#### DIR-B-9 | low | OPEN
- now: `design.adoc:97-98` ("a write that sets no contacts never reads them"), `usage.adoc:115-116` ("only for a write that sets contacts or tags") and the outcome table (about :956) disagree with the code, which also reads the catalogs for `entry` of a person with tags (`holding`, `GitPersonDirectory.java` about :1215) and for `find` with tags or sub-teams.
- fix: One rule in all three places naming both the writes and these two reads.
- files: git-directory/doc/design.adoc, git-directory/doc/usage.adoc
- test: document only

#### DIR-B-6 | low | OPEN
- now: `git-directory/doc/design.adoc:26-27`, as DIR-A-7.
- fix: As DIR-A-7.
- files: git-directory/doc/design.adoc
- test: document only

#### DIR-B-7/1 (module-info) | low | OPEN
- now: `git-directory/src/main/java/module-info.java:24-25`: "the list files of the catalogs, whose root is a sequence".
- fix: The root of a catalog list file is a mapping; only `erasures.yaml` has a root sequence.
- files: git-directory/src/main/java/module-info.java
- test: document only

#### DIR-B-7/2 (README) | low | OPEN
- now: `git-directory/README.adoc:111-112`: "reads the catalog files and `erasures.yaml`, whose root is a sequence".
- fix: Attach "whose root is a sequence" to `erasures.yaml` alone.
- files: git-directory/README.adoc
- test: document only

#### DIR-B-7/3 (extending) | low | OPEN
- now: `git-directory/doc/extending.adoc:227`: the reader "reads lists and `erasures.yaml`".
- fix: It also reads `catalog.meta.yaml`, the entry files of a directory catalog and `erasures.yaml`.
- files: git-directory/doc/extending.adoc
- test: document only

#### DIR-B-7/4 (package-info) | low | OPEN
- now: `git-directory/src/main/java/de/cuioss/git/document/directory/package-info.java:21-22`: "the read side of the person directory".
- fix: Name the person directory, reads and writes.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/package-info.java
- test: document only

#### DIR-B-7/5 (CatalogEntry) | low | OPEN
- now: `CatalogEntry.java:35` and :42-43 name neither the catalog `communication-type` nor its field `pattern` (`CatalogSnapshot` puts it into `fields`).
- fix: Add both.
- files: git-directory/src/main/java/de/cuioss/git/document/directory/CatalogEntry.java
- test: document only

#### DIR-B-7/6 (image "not opened") | low | OPEN
- now: `git-directory/doc/design.adoc:1864-1865`, `usage.adoc:967` and the Javadoc of the detail constant `IMAGE_FILE_TOO_LARGE` (`GitPersonDirectory.java:333`) say an oversize image is "not opened"; `image(PersonIndex, String)` (`GitPersonDirectory.java:1541-1550`) opens it, compares the size and closes it.
- fix: Write "not served" in all three places.
- files: git-directory/doc/design.adoc, git-directory/doc/usage.adoc, git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java
- test: document only

#### DIR-B-7/7 (EasyMock) | low | OPEN
- now: `git-directory/README.adoc:119`, as DIR-A-17.
- fix: Add EasyMock.
- files: git-directory/README.adoc
- test: document only

#### DIR-B-8 | low | PARTLY
- now: As DIR-A-16: `git-directory/doc/LogMessages.adoc:40-41` lacks five operations.
- fix: Add them.
- files: git-directory/doc/LogMessages.adoc
- test: document only

#### DIR-B-14 | low | OPEN
- now: `doc/adr/0013-*.adoc:101`: "There is no fallback to today's root sequence."
- fix: "A root sequence is refused."
- files: doc/adr/0013-*.adoc
- test: document only

#### DIR-B-13 | info | PARTLY
- now: `usage.adoc:879-885` now names colour profile and animation as kept. It does not say that the limits come from the headers.
- fix: One sentence under "Set the profile image"; the rest of the observation asks for no change.
- files: git-directory/doc/usage.adoc
- test: document only

#### DIR-B-16 | info | OPEN
- now: GDR-DIR-10 (`doc/requirements/git-directory.adoc:196`) and `doc/concepts/directory-and-catalogs.adoc:207` list the display fields for "roles, teams and application catalogs", without communication types. The other bullets ask for nothing.
- fix: Name communication types in both.
- files: doc/requirements/git-directory.adoc, doc/concepts/directory-and-catalogs.adoc
- test: document only

# git-messaging.adoc

#### DOCS-6 | low | OPEN
- now: The "open defect" of GDR-DIR-7 (doc/requirements/git-directory.adoc:155-157, doc/README.adoc:336-337, git-directory/doc/design.adoc:24-25) no longer exists: GitPersonDirectory.pseudonym refuses a pair without bound entry and every write resolves its author through it (git-store/src/main/java/de/cuioss/git/document/store/AuthoredWrites.java:84-113).
- fix: Delete the three remarks.
- files: doc/requirements/git-directory.adoc, doc/README.adoc, git-directory/doc/design.adoc
- test: document only

#### DOCS-7 | low | OPEN
- now: git-directory/doc/design.adoc:26-27 says tags of a document do not exist.
- fix: List GDR-DIR-11 as implemented; tags of a document are GDR-FORMS-10.
- files: git-directory/doc/design.adoc
- test: document only

#### BUILD-1 | low | OPEN
- now: git-directory/src/main/java/module-info.java:25 says "root is a sequence"; GDR-DIR-9 requires a mapping with the sequence `entries`.
- fix: Correct the Javadoc.
- files: git-directory/src/main/java/module-info.java
- test: document only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-08-directory-persons-and-catalogs.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
