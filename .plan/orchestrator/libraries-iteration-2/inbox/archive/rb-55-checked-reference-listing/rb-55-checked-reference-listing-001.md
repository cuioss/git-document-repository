envelope_version=1
sender_type=plan
sender_id=rb-55-checked-reference-listing
epic=libraries-iteration-2
kind=landing
created=2026-12-29T05:05:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-55-checked-reference-listing
epic=libraries-iteration-2
pr=#293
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

# Landing: PLAN-55 A reference that cannot be read is never taken for one that is not there

Executor 0.1.2351, lane 0.1.2358 (skew in the last number only, by 7).

## Deliverables

Pull request #293, merged through the merge queue as `232b777d`. One pull request, no split.

1. One checked listing in `git-core`: `RepositoryReader.references(repository, prefix)` and `references(repository)`,
   package-private `CheckedReferences`, `ReferenceListingException`; requirement and design GDR-CORE-23.
2. The draft expiry lists every reference through it before its first delete (M1); operator guidance in
   `git-store/doc/usage.adoc`, _A damaged reference file_.
3. Unreadable draft and collection (M2), by the owner's answer: the collection stays `FAILED` at every run until the
   draft is discarded or its reference removed; `GIT_STORE-125`; `discardDraft` removes such a draft.
4. Every `getRefsByPrefix` / `getRefs` call of the main sources goes through the checked listing; the one call left is
   in `CheckedReferences`.
5. Checkpoints, version tags and the main classes (`VerifyAnchors`, `VerifyFourEyes`, `ListDocuments` exit `2`).
6. Documents: requirements, designs, usage guides, `LogMessages.adoc`, `doc/duties.adoc`, `AGENTS.md`, the `*Fixed:*`
   lines of SEC-B-7, STORE-C-2, STORE-B-6 and SEC-B-6.

Every "Done when" is met as written; the evidence per criterion is in the body of #293. Proof run with the fix off:
28 tests fail, all tests of this change. Index refresh over 10,000 loose references: 37 ms before, 79 ms after.
Quality gate green at the merged head `f6184dd6` with nothing rewritten; Sonar `0` open, gate `OK`, coverage of new
code 86.4 %.

## Hypotheses

- JGit 8.0.0 `RefDirectory` drops what it cannot read without an error: confirmed in the source
  (`scanTree` 505-525, `scanOne` 551-555, `scanRef` from 1259).
- Refuted by the first CI run, not by reading: an unreadable loose file is not always missing from JGit's answer. JGit
  answers a file it read before from its memory while the snapshot of the file is unchanged (`scanRef` 1267-1271,
  `FileSnapshot.isModified` 280-306), and rights are no part of a snapshot. The listing now asks each file itself.

## Findings

- A forced deletion through `RepositoryReader.delete` now reads nothing of the object. A stale kept checkpoint
  reference at a commit JGit cannot parse is therefore dropped by the due check, which then anchors.
- `GitIdentity` lists every reference, so one damaged file below `refs/` ends `lookup`, `resolution`, `candidates`
  and `snapshot` as `FAILED`.
- `DraftExpiry.deleteOrphanedApplied` reports a failed listing of `refs/applying/` with the prefix `refs/applied/`.
  Older than this change; left as it is.

## Decisions taken without asking

- The forced deletion is general (every caller), not a path of `discardDraft` alone.
- Outside the git-forms surface the spec names: `StageOperationsTest.lockAppliedDrafts` (its helper put an empty file
  below `refs/`, which now ends a listing) and the git-forms documents for the exit `2`.
- From the reviews, beyond the spec: an index lists `refs/heads/` also for an operation that moved no reference, also
  a nested one, and goes stale when that fails (one more listing per such operation and index);
  `StoreWriter.subscribe` throws `UncheckedIOException` and registers nothing while the start cannot be listed.
- `attach` of `Catalogs` and `GitPersonDirectory` documents that exception and does not map it to a result:
  `git-directory` is outside the surface.
- Merged on CodeRabbit's reviews of `b93dffaf`, `a0d58fab` and `644d7941` (`review_complete_after_handling`). No full
  review saw `f6184dd6`; the reviewer verified its two fixes in their threads and resolved them.
- Sourcery reviewed nothing (quota until 2027-01-01); it is optional.

## Questions asked

- Deliverable 3, once: whether the collection may stay `FAILED` behind an unreadable draft. Answer: it stays `FAILED`
  until a person removes the draft.

## Residue

- No test reaches two branches of `CheckedReferences`: a plain `FileSystemException` below a file in `isDirectory`,
  and a failure inside the walk (`isGoneSinceListed`). OpenJDK 25 on Linux reports both cases with the two specific
  types.
- `isReftable` reads the configuration on every listing; a configuration that turns unreadable while a writer is open
  makes a listing throw unchecked.
- Every index of a writer lists `refs/heads/` for itself on an operation without a move; one listing per emission
  would do.
- `git-directory` `attach` could answer the refused subscription as a result.
- Runbook: the first CI run was red for a timing-dependent test that was green locally; a run of the new tests on a
  second machine or with a filled JGit cache would have shown it before the pull request opened.
