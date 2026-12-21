# Landing Analysis: PLAN-07 — Contact attributes, profile image and unique initials of a person

epic: libraries-iteration-2
workstream: WS-03
pr: #174 (`0e1620d9`, merged through the merge queue)

> Landing record for one shipped plan, delivered by the plan-marshall plan `plan-07-directory-contacts`
> (inbox message `plan-07-directory-contacts-012.md`, `landing-check`: `complete: true`). Analysed 2026-12-21 against
> `main` at `0e1620d9`. Plan profile `consolidating`.

## Deliverable Fidelity vs Spec

The spec lists six deliverables; the lane reports "7 of 7". The seventh is the lane's own quality-gate deliverable
(`verify -Ppre-commit` at the plan's head, lesson 006 of the lane). The count is a lane misstatement and is stated here
once; nothing is chased.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 Model and catalog | shipped-as-specified | `Contacts.java`, `CatalogSnapshot.java`, `Catalogs.java`, `CatalogCheck.java`; `PersonEntry.Member` carries `contacts` (`PersonEntry.java:64`); `ContactsTest`, `CatalogsTest` |
| 2 Writes and erasure | shipped-as-specified | `GitPersonDirectory.java` (create, bind, save, prefilled, confirmation take contacts), `PersonSave.java`, `PersonYaml.java`; `ContactWritesTest`, `ErasureTest`, `ConfirmationTest`, `PrefilledEntryTest` |
| 3 Documentation | shipped-as-specified | `doc/requirements/git-directory.adoc` GDR-DIR-16 to 18, concept sections, design, usage, extending, `doc/resources/diagrams/person-entry-structure.svg`, `git-directory/README.adoc` |
| 4 Profile image | shipped-modified | `ProfileImage.java` (PNG, JPEG, WebP walks), upload through `Binaries`, `image(pseudonym)` returns a `BinaryContent`; **owner decisions of 2026-12-20 depart from the spec wording**: a JPEG keeps a rebuilt Exif block holding only the orientation and keeps its colour segments (ICC, Adobe), and loses the JFIF thumbnail. `ProfileImageTest`, `ProfileImageWritesTest` |
| 5 Unique initials | shipped-as-specified | `Initials.java` (candidate order 1 to 4, length 2 up to 6, NFD plus the `FOLDED` map), stored in the entry; `InitialsTest`, `InitialsAssignmentTest` |
| 6 Unbound pair refused, one refusal order | shipped-as-specified | `GitPersonDirectory.java:906` (a hold answers only the thread of the bind's own save); the class Javadoc sentence of L3-1 corrected; `FirstLoginTest`, `GitPersonDirectoryTest` |
| (lane) 7 Quality gate at the head | shipped, lane-added | recorded in the lane's finalize steps (`pre-push-quality-gate:done`) |
| Added, unplanned | see Layer 2 | public `StoreWriter.discardDraft`; `PersonEntry.Member` grew from 3 to 6 components |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`
surface), by reading, with no build, no test run and no write. The orchestrator re-read the points it records below at
their lines on `main` at `0e1620d9` (the list is under Layer 3). What only a run could show is tagged `not shown by
reading`.

- **Dispatch:** one read-only leaf per landing — reason: the merged change is 69 files and +12,087 lines, of which about
  1,000 are the new `ProfileImage.java` and 1,470 changed lines are in `GitPersonDirectory.java` (2,963 lines in all).
- **Verdict:** layer 1 findings (two minors, one info); layer 2 findings (two minors, infos; two `not shown by
  reading`); layer 3 findings (three minors, infos). No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The requirement GDR-DIR-17 still says the module removes the image's metadata "losslessly"; the code keeps a rebuilt Exif orientation, the colour segments and drops the JFIF thumbnail (owner decisions of 2026-12-20), and the requirement does not state those departures | checked (re-read) | refutes | `doc/requirements/git-directory.adoc:318` |
| L1-2 | The rule that `pseudonym` refuses a pair without an entry on every thread breaks any caller that wrote before `create` or `bind`; the documents and `AGENTS.md` say so, but the consuming application's impact is not shown by reading | checked | confirms | `doc/requirements/git-directory.adoc:53` (not re-read), `AGENTS.md` (re-read: the `git-store` and `git-directory` paragraphs state it) |
| L1-3 | The spec objective's "2 or 3 letters" does not survive: requirements, code and tests say 2 to 6 letters, with a NOTE that a hand-written entry may lack initials or duplicate them | checked | confirms | `doc/requirements/git-directory.adoc:311` (not re-read) |
| L1-4 | The Done-when "verify passes on Java 21, 25 and 27" and "Sonar open-finding read is 0" cannot be shown by reading; several Done-when sentences bundle many assertions (the image sentence covers store, read, replace, erase, three refusals), so no single test can fail for the whole sentence | not_shown_by_reading | none | spec Done-when |

**Layer 1 verdict:** findings — 2 minors, 1 info, 1 not shown by reading. No claim section in the spec: no
`corpus set-verdict` call applies.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `Contacts.java`, `CatalogSnapshot.java:1005` | `ContactsTest`, `CatalogsTest` | none | checked |
| 2 | `GitPersonDirectory.java`, `PersonSave.java` | `ContactWritesTest`, `ErasureTest` | none | checked |
| 3 | requirements, concepts, design, diagram | n/a (no document test, by rule) | none | checked |
| 4 | `ProfileImage.java`, `PersonIndex.java:172` | `ProfileImageTest`, `ProfileImageWritesTest` | the test of "no image byte held by the index" asserts that the entry file does not contain `new String(image, UTF_8)`, which is vacuous for binary data (`ProfileImageWritesTest.java:329`); the neighbouring assertions (the file names the id, is smaller than the image) carry the check | checked |
| 5 | `Initials.java:123` terminates for every index up to 10,000 entries | `InitialsTest` (exhaustion of Z-, length growth); stability when later persons join is in `InitialsAssignmentTest` | the 4 to 6 letter fallback is reachable only through a test-only overload | the growth part not shown by reading |
| 6 | `GitPersonDirectory.java:906` | `FirstLoginTest`, `GitPersonDirectoryTest` | the per-call test of the one refusal order (`UNAVAILABLE` for `pseudonym`, `login`, `bind`, `create`) and the other-thread refusal were not located by the leaf | not shown by reading |

Files no deliverable explains (all declared or harmless, none touches `.github/project.yml`, none adds a dependency):
`git-store` `PersonDirectory`, `StoreWriter`, `CloneWrites`, `DraftReferences`, `AuthoredWrites` with their docs and tests;
the ADR 0006 and 0012 amendments; `doc/concepts/messaging.adoc`; `doc/requirements/general.adoc` and `git-store.adoc`;
`README.adoc`, `doc/README.adoc`; `git-forms` `TestPersons` and `PersonFieldCheckTest`; `git-directory/pom.xml` (the
description only) and `module-info.java` (Javadoc only).

| Finding | Claim | File:line |
|---------|-------|-----------|
| L2-1 (minor) | `PersonEntry.Member` is a public record whose canonical constructor grew from 3 to 6 components with no compatibility constructor; the lane's breaking-change list omits it (re-read) | `git-store/.../PersonEntry.java:64` |
| L2-2 (minor) | `StoreWriter.discardDraft` is a new public `git-store` API; the spec asked only for the Javadoc correction of L3-1 and lists one `git-store` file; the PR body names the API but not that it is outside the spec (re-read) | `git-store/.../StoreWriter.java:285` |

**Layer 2 verdict:** findings — 2 minors; two traces `not shown by reading`.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ProfileImage.java:617` (re-read) | a JPEG with a segment whose marker is below `APP0` or above `APP15` (reserved `02-BF`, `JPGn F0-FD`) and any payload | `isKeptSegment` keeps it byte for byte, so such a segment carries metadata through the strip; only `COM` and `APPn` are judged | minor |
| L3-2 | `ProfileImage.java:96` (re-read) | PNG chunks `tIME`, `caBX` (C2PA provenance) or a vendor chunk; WebP chunks other than `EXIF` and `XMP ` | the strip is a deny-list (`tEXt`, `zTXt`, `iTXt`, `eXIf` / `EXIF`, `XMP `), so those survive; the spec wording ("no location or camera data is stored") is met for the named kinds, not for every carrier | minor |
| L3-3 | `Contacts.java:193`, `:229` (re-read for the budget; the lock claim is derived, not re-read) | a catalog pattern prone to backtracking and a list of about 25,000 contacts (the 1 MiB entry cap) | the 6,553,600-read budget is per value, not per call, and a write runs the check under the instance write lock on every attempt, so the lock can be held for minutes | minor (lead for the lock part) |
| L3-4 | `Contacts.java:229` (re-read) | a repetition that makes no `charAt` call, for example `(?:^){2000000000}`, `(?:){N}`, `\A{N}`, `\z{N}` | the budget counts reads of `BoundedValue.charAt` only: the documented zero-width gap, the catalog is trusted not to hold one | info (documented, a review bot raised it twice) |
| L3-5 | `CatalogSnapshot.java:1011` (re-read) | a deeply nested catalog pattern | `checkPattern` catches `PatternSyntaxException` only, so a `StackOverflowError` from `Pattern.compile` is not turned into a refused entry | info |
| L3-6 | `Initials.java:86-94` (re-read) | a name with `Ŧ`, `Ŋ`, `Ə` or `ĸ` | the letter is absent from `FOLDED`, NFD does not decompose it, so it is dropped and the initials come from the remaining letters | info |
| L3-7 | `PersonIndex.java:172` (re-read) | an entry on a SHA-256 object-format repository | the image id must match `[0-9a-f]{40}`, so such an entry is left out of the index as malformed | info |
| L3-8 | `ProfileImage.java:908` (the loop re-read; the copy is not) | an `EXIF` or `XMP ` sub-chunk inside an `ANMF` frame | the leaf reports that frame sub-chunks other than bitstreams are copied whole, so the sub-chunk survives | info (unverified lead) |
| L3-9 | `ProfileImage.java:624` (not re-read) | an `APP2` starting with `ICC_PROFILE\0`, up to 64 KiB | no check that the rest is an ICC profile; the owner-approved colour exception can carry arbitrary data | info |
| L3-10 | `ProfileImage.java:520`, `:971` (the refusal of a height below 1 re-read; the doc claim about `DNL` not) | a JPEG whose SOF height is 0 (height from a later `DNL`) | refused as unreadable although the class Javadoc says `DNL` segments are kept | info |
| L3-11 | `GitPersonDirectory.java:906` (re-read) | a store that resolves the author on another thread | the create/bind hold answers only when `Thread.currentThread()` equals the holder; correct only because `StoreWriter` resolves synchronously on the calling thread | info (confirms) |
| L3-12 | `GitPersonDirectory.java:1` (re-read: 2,963 lines) | none | the class is about 2,960 lines with some 15 public operations: a size and responsibility smell | info |
| L3-13 | `GitPersonDirectory.java:1361`, `:2865` (re-read) | none | two new `@SuppressWarnings("java:S107")` annotations (seven-argument `bind` and one more); `main` before the merge carried none. The owner's rule is "no suppressions as workarounds"; whether S107 on a public API with the attestation argument is the same case is the owner's call | minor (owner's call) |

**Layer 3 not shown by reading:** whether `DomainTermAbsenceTest` passes for the new public `Contact` and `Image` types
(it needs a run; CI was green at the merge); the lock-hold time of L3-3; whether the PNG, JPEG and WebP walks stay
within memory for a hostile 256 KiB input under load. The leaf found no unbounded loop, overflow or memory growth in
the three walks (each loop advances by at least one marker or chunk, reads go through `need()` and long arithmetic).
Confirmed by the leaf and not re-read: uniqueness of initials holds against concurrent writes (`GitPersonDirectory.java:1613`);
`PersonYaml.quoted` leaves no YAML injection through a contact value, and the BOM inconsistency of PLAN-06 m4 is fixed.

**Layer 3 verdict:** findings — 3 minors (L3-1, L3-2, L3-3) and L3-13 for the owner, the rest info; no blocker, no major.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md | no catch or throw of a raw `Throwable`, `Exception`, `RuntimeException`, `Error` in main | conforms | none found in the new main code; `Refused` and `MatchBudgetExceeded` are private specific types thrown and caught inside their class |
| AGENTS.md | results instead of exceptions for expected outcomes | conforms | refusals are `StoreResult` or `DirectoryResult` |
| AGENTS.md GDR-NFR-3 | personal data never in a commit message, trailer, log line or exception message | conforms | details name positions and rules only |
| AGENTS.md | every read of a commit, tree or blob goes through `RepositoryReader` | conforms | `PersonSave.TipObjects` reads through it |
| AGENTS.md | JSpecify, `CuiLogger` with one holder, Javadoc on every public member | conforms | no new log record holder entry in the diff |
| CLAUDE.md | no dependency, `.github/project.yml` untouched | conforms | no `.github` path in the diffstat; `pom.xml`: description only |
| AGENTS.md | no unit test reads a document | conforms | none found in `git-directory` |
| AGENTS.md | domain terms above `git-core` | not_shown_by_reading | needs a run |
| owner memory | no suppressions as workarounds | not_shown_by_reading | L3-13: two new S107 suppressions |

## Minors kept here (no deliverable)

The profile `consolidating` keeps every minor and info in this record: only a blocker, a major, a false claim or a test
that cannot fail becomes a deliverable. None of the findings above is one of those (the vacuous assertion of L2 is
backed by two assertions that can fail).

| Finding | Severity | File:line |
|---------|----------|-----------|
| L1-1 requirement wording "losslessly" | minor | `doc/requirements/git-directory.adoc:318` |
| L1-2 impact of the pseudonym refusal on the application | minor | `doc/requirements/git-directory.adoc:53` |
| L2-1 `PersonEntry.Member` 3 to 6 components | minor | `PersonEntry.java:64` |
| L2-2 public `StoreWriter.discardDraft` | minor | `StoreWriter.java:285` |
| L3-1 JPEG non-APPn segments kept | minor | `ProfileImage.java:617` |
| L3-2 PNG and WebP deny-list | minor | `ProfileImage.java:96` |
| L3-3 contact-match budget per value | minor | `Contacts.java:193` |
| L3-13 two new S107 suppressions | minor | `GitPersonDirectory.java:1361`, `:2865` |
| L3-4 to L3-12 | info | as in Layer 3 |

## Metrics and Anomalies

- Tokens: 203,431,323 (`total_tokens`), a mixed population; the lane says several finalize step rows are unmeasured or
  estimated and its retrospective lists the gaps. Not re-verified.
- Duration: 258,097 s wall (about 71.7 hours). Harness `claude`, model `claude-sonnet-5-5`, effort `high`; the lane ran on
  plan-marshall 0.1.2304.
- Anomalies (from the landing and the lane's eleven candidate lessons): seven functional-review rounds and six
  loop-back rounds granted one at a time; 335 findings across Q-Gate, review bot and Sonar; the functional review was
  closed by the owner's override at two heads (`8c8a0cd0`, `026a1700`), finding `330cfe` accepted; a known wrong
  sentence of `usage.adoc` was accepted to close the review (lesson 001, `f86125`); Sonar failed the gate at `b70df245`
  with 13 findings and a second round found 8 more, all fixed in code (SonarCloud refused a won't-fix for S1130 with HTTP
  400); the scope-creep check fired three times as a false signal; 25 argparse rejections across 11 script notations; a
  work log of 3,952 entries (about 650 KB) from repeated build-server long-poll lines; nine of 41 tasks finished with
  `verification_owed` and no outcome tail; the 6-finalize metrics row ends before it starts (stale `end_time`); the
  change-ledger holds no build row although 260 builds ran.

## Routing and Merge Behavior

- Review: CodeRabbit reviewed eight times (2026-12-20 21:41 to 2026-12-21 11:41), the owner's account answered eleven
  times; 19 reviews in all. Landing numbers: 0 unresolved threads, 0 review-body findings, 0 handled. Re-read by
  `runbook_lane review-gate --pr-number 174` after the merge: 0 unresolved threads, 0 review-body findings,
  `review_body_findings_handled_complete: true`, `merge_allowed: false`, reason `required_review_missing`
  (`coderabbitai`). The gate reads the current state and takes no head, so it cannot say whether it allowed the very
  head the queue enqueued; the difference is not classified as a false claim. The 0 review-body findings repeats the gap
  noted on PR #171 (the gate counted 0 although a body held an "Architecture Findings" entry); the bodies of the eight
  CodeRabbit reviews were not read here, so the count is **not re-verified**.
- CI/merge: merged through the merge queue as `0e1620d9` (one parent, `03e3116e`). The branch was not rebased onto the
  newer `main` (#171 touched `AGENTS.md`, no content conflict; the queue rebased and re-tested): the operator chose the
  queue. No collision with another plan.
- Halt-answer provenance: the functional review was closed by the owner's override at two heads and finding `330cfe`
  was accepted; the landing carries no `answered_by` value, so the provenance of those answers is **not shown**.
- Sonar: lane claims `sonar_open_new_issues=0` at `aa348403` after two rounds of findings fixed in code. The re-read
  (`sonar read_open_issues --pr 174`) is `undecidable` for a merged pull request (`head_revision_unavailable`, analysis
  revision `aa348403`): the `0` is **not re-verified**.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-07 --status shipped`
- [x] row `pr` stamped — `174`
- [x] row `landing` stamped — `landings/PLAN-07.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-07-directory-contacts`
- [x] epic.md narrative reconciled (the two Watches that said "retire when PLAN-07 ships"; the Watches for the findings below; a Decision entry)
- [x] resume anchor updated; `queue-view.md` regenerated
- [x] twelve inbox messages archived; the plan pair archived with `archive-plan`

## Follow-Ups

Routed by the `consolidating` profile (`standards/plan-profiles/consolidating.md`): nothing becomes a deliverable.

- **Owner matters, recorded as a Watch (no plan):** L1-1 (the requirement text of GDR-DIR-17 does not state the owner's
  JPEG departures), L3-13 (two new S107 suppressions), L2-1 and L2-2 (the public `Member` record and `discardDraft`
  beyond the spec), L1-2 (the application's flow before `create` or `bind` is not read).
- **Kept in this record:** the rest of the minors and infos above.
- **Candidate lessons (eleven):** 004 and 005 promoted into the lessons corpus; the other nine are plan-marshall
  subjects, discarded from this epic's corpus and owed to plan-marshall's `lessons-routing` inbox on the operator's word.
- **Next:** PLAN-27 (JGit 8 and Java 25) depended on this plan and is now admitted; PLAN-19, PLAN-26, PLAN-09 and PLAN-10 share
  `git-directory` and `git-store` person files with this landing and re-read them at `main` before they start.
