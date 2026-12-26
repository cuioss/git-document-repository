# Landing analysis: PLAN-39, inbox, catalogs and profile images

epic: libraries-iteration-2
workstream: WS-08
pr: #250

- Pull request: #250, merged through the merge queue as `05207009` on 2026-12-26 10:47 UTC (head `43a04f85`, 45 files,
  +2566 / −226, one PR).
- Run: `/land-spec`, runbook lane `rb-39-inbox-catalogs-and-profile-images`, Fable 5.2, effort not named, plugin
  0.1.2319. Landing message `rb-39-inbox-catalogs-and-profile-images-001` (landing-check: complete except
  `total_tokens`, which the lane sends as `unknown`).
- Re-read at 2026-12-26 11:04 UTC, after the merge: `merge_allowed: true`, 0 unresolved threads; on the merge commit
  `build (25)`, `build (27)`, `sonar-build`, `conclusion` and Scorecard pass. Sonar: the analysed revision is the head
  `43a04f85`; the count of open findings is `undecidable` after the merge (`head_revision_unavailable`), so the lane's
  `0` is not re-verified. The gate counts 0 review-body findings against the run's 2: the known parser gap,
  `undecidable` by the rule of the landing-payload spec; the lane says so itself.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`M/` = `git-messaging/src/main/java/de/cuioss/git/document/messaging/`, `I/` =
`git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/`, `D/` =
`git-directory/src/main/java/de/cuioss/git/document/directory/`; at `05207009`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A saved inbox message has a report when a listener throws (MSG-1) | shipped, with m1 | `I/Inbox.java:314-326`, `M/Dispatch.java:251-267`, `M/DeliveryReceipt.java`; `InboxSendReceiptTest`, `SendReceiptTest` |
| 2 | `carryOpen` is `OK` only when the target holds every open message (MSG-2) | shipped, with m2 | `I/OpenMessages.java:127-150`, `I/Inbox.java:648`; `InboxRotationTest` |
| 3 | `Inbox.open` refuses the writer of another repository (MSG-3) | shipped-as-specified | `I/Inbox.java:200-203`, `I/InboxConfiguration.java:83`; `InboxOpenTest` |
| 4 | A profile image keeps an allowlist (DIR-B-1, DIR-B-12; DIR-B-2 in the same place) | shipped-as-specified | `D/ProfileImage.java:444`, `:658-678`, `:946-1002`; `ProfileImagePartsTest`, `ProfileImageDecodedTest`, `ProfileImageStoredTest` |
| 5 | A missing file of a configured catalog is unreadable (DIR-B-4) | shipped, with m3 | `D/CatalogSnapshot.java:1030`; `MissingCatalogFileTest` |
| 6 | TS-3 and the documents | shipped | three cases in `Rfc3161VerifyTest`; eight `*Fixed:* #250` lines (MSG-1 to MSG-3, DIR-B-1, -2, -4, -12, TS-3), no other finding marked, `README.adoc` untouched |

All 45 files are explained; `doc/concepts/directory-and-catalogs.adoc` is beyond the spec's list and disclosed. No file
below `git-core/`, `git-store/` or `git-forms/` changed.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; it reports no write.
Verdict: **layer 1 sound, one hypothesis refuted, one not shown by reading; layer 2 implemented; layer 3 no blocker,
no major, minors.** The orchestrator re-read m1 to m4 at their lines.

### Layer 1 — Specified

- The six OBSERVED claims held at the parent `7b51e1fe`: checked, confirms. Already `corroborated`.
- H1 (the receipt reports the delivery without a change of the channel contract): refuted. `MessageChannel` gained the
  default method `deliver(Delivery, DeliveryReceipt)` (`M/MessageChannel.java:83`) and the module a new public class.
  Persisted `contradicted`.
- H2 (the allowlist keeps every image decoders and browsers show unchanged): not shown by reading; the standards are
  not on the machine and no test decodes WebP. The settled `unverifiable` stands.
- The Done-when on TS-3 names one check for three cases; two are guarded by `TimeStampTokens.java:1135-1137`. The owner
  answered in the run: each by its own check.

### Layer 2 — Implemented

- Every deliverable and readable Done-when traces to code and to a test that can fail.
- m1: the lane changed the channel SPI without asking the owner, although the spec sends that case to the owner; it
  lists the change under its decisions.
- m3: the `*Fixed:*` line of DIR-B-4 does not say what is left (below).
- Run-only conditions are not shown by reading; CI is green on the merge commit.

### Layer 3 — Correct

- No blocker and no major.
- Sound by reading: every length the image parsers read is checked against the buffer, no path to an unchecked
  exception was found, an output never exceeds the bound, data after the end of an image is dropped, the RIFF size and
  the `VP8X` flags are rewritten, the orientation of a JPEG is kept; the receipt records earlier recipients and both
  passes and gives no second report for a returned failure; the rotation refuses before any save for all recipients and
  names no recipient; a missing catalog file makes only that catalog unreadable.
- Not shown by reading: the rotation under concurrent writes, several `origin` URLs or `insteadOf`; an existing
  deployment with many configured catalogs and no `main`.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No raw broad catch or throw in main sources | conforms | none in the four modules |
| Only a test method declares `throws Exception` | deviates | helper at `MissingCatalogFileTest.java:100` |
| Results for expected outcomes | conforms | `D/ProfileImage.java:346-369`, `I/OpenMessages.java:127-150` |
| Reads through `RepositoryReader` | conforms | `I/OpenMessages.java:134-141` |
| Javadoc on new public API | conforms | `DeliveryReceipt`, `MessageChannel.deliver`, the three constants of `Inbox` |
| One `LogRecord` holder, `LogMessages.adoc` in step | conforms | no new record |
| No subject, text, address or tag in a detail or log line | conforms | constant details |
| No test reads a document | conforms | none |
| Standards cite the source checked | conforms | PNG Third Edition, RFC 9649, ITU-T T.81 |
| A question the spec does not settle goes to the owner | deviates | m1 |
| A finding fixed in part says what is left | deviates | m3 |
| No dependency, `.github/project.yml` untouched, the three lower modules untouched | conforms | diff |

## Minors kept here (no deliverable)

- m1 `M/MessageChannel.java:83`: the SPI change without the owner's answer. Re-read.
- m2 `git-messaging-inbox/doc/usage.adoc:166-167`, `design.adoc:354-356`, `I/OpenMessages.java:181-193`: "A second
  writer over the same remote is `MALFORMED`, however its remote is spelled" is too wide. The comparison is
  `StoreRepository.physical()`, which does not conflate a relative and an absolute path, `..`, symbolic links, host
  aliases or `https` against `ssh` (`git-store` `RemoteKey.java:65-66`). Input: a second writer whose `origin` is a
  symbolic link to the repository of the inbox. Effect: not refused; the repository is compared with itself, `OK` with
  no message carried when none is done, else `REFUSED`; nothing is written. Re-read.
- m3 `doc/quality-report/git-directory-catalogs.adoc:113`, `D/CatalogSnapshot.java:484-486`: DIR-B-4 also says that
  `GIT_DIRECTORY-1` counts the missing catalog as loaded; it still does, as for a broken file, and the `*Fixed:*` line
  does not say so. Re-read.
- m4 `MissingCatalogFileTest.java:100`: a test helper declares `throws Exception`. Re-read.
- info: with two or more configured catalogs missing, `Catalogs.saveStep()` refuses a save that adds only one
  (`D/CatalogSnapshot.java:1001`; the guide allows it, `git-directory/doc/usage.adoc:361-362`).
  `git-directory/doc/design.adoc:306` is wrong for a directory catalog with other entry files: a new entry put as a
  link is ignored and the save goes through. A repository key that is no alias is `MALFORMED` with the detail of
  another repository, not naming the key (`I/InboxConfiguration.java:89`, `I/Inbox.java:185`).
- The lane's residue: no test has an index contributor that throws after the save of a delivery; WebP is decoded by no
  test; a kept part of an image is kept unread (stated in GDR-DIR-17 and the `*Fixed:*` line of DIR-B-1); DIR-B-3
  (low) is open.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: setup, implement, build-gate, self-review (clear), pr, reviews, merge: all done.
- Reviews: CodeRabbit, four threads and two body findings, all fixed in `4c68d735`; `4c68d735` and `43a04f85` were seen
  by no full review. Sourcery did not review (allowance used up).
- The owner answered one question in the run (TS-3).
- Executor 0.1.2319, lane 0.1.2329. The spec was read from the ledger worktree.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-34, PLAN-38 and then PLAN-37; `AGENTS.md` and
  `doc/concepts/data-protection.adoc` were shared with PLAN-34, as the operator accepted. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-39: `shipped`, `pr` = `#250`, `landing` = `landings/PLAN-39.md`, plan id
  `rb-39-inbox-catalogs-and-profile-images`; message archived; row and spec archived.
- Claim H1 of the spec persisted `contradicted`.
- The landing-record defect extended (#250: 2).

## Follow-Ups

- None planned by the profile: no blocker and no major.
- The rows of MSG-2 (`doc/quality-report/README.adoc:165`) and DIR-B-4 (`:174`) are marked by PLAN-40, deliverable 6.
