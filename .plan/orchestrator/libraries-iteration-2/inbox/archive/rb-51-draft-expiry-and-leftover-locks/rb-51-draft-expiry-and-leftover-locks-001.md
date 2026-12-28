envelope_version=1
sender_type=plan
sender_id=rb-51-draft-expiry-and-leftover-locks
epic=libraries-iteration-2
kind=landing
created=2026-12-28T21:03:28Z

```landing-facts
schema=landing-facts/1
plan_id=rb-51-draft-expiry-and-leftover-locks
epic=libraries-iteration-2
pr=#286
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing: PLAN-51, the draft expiry and leftover lock files

Pull request #286, merged through the merge queue as `9de2bd03` on 2026-12-28. Executor 0.1.2351, lane 0.1.2358
(tolerated skew, last number only).

## Deliverables

1. **No collection while the references cannot be listed, no exception from it** (SEC-B-6, STORE-B-5): done.
   `DraftExpiry` lists every directory below `refs/` and reads every file in them before its first delete (`FAILED`,
   `GIT_STORE-122`); the collection runs through `RepositoryReader.read`.
2. **One unreadable draft stops nobody, the caller learns what was deleted** (STORE-B-6, STORE-B-7): done.
   `expireDrafts` returns `StoreResult<ExpiryReport>` (deleted drafts, unreadable count, undone steps).
3. **A slow upload** (STORE-B-4): done by the documents (first answer chosen by the owner).
4. **A lock file of a killed process** (SEC-A-7): done. `LeftoverLocks` at the first opening of a clone in the JVM.
5. **An expected blob id of any text is a result** (STORE-B-1): done. Nine `ObjectId.isId` sites of `git-store` main use
   `GitIdentity.isFullCommitId`.
6. **Documents**: done. GDR-STORE-7, GDR-STORE-26, design, usage guide, log messages, `AGENTS.md`, the `*Fixed:*` lines
   of the seven findings.

Every "Done when" is met as written; the pull request body lists each with its test and what the base code did.
`git-store` tests: 1692 run, 0 failures. `verify -Ppre-commit` green at the merged head `8d4941e5` without a rewrite;
its one rewrite of the run (an unused import and an indentation, both in tests of the change) is commit `18ef7b14`. CI
green on Java 25 and 27. Sonar: 0 open findings at `8d4941e5`, quality gate OK, new coverage 83.5 %.

## Hypotheses

- JGit 8.0.0 `RefDirectory.scanTree` takes an unlistable directory for an empty one: confirmed by the test, which on
  the base code answered `OK` and pruned a fresh draft commit.
- JGit 8.0.0 `RefDirectory.scanOne` takes a loose reference whose file cannot be read for no reference: found by the
  review before the pull request, confirmed by a test; the check therefore reads every file.
- "An unlistable drafts directory makes `deleteOrphanedApplied` delete the record of a live draft": not shown by a run.
- `StoreWriter.open` fails on a lock file beside a branch: it did not in the test; the saves and the expiry did.
- JGit 8.0.0 enters the id of a tree line into the pool of a walk before the commit fails to parse (CodeRabbit, citing
  the note in `VersionTags`): confirmed by a test; every draft is read on a walk of its own.

## Findings

- Review before the pull request (gate 2): four findings fixed in `9716b031` (unreadable reference file; a delete
  failure named the draft reference, against GDR-NFR-3; the unreadable count masked the real failure; a locked stale
  draft was reported complete).
- CodeRabbit (one review, at `010ef2b5`): four threads and two body findings. Fixed: a locked record without a draft
  left `RECORDS` complete; the shared walk; the inspection of a path in `LeftoverLocks`; the wording on an upload with a
  transform. Answered without a code change: "preserve the report on non-success" (the reviewer withdrew it after
  GDR-STORE-7 was reworded) and the architecture finding on the retry decision.
- Sonar: `java:S1068`, two `java:S5778`, `java:S6539` on `CloneWrites` and a `java:S1192` from a review fix are fixed.

## Decisions taken without asking

- `OK` when the run is complete or deleted at least one draft; otherwise the non-success of the first undone step, or
  `FAILED` `refs/drafts/: <n> unreadable, kept`.
- Four steps in `ExpiryReport.Undone` (`DRAFTS`, `RECORDS`, `UPLOADS`, `COLLECTION`); a reference that stays locked
  unchanged leaves its step undone with a `CONFLICT` naming the prefix.
- The requirement on lock files is placed in GDR-STORE-26. The lock WARN names a count and a prefix only. The removal
  is best effort, once per clone and JVM.
- The check of the references follows symbolic links and reads every file.
- GDR-STORE-7 was reworded after the review: the deleted drafts reach the caller whatever came after the delete; a run
  that deleted no draft names the first step it left undone. No report on a non-success.
- `doc/duties.adoc`, which `main` brought with #285 during the run, was updated; it is outside the expected surface.
- Format validator: 9 new `list_formatting` warnings on wrapped list items in the files' existing style, left.
- Duplicated test helpers across the test classes were left (Sonar duplication 0.0 %).
- Commits no reviewer saw as a whole: `4a7e5925`, `e2eac017`, `8d4941e5` (the fixes of the CodeRabbit review; its
  account-wide rate limit allowed no second review). CodeRabbit verified `e2eac017` and two of the fixes of `4a7e5925`
  in their threads. Sourcery declined (monthly quota), optional.

## Questions asked

- D1 to D4 at the start: expiry instant stays `now`; a report record; the upload stall by the documents; lock files
  removed at the first open.
- `java:S6539` on `StoreWriter` (21 types named by its public API, limit 20): the owner chose to operator-select it.
  It is suppressed with the finding key `AaK8RD7O8bjQ9Gp3s10J`, and the design names the exception.

## Residue

- Left out on purpose by the spec: SEC-B-7, STORE-C-2, STORE-B-2, STORE-B-3, STORE-A-11, STORE-A-12, NEW-CORE-A-2.
- A fault of the file system that begins during the collection is not covered (expiry instant `now`, D1).
- Not removed at the opening: `gc.pid`, `gc.log.lock`, `config.lock`, `HEAD.lock`, `shallow.lock`, temporary files
  below `objects/`.
- `LeftoverLocks.Search.inspect` has no test that denies the inspection of a path.
- Runbook: three attempts to clear `java:S6539` by moving code cost three pushes before the question was asked; a
  facade whose public API names the types leaves nothing to move. The guessed pull request number was taken by another
  pull request. The build queue held each build up to 45 minutes behind builds of other repositories that run alone.
