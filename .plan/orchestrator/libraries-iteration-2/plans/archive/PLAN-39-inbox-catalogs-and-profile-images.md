# PLAN-39: The inbox, the catalogs and the profile image hold what their documents claim

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Seven findings of severity medium of the quality report (reviewed at `7169aa74`) in the modules no running plan touches:
MSG-1, MSG-2 and MSG-3 (`doc/quality-report/git-messaging.adoc`), DIR-B-1, DIR-B-4 and DIR-B-12
(`doc/quality-report/git-directory-catalogs.adoc`) and TS-3 (`doc/quality-report/git-timestamp.adoc`). The places named below were
re-read at `ba4dcea8`; the lines of `git-messaging-inbox` and `git-directory` moved with #227, #236 and #242, so each deliverable
names the place as it is now, and the run reads the finding for the rest. After this plan each claim the report quotes is true.

## Deliverables

1. **An inbox message that was saved has a report, also when a listener throws** (MSG-1). A commit listener or index contributor on
   the writer of `persons` throws after the push; `git-store` keeps the commit and lets the exception propagate. `InboxWrites.save`
   passes no `SaveReceipt`, so `Inbox.deliver` ends with the exception, `Messaging.send` records no report for the recipient, and an
   application that sends again to everybody the `SendReceipt` leaves open delivers the message twice. The inbox saves with a
   `SaveReceipt`, and the `SendReceipt` of the send reports the delivery that was saved, beside the exception that still propagates.
   No source of `git-store` changes. `SendReceipt`, both usage guides and the listener row of
   `git-messaging-inbox/doc/extending.adoc` state the case.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **`carryOpen` answers `OK` only when every open message is in the target** (MSG-2). A recipient whose branch already exists in
   the new repository is skipped and nothing compares the two branches, so a rotation resumed after further writes answers `OK`
   while a later message is missing, a message done meanwhile is open again and the messages of a person erased meanwhile are back.
   A present branch is compared with the open messages of the source by message id, and a difference is refused without naming the
   recipient. The check for a wrong target compares the writer instance only (`Inbox.java:579`, `target == writer`): a second
   writer over the same remote is refused as well. The usage guide says that a rotation resumed after further writes needs an empty
   target.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **`Inbox.open` refuses the writer of another repository than the configured `persons` repository** (MSG-3). `open`
   (`Inbox.java:169`) reads only the retention from the configuration and never compares `directory.persons.repository` (by default
   `directory.repository`) with the alias of the writer. When the configuration names the repository, a writer with another alias is
   `MALFORMED`, as `GitPersonDirectory` and `Catalogs` refuse it; without these keys the choice stays the application's, and the
   Javadoc and the usage guide say so.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A profile image is stored with the parts of an allowlist only, and real images are tested** (DIR-B-1, DIR-B-12).
   `ProfileImage` drops four PNG chunks and two WebP chunks by name (`:96`, `:99`) and copies every other one, so C2PA data
   (`caBX`, `C2PA`) and Exif or XMP in `zxIf`, `tXMP`, `meTa` and `XMP\0` are stored, committed and signed. Chunks are kept by an
   allowlist, as the `APPn` segments of a JPEG are: image, palette, transparency, colour and animation; of a JPEG only the defined
   table, frame and scan segments. GDR-DIR-17 names the kept parts. Tests: a PNG with bytes after `IEND`; one case per part the
   tests never build (PNG `PLTE`, `tRNS`, `iCCP`, an unknown chunk, animation chunks; WebP `ICCP`, `ALPH`, an unknown chunk); the
   pixels of a PNG and a JPEG written by `javax.imageio` are the same before and after stripping. No dependency is added.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **A configured catalog whose file is missing is unreadable, not empty** (DIR-B-4). `CatalogSnapshot.listFile` (`:919-924`)
   publishes an empty catalog for a missing file, so every stored tag of a tag catalog whose `file` names no file counts as
   unknown: persons are returned without those tags, a write of the tags just read removes them, a catalog carrying such a tag
   becomes unreadable, and `GIT_DIRECTORY-1` counts the missing catalog as loaded. A missing file or directory of a configured
   catalog is unreadable, logged with `GIT_DIRECTORY-101` and a rule such as `missing file`, with the behaviour of a broken file
   (tags returned unchecked, a search naming one `UNAVAILABLE`). The built-in catalogs stay empty without a file. The design and
   the usage guide say that an empty catalog is written as `entries: []`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **A token without its signer certificate attribute is covered by tests, and the documents are current** (TS-3, documents).
   `Rfc3161VerifyTest` gains three cases: a token without the signing certificate attribute and one with an empty list in either
   version, each refused with `SIGNER_UNKNOWN` (`TimeStampTokens.java:398`); the list of rules in
   `git-timestamp/doc/design.adoc` names the rule. The requirements, designs, usage and extending guides and the Javadoc of the four
   modules where deliverables 1 to 5 change them, `doc/concepts/data-protection.adoc:173-181`, `AGENTS.md` where it is affected, and
   the line `*Fixed:*` of each of the seven findings.
   - Skills: pm-dev-java:junit-core, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part, or answered by a document, says what is left.
  No other finding is marked. `doc/quality-report/README.adoc` is changed by PLAN-34 at the same time: this plan leaves it, and
  its landing names the rows of its findings there, which a later plan marks.
- **Two plans run beside this one:** PLAN-34 (`git-store`, `git-forms`) and PLAN-38 (the transport of `git-core`). This plan changes
  no source, test or document of `git-core`, `git-store` or `git-forms`. Where a fix seems to need one, stop and ask the owner.
- Only the seven findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway;
  every other one stays for a later plan (operator, 2026-12-25).
- Each fix in code starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in
  the repository; the evidence of each finding says what they did.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value; no detail, log line or commit message
  carries a recipient, a subject, a text, a tag of a person or the name of a file's content.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every finding named in the deliverables has its line `*Fixed:*` in the quality report, and every one fixed in code a test that
  failed before the fix.
- A test sends to two recipients over a real `Messaging` and `Inbox` with a listener that throws: the `SendReceipt` reports the
  delivery that was saved, and sending again what the receipt leaves open leaves one copy in each inbox.
- Tests resume `carryOpen` into a target after a further message, a message done and an erasure in the source: none answers `OK`.
  A second writer over the same remote as target is refused.
- A test opens an `Inbox` with a writer whose alias is not the one `directory.persons.repository` names: `MALFORMED`.
- Tests store a PNG with `caBX`, `zxIf`, `tXMP` and `meTa` and a WebP with `C2PA` and `XMP\0`, each holding a location text: the
  text is in no stored image. A PNG with bytes after `IEND` is stored without them. A PNG and a JPEG of `javax.imageio` decode to
  the same pixels before and after.
- A test leaves the file of a configured tag catalog out of the commit: the stored tags of a person are returned, a catalog carrying
  such a tag stays readable, a search naming the catalog is `UNAVAILABLE`, and the log holds `GIT_DIRECTORY-101`.
- `Rfc3161VerifyTest` holds the three cases, and each fails when the check at `TimeStampTokens.java:398` is removed.
- `git diff --stat origin/main` names no file below `git-core/`, `git-store/` or `git-forms/`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `Inbox.open(StoreWriter persons, Map<String, ?> …)` is at `Inbox.java:169` and the target check `target == writer` at `:579`, at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at ba4dcea8: Inbox.java:169, :579.
- OBSERVED: no file of `InboxWrites.java`, `Inbox.java` or `OpenMessages.java` names `SaveReceipt`, at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: grep at ba4dcea8: no SaveReceipt in git-messaging-inbox/src/main.
- OBSERVED: `ProfileImage.java:96` and `:99` hold the two sets of dropped chunk names, at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at ba4dcea8: ProfileImage.java:96, :99.
- OBSERVED: `CatalogSnapshot.listFile` publishes an empty catalog for a missing file (`CatalogSnapshot.java:919-924`), at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at ba4dcea8: CatalogSnapshot.java:919-924.
- OBSERVED: `TimeStampTokens.java:398` refuses an empty list of identifiers; `git-timestamp/src/main` has no commit since `7169aa74`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at ba4dcea8: TimeStampTokens.java:398; git log 7169aa74..ba4dcea8 of git-timestamp/src/main is empty.
- OBSERVED: `doc/concepts/data-protection.adoc:173` and `:181` hold the two sentences on the stored image, at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at ba4dcea8: data-protection.adoc:173, :181.
- HYPOTHESIS: the `SendReceipt` can report a saved delivery without a change of `git-messaging`'s channel contract `MessageChannel.deliver`; confirm at `Dispatch` and `ChannelResult`, and ask the owner when it cannot.
  - verdict: contradicted | checked_at: 05207009 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: three-layer leaf, re-read: MessageChannel.java:83 at 05207009 adds the default method deliver(Delivery, DeliveryReceipt) and DeliveryReceipt is a new public class; the channel contract changed
- HYPOTHESIS: an allowlist of PNG and WebP chunks keeps every image the three formats' decoders of `javax.imageio` and common browsers show unchanged; confirm against the PNG and WebP container specifications, named with their versions.
  - verdict: unverifiable | checked_at: ba4dcea8 | by: libraries-iteration-2/next | rescoped: n/a | evidence: container specifications not read; the run settles it.

## Expected Surface

- OBSERVED: `git-messaging/src/main/java/de/cuioss/git/document/messaging/`
- OBSERVED: `git-messaging/src/test/java/de/cuioss/git/document/messaging/`
- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/`
- OBSERVED: `git-messaging/doc/`
- OBSERVED: `git-messaging-inbox/doc/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-timestamp/doc/design.adoc`
- OBSERVED: `doc/requirements/git-messaging.adoc`
- OBSERVED: `doc/requirements/git-messaging-inbox.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/quality-report/git-messaging.adoc`
- OBSERVED: `doc/quality-report/git-directory-catalogs.adoc`
- OBSERVED: `doc/quality-report/git-timestamp.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: none
- May run beside PLAN-34 and PLAN-38 (operator, 2026-12-26: scope 3). It shares `AGENTS.md` with both and
  `doc/concepts/data-protection.adoc` with the directory `doc/concepts/` PLAN-34 declares; PLAN-34 names
  `doc/concepts/storage-engine.adoc` there.
- Overlaps with: PLAN-35 (`git-directory`, `doc/requirements/`); never beside it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-39-inbox-catalogs-and-profile-images.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
