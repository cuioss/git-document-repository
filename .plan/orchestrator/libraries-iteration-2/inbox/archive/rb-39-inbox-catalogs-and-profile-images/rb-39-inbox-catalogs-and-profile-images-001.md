envelope_version=1
sender_type=plan
sender_id=rb-39-inbox-catalogs-and-profile-images
epic=libraries-iteration-2
kind=landing
created=2026-12-26T11:01:09Z

```landing-facts
schema=landing-facts/1
plan_id=rb-39-inbox-catalogs-and-profile-images
epic=libraries-iteration-2
pr=#250
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2319
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# PLAN-39 landed: inbox, catalogs and profile images

Pull request #250, merge commit `05207009` on `main`. The worktree is removed, the branch
`fix/39-inbox-catalogs-and-profile-images` is pruned locally and on the remote, the main checkout is on `main` at the
merge commit.

## Deliverables

1. **MSG-1, done.** The inbox saves a delivery with a `SaveReceipt`. `MessageChannel` has the default method
   `deliver(Delivery, DeliveryReceipt)`; a channel records there that its delivery is made, and `Messaging.send` reports
   it in the `SendReceipt` beside the exception. No source of `git-store` changes. Test:
   `InboxSendReceiptTest` (two recipients, a real `Messaging` and `Inbox`, a listener that throws; sending again what
   the receipt leaves open leaves one copy in each inbox).
2. **MSG-2, done.** `Inbox.carryOpen` compares every inbox the target already holds with the open messages of its
   recipient, by message id, and is `REFUSED` before it writes anything when they differ, naming no recipient. A second
   writer over the remote of the inbox is `MALFORMED`. Tests: `InboxRotationTest` (a resume after a further message, a
   message done and an erasure; four spellings of one remote).
3. **MSG-3, done.** `Inbox.open` refuses a writer whose alias is not the one `directory.persons.repository` names
   (default `directory.repository`) as `MALFORMED`; without the keys the choice is the application's. Test:
   `InboxOpenTest`.
4. **DIR-B-1, DIR-B-12, done.** `ProfileImage` keeps the parts of an allowlist only. Tests: `ProfileImagePartsTest` (43),
   `ProfileImageDecodedTest` (12, pixels of `javax.imageio` equal before and after), `ProfileImageStoredTest` (7,
   through `saveImage`). No dependency added.
5. **DIR-B-4, done.** A configured catalog whose file or directory is missing is unreadable, logged as
   `GIT_DIRECTORY-101` with `missing file` or `missing directory`; a built-in catalog stays empty. Test:
   `MissingCatalogFileTest` (4).
6. **TS-3 and the documents, done.** Three cases in `Rfc3161VerifyTest`; the rule list of the design names the rule;
   requirements, designs, usage and extending guides, Javadoc, `doc/concepts/data-protection.adoc`,
   `doc/concepts/directory-and-catalogs.adoc`, `AGENTS.md` and the `*Fixed:*` lines are current.

"Done when", as measured: `verify` green on Java 25 and 27 at the head `43a04f85`; `verify -Ppre-commit` green at that
head and rewrote nothing (its first run rewrote whitespace in ten files of the footprint, commit `d980a78c`);
`git diff --stat origin/main` named no file below `git-core/`, `git-store/` or `git-forms/` (45 files changed);
Sonar read `0` open findings at the head with the quality gate `OK` (new coverage 97.0 %).

Rows of this plan's findings in `doc/quality-report/README.adoc`, left unchanged for a later plan:

- "A Check That Checked Nothing Reports Success", the table row `Inbox.carryOpen` / "Messages left behind" (MSG-2).
- "An Unreadable Source Counts as Empty", the bullet "a missing catalog file" (DIR-B-4).
- The counts of the module table for `git-timestamp`, `git-directory`: catalogs, tags, images, and `git-messaging` and
  `git-messaging-inbox`. MSG-1, MSG-3, DIR-B-1, DIR-B-12 and TS-3 have no row of their own there.

## Hypotheses

- **H1 (the receipt without a change of the channel contract): confirmed with an addition.** `deliver(Delivery)` and
  `ChannelResult` are unchanged. A channel that throws returns no result, and neither the inbox nor the dispatch may
  catch the listener's exception, so the delivery is recorded through the new `DeliveryReceipt`, passed to a new
  default overload of `deliver`; `Dispatch` reads it when the call ends.
- **H2 (an allowlist of PNG and WebP chunks): confirmed with a qualification.** Checked against the PNG specification,
  Third Edition (sections 11.2, 11.3.1, 11.3.2, 11.3.6 kept), RFC 9649 (2.5 to 2.7) and ITU-T T.81 Table B.1 on
  2026-12-26. The qualification: `bKGD`, `pHYs`, `hIST`, `sPLT` and `tIME` are dropped with the metadata chunks.

## Findings

- **The TS-3 criterion names one check for three cases, and two of them are guarded by another.** With the check at
  `TimeStampTokens.java:398` removed only the case without a signing certificate attribute fails; the two cases with
  an empty list of identifiers fail when `certs.isEmpty()` at `:1135-1137` is removed. See _Questions asked_.
- **The first Sonar analysis listed three findings no local build showed**, `java:S1130` on three tests, fixed in
  `4c68d735`.
- **CodeRabbit's review of `d980a78c`**: four threads and two findings in its body ("Additional comments"), all six
  fixed in `4c68d735`. `review-gate` counted `0` body findings; the count above is my own. One changed code: a
  configured catalog is looked for before its schema is read, so one that lacks both is logged with its source.
- **The executor is behind the lane**: executor `0.1.2319`, lane `0.1.2329`, a distance of 10 in the last number.
- **The spec was read from the ledger worktree** (`spec_source: ledger_worktree`); the main checkout held no copy.
- **The main checkout was not clean at the start**: ` M .plan/marshal.json`, not a change of this run. It is left as it
  was and is still modified.
- **Sourcery did not review**: its monthly allowance of reviewed lines was used up. It is optional.

## Decisions taken without asking

- The PNG allowlist is read strictly, as above. A simple WebP keeps only its first chunk; a frame `ANMF` is rebuilt
  from its header, `ALPH` and bitstream, which fixes the low finding DIR-B-2 in the same place (marked `*Fixed:*`).
  A JPEG keeps `SOFn`, `DHT`, `DAC`, `SOS` to `EXP`, and drops `JPG`, `JPGn`, `RES` and `COM`.
- **A kept part is kept unread.** No length or content check of a kept chunk or segment was added, because the layouts
  were not read verbatim from the specifications. GDR-DIR-17, the data-protection concept, the usage guide and the
  `*Fixed:*` line of DIR-B-1 state the limit: a file built for the purpose can still carry bytes inside a kept part.
- **A missing catalog file also refuses a catalog save.** `Catalogs.saveStep()` refuses a save whose tree lacks the
  file, or the last file of the directory, of a configured catalog; a save that adds the missing file goes through.
  The existing test `CatalogCheckTest.shouldRefuseDeletedDirectoryEntry` has a second entry in its fixture.
- **The rotation compares by message id only**, as the spec says; content is not read. An inbox of the target that
  holds no file is accepted for a recipient without an open message.
- **"The same remote" is decided by `StoreRepository.physical()`** of `git-store`, read from the `origin` of both
  clones, so another spelling of one remote is the same repository.
- New public API: `DeliveryReceipt`, `MessageChannel.deliver(Delivery, DeliveryReceipt)`, and the constants
  `Inbox.TARGET_HELD`, `TARGET_DIFFERS`, `TARGET_UNREADABLE`.
- `doc/concepts/directory-and-catalogs.adoc` is updated too, beyond the documents the spec lists.
- **Commits no reviewer saw**: `4c68d735` and `43a04f85`, the fixes of the review. CodeRabbit's one review per hour
  was used; `resolve` marks it `review_complete_after_handling`, and its review of `d980a78c` is on record. It
  answered in one thread after the push and resolved all four.

## Questions asked

- **TS-3, "each fails when the check at `TimeStampTokens.java:398` is removed".** Asked the owner through the question
  tool, with the two removal runs as evidence. Answer: "Each by its own check". The tests stay as they are, no main
  source of `git-timestamp` changes, and the pull request body records which check guards which case.

## Residue

- No test has an `IndexContributor` that throws after the save of a delivery; the listener case is tested, and both
  leave `save` the same way.
- WebP is not decoded in a test: `javax.imageio` reads none, so the pixel comparison covers PNG and JPEG.
- DIR-B-3 (low, the media type and `nosniff` advice) is open; it is the finding next to the limit "a kept part is kept
  unread".
- The rows of `doc/quality-report/README.adoc` named above still describe the findings as open.
- Nothing is owed on `main`: the two workflow runs of the merge commit, `Maven Build` (snapshot deploy included) and
  `Scorecard supply-chain security`, both succeeded. The pull request does not touch `.github/project.yml`, so no
  Release run started.
