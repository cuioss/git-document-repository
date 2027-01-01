# PLAN-09: git-messaging and its inbox: what no send can write is no message

epic: quality-report
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on `git-messaging` and `git-messaging-inbox`. The inbox returns a pushed file as a message although no send can write it, a misspelt `fallback` sends over an excluded channel, a link without a host is accepted, and several guards have no test.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **What is refused.** A body no send can write is no message when it is read. An unknown key of the section `messaging` is refused. A link template for `http` or `https` needs a host. Three records render no pseudonym.
   Findings: MSG-7, MSG-9, MSG-13, MSG-19.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
2. **The missing tests.** Each refusal or rule named below gets the test it lacks.
   Findings: MSG-17, TEST-3.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **Documents and Javadoc.** The corrections below; the text states what the code does.
   Findings: MSG-4, MSG-6, MSG-8, MSG-11, MSG-10, MSG-12, MSG-14, MSG-15, SEC-C-9/1, DOCS-12, DOCS-20.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

- MSG-14: are attachments of messages wanted now that `Binaries` exists? Recommendation: no; they stay deferred, and the condition that is met is deleted from the text. Ask before deliverable 3.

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

- A pushed message file with a `javascript:` link is returned by no query and stops no other message of the inbox.
- A misspelt `fallback` stops the start and is named; the section `inbox` does not.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
- HYPOTHESIS: `MessageBody.refusal()` refuses no body an earlier send of this library has written — confirm/refute at `git-messaging/src/main/java/de/cuioss/git/document/messaging/MessageBody.java` § `refusal` (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/adr/0014-Messaging_is_a_sending_API_with_a_channel_SPI_and_a_local_inbox_kept_per_recipient_in_Git.adoc`
- OBSERVED: `doc/concepts/messaging.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-messaging.adoc`
- OBSERVED: `git-messaging-inbox/doc/design.adoc`
- OBSERVED: `git-messaging-inbox/doc/usage.adoc`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/Inbox.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/InboxQuery.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/MessageFile.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/TaskQuery.java`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/WorkflowTask.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/DocumentFixtures.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/DueNotificationsTest.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/InboxRemovalTest.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/InboxSecretsTest.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/MessageFileTest.java`
- OBSERVED: `git-messaging/doc/design.adoc`
- OBSERVED: `git-messaging/doc/extending.adoc`
- OBSERVED: `git-messaging/doc/usage.adoc`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/Delivery.java`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/LinkTemplate.java`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/MessageBody.java`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/MessagingConfiguration.java`
- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/MessagingOutcome.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/LinkTemplateTest.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingConfigurationTest.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingFallbackTest.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingOpenTest.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingSendTest.java`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/SendReceiptTest.java`

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: none by code. `libraries-iteration-2` PLAN-64 changes `WorkflowTasks`, which this plan leaves alone
- Adjacent to: the subject rule on direction overrides (MSG-18, PLAN-08) and the erasure texts (MSG-16, PLAN-10)

## Verified Findings

Checked at `436cda02` against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### MSG-7 | low | OPEN
- now: `MessageFile.decode` (`git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/MessageFile.java:139-160`) checks keys, URI syntax and size only; it accepts an empty, relative or `javascript:` link and a two-line subject. `usage.adoc` does not say that the sender is the text of the file. `MessageBody.refusal()` is package-private (`MessageBody.java:86`). `MessageFileTest` has no decode case for these.
- fix: Make `MessageBody.refusal()` public; `decode` gives no message for a refused body or a link that is not absolute and hierarchical. Say in `usage.adoc` that sender, subject, text and link are the file's content and that only a verified commit signature proves who wrote it.
- files: git-messaging/src/main/java/de/cuioss/git/document/messaging/MessageBody.java, git-messaging/doc/design.adoc, git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/MessageFile.java, git-messaging-inbox/doc/design.adoc, git-messaging-inbox/doc/usage.adoc, doc/module-reference.adoc, git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/MessageFileTest.java
- test: `MessageFileTest`: a file with a `javascript:`, empty or relative link or a two-line subject is no message.

#### MSG-9 | low | OPEN
- now: `MessagingConfiguration.from` (`MessagingConfiguration.java:93-117`) reads `link-template`, `fallback`, `channels` and ignores every other key; `git-messaging` documents do not say so (the inbox does for its own section, `git-messaging-inbox/doc/design.adoc:222`).
- fix: Refuse an unknown key of `messaging` other than `inbox` as `MALFORMED` naming the key, so a misspelt `fallback` cannot send over an excluded channel.
- files: git-messaging/src/main/java/de/cuioss/git/document/messaging/MessagingConfiguration.java, git-messaging/doc/design.adoc, git-messaging/doc/usage.adoc, doc/module-reference.adoc, git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingConfigurationTest.java
- test: `MessagingConfigurationTest`: `falback: []` is refused; add `@EnableGeneratorController` there.

#### MSG-13 | low | OPEN
- now: `LinkTemplate.of` (`LinkTemplate.java:107-117`) requires absolute and hierarchical and compares the authority only; `https:/app.example/{id}` is accepted. `LinkTemplateTest` has no such row.
- fix: Require an authority for the schemes `http` and `https` (case-insensitive); other schemes such as `app:/documents/{id}` stay accepted.
- files: git-messaging/src/main/java/de/cuioss/git/document/messaging/LinkTemplate.java, git-messaging/doc/design.adoc, git-messaging/doc/usage.adoc, doc/module-reference.adoc, git-messaging/src/test/java/de/cuioss/git/document/messaging/LinkTemplateTest.java
- test: `LinkTemplateTest`: `https:/app.example/{id}` is refused.

#### MSG-19 | info | OPEN
- now: `InboxQuery.java:39`, `TaskQuery.java:31`, `WorkflowTask.java:37` keep the record `toString` with the pseudonyms; `InboxMessage` and `DueNotification` override theirs.
- fix: Override the three like `DraftQuery` does (no pseudonym).
- files: git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/{InboxQuery,TaskQuery,WorkflowTask}.java, git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/InboxSecretsTest.java
- test: `InboxSecretsTest`: the three renderings hold no pseudonym.

### Deliverable 2

#### MSG-17 | low | OPEN
- now: All seven rows are still untested: (1) `MOVED` (`DueNotifications.java` about :118) is named by no test; (2) no directory that throws in `SendReceiptTest` or elsewhere; (3) no `LinkageError` case (`FailingChannel` throws in its constructor); (4) `MessagingSendTest.java:356` repeats an unknown recipient only; (5) no `expire` with a `done` instant after `now` (`Inbox.java:552-561`); (6) `DocumentFixtures.Versions` writes working branches of one collection kind only, nothing on `main` or a numbered kind; (7) `InboxSecretsTest` never calls `carryOpen`.
- fix: Add the seven tests, `MOVED` and `main`/numbered kind first.
- files: git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/{DueNotificationsTest,DocumentFixtures,InboxRemovalTest,InboxSecretsTest}.java, git-messaging/src/test/java/de/cuioss/git/document/messaging/{SendReceiptTest,MessagingOpenTest,MessagingSendTest}.java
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
- part of this plan: the class of `git-messaging` only

### Deliverable 3

#### MSG-4 | low | OPEN
- now: `DocumentHistory.version` still walks `reader.history` in doubling pages. `git-messaging-inbox/doc/design.adoc:323` says "a document with few versions costs few reads", `usage.adoc:315-316` "Its cost grows with their number and versions". `DocumentHistoryTest` has no commits of other documents.
- fix: Correct both sentences: the cost is the number of due documents times the commits their branches reach (simplest; a walk that stops at the creating commit would change `git-core`, and `git-forms` `Deadlines.entered` has the same pattern).
- files: git-messaging-inbox/doc/design.adoc, git-messaging-inbox/doc/usage.adoc
- test: document only

#### MSG-6 | low | OPEN
- now: `DocumentPaths.key` (`git-store/src/main/java/de/cuioss/git/document/store/DocumentPaths.java:70-101`) gives a lower-case or non-ULID name no document; `carryOpen` (`Inbox.java` about :640-665) carries indexed messages only and answers `OK`. `design.adoc:106-108` covers other suffixes and directories only, and :355 says it writes nothing when it cannot read everything.
- fix: State in `design.adoc` and in the rotation steps of `usage.adoc` that only `erase` sees a file of another name and that the rotation does not carry it. (The stronger option, `carryOpen` comparing the files at the tip with the indexed ones and refusing, is a code change in `Inbox`/`OpenMessages` with `InboxRotationTest`.)
- files: git-messaging-inbox/doc/design.adoc, git-messaging-inbox/doc/usage.adoc
- test: document only

#### MSG-8 | low | OPEN
- now: `Dispatch.address` (`git-messaging/src/main/java/de/cuioss/git/document/messaging/Dispatch.java` about :228-243) passes `contact.value()` unchecked; neither "A channel" (`git-messaging/doc/extending.adoc:25-75`) nor `Delivery.External` (`Delivery.java:140-150`) says so.
- fix: State in both that the address is what the person directory holds and that the channel validates it for its protocol (line breaks included) before use.
- files: git-messaging/doc/extending.adoc, git-messaging/src/main/java/de/cuioss/git/document/messaging/Delivery.java
- test: document only

#### MSG-11 | low | OPEN
- now: `git-messaging/doc/design.adoc:55-56` "The recipient is reached over that channel"; `usage.adoc` (report table, `DROPPED` row, about :233) and `MessagingOutcome.java:60-63` "already serves the recipient". A failed call marks the channel used too. `DeliveryReport.java` says it correctly. Every `DROPPED` case of `MessagingFallbackTest` has a delivering channel.
- fix: Write "the channel was already called for this recipient in this send; the report of the used type tells whether the recipient was reached".
- files: git-messaging/doc/design.adoc, git-messaging/doc/usage.adoc, git-messaging/src/main/java/de/cuioss/git/document/messaging/MessagingOutcome.java, git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingFallbackTest.java
- test: test only: `DROPPED` beside a failed channel in `MessagingFallbackTest` (passes today).

#### MSG-10 | low | OPEN
- now: `doc/requirements/git-messaging.adoc:48` and ADR-0014 D17 (`:137`) say "before any delivery"; `Messaging.send` resolves and serves one recipient after the other, as `git-messaging/doc/design.adoc` states.
- fix: "before any delivery to that recipient".
- files: doc/requirements/git-messaging.adoc, doc/adr/0014-*.adoc
- test: document only

#### MSG-12 | low | OPEN
- now: `Inbox.java:384` "nothing being marked" and :582 "nothing being removed", while the class Javadoc says a broken-off push may have reached the remote.
- fix: Delete the two phrases' promise and refer to the class Javadoc for a push that broke off.
- files: git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/Inbox.java
- test: document only

#### MSG-14 | low | OPEN
- now: ADR-0014 D4 (:53-54) says `git-store` does not resolve the sender yet, but it does (`git-store/doc/design.adoc:2736-2744`). D16 (:128-131) and `doc/concepts/messaging.adoc` Open Question 1 (about :285) defer attachments until a binary service exists; `Binaries` exists. The concept (:59) and the ADR name `PLAN-07`/`PLAN-21`.
- fix: Delete the D4 sentence, link GDR-DIR-16 instead of the plan numbers, and state the attachment deferral without the condition that is already met.
- files: doc/adr/0014-*.adoc, doc/concepts/messaging.adoc
- test: document only

#### MSG-15 | low | PARTLY
- now: The example checks `holders.isOk()` (#285, `git-messaging-inbox/doc/usage.adoc:200-203`). It still does not say that a role nobody holds gives an empty list, for which `send` is `OK` without a report (`git-messaging/doc/design.adoc:48`).
- fix: One sentence: an empty list means nobody was asked.
- files: git-messaging-inbox/doc/usage.adoc
- test: document only

#### SEC-C-9/1 (Inbox.deliver) | info | OPEN
- now: The Javadoc (git-messaging-inbox Inbox.java:262-276) does not say that only Messaging calls it.
- fix: One sentence.
- files: git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/Inbox.java
- test: document only

#### DOCS-12 | low | OPEN
- now: One broken anchor: git-messaging-inbox/doc/design.adoc:486 links #_read_what_a_save_or_finalize_wrote_also_when_it_throws; the anchor at git-store/doc/usage.adoc:349 is _read_what_a_save_or_finalize_wrote.
- fix: Correct the link.
- files: git-messaging-inbox/doc/design.adoc
- test: document only

#### DOCS-20 | low | PARTLY
- now: "Seven modules" is fixed. Left: ADR-0014:52-53 ("records that git-store does not do this yet") and ADR-0014:131, doc/concepts/messaging.adoc:285 ("until PLAN-21's binary content service exists"; it exists).
- fix: State the current state; delete the plan references.
- files: doc/adr/0014-Messaging_is_a_sending_API_with_a_channel_SPI_and_a_local_inbox_kept_per_recipient_in_Git.adoc, doc/concepts/messaging.adoc
- test: document only

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-09-messaging-and-inbox.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
