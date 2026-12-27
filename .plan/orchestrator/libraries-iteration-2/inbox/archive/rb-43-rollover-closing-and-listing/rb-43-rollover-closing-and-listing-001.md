envelope_version=1
sender_type=plan
sender_id=rb-43-rollover-closing-and-listing
epic=libraries-iteration-2
kind=landing
created=2026-12-27T01:47:33Z

```landing-facts
schema=landing-facts/1
plan_id=rb-43-rollover-closing-and-listing
epic=libraries-iteration-2
pr=#268
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# PLAN-43 landed: #268, merge commit aab95b36

## Deliverables

1. **M1, closing.** `RunningNumbers.close` records a counter only when it is known: the counter file, the earlier counter the definition continues, or 0 when the registry names the repository the first of its alias. Else `MALFORMED` naming the counter path and the rule, nothing written. A kind at another path than the entry of the writer is an `IllegalArgumentException`. A repository that holds an entry with the next number is not closed either.
2. **M2, listing.** `RepositoryDocuments.unread` names every collection of which any branch holds a file that belongs to no listed key (new package-private `UnreadCollections`). `AliasDocuments.of` refuses an index opened for a collection with another kind than its writer declares.
3. **Small points.** (a) A first entry refused for a missing earlier counter is decided once more after a fetch, before anything is written. (b) The day of the rollover between the check and the attempt has a test; it passed before as well. (c) The extending guide and the design say that `close` asks `Earlier.counter` too.
4. **Documents**, with what PLAN-41 and PLAN-42 left, and after the merge of #266 what PLAN-44 left: `doc/quality-report/README.adoc` names #266 for DIR-A-1, FORMS-B-1 and NEW-FORMS-B-1, `git-forms-schema.adoc` for the last two. Both fixes of `DirectoryYaml` were read in the merged code and have tests there.

Every "Done when" is met; the evidence is in the body of #268. Gate at the final head 207e3644: `verify -Ppre-commit`, 6,009 tests, 0 failures, nothing rewritten. Sonar 0 open, coverage of new code 93.1 %. The runs of the merge commit on `main` (Maven Build with the snapshot deploy, Scorecard) are green. No source below `git-directory`, `git-timestamp`, `git-messaging` or `git-messaging-inbox` was changed by this plan.

## Hypotheses

- The OBSERVED claims were confirmed; `R-001` given twice after two rollovers was reproduced by a test.
- The cost of the listing was measured: 1,000 documents 0.5 to 0.9 s, 3,000 documents 5 to 7 s, with a working branch each. The design states it.
- `spec_differ: true`: the two copies differ in the check stamps of the claims only.

## Findings

- Own review before the pull request: one major (a document on a branch not named after it was not found; now every branch is read), three minor, some nits; what held is fixed.
- CodeRabbit, review of 91833f09: 3 threads and 3 body findings. Fixed: an `UncheckedIOException` of an earlier counter escaped before the draft; a listing over an index opened for no contributor could answer for an earlier commit; the bound of the link of two pseudonyms; the guide for an older closing record below an earlier counter; kinds derived from `Kind.values()`. Wording only: the refusal on a held branch, whose behaviour CodeRabbit then accepted.
- The figures of `review-gate` equal the own count of body findings.

## Decisions taken without asking

- The path mismatch is an `IllegalArgumentException`, as `requireWriter` answers a wrong writer.
- A fetch that fails in 3(a) is the result of the call. 3(a) also covers a definition with the registry and without an earlier counter, and an exception of the earlier counter.
- Closing behind the entries is refused, stricter than the text of the spec, by the rule an allocation has.
- The listing reads every branch, at the cost above. It names a collection for any uncovered file except below a first segment that starts with a dot, so also for a document deleted on `main` and still on an older branch. It can name too much, never too little.
- Commits no reviewer saw as a full review: 986fb8f4, d9204a5c and 7b3387c4 (merges of `main`), 207e3644. CodeRabbit read 986fb8f4 and 207e3644 for the answers in its threads only; `review_complete_after_handling` applied.
- Executor 0.1.2338, lane 0.1.2345 at the start and 0.1.2346 at the end: within the allowed distance.

## Questions asked

One: what the listing does for a document its keys do not show. The owner chose to name the collection only, in the existing `unread`.

## Residue

- `StoreIndex.open` grows with the square of the documents that have a working branch: 4.4 s for 1,000 and 45 to 51 s for 3,000. Not caused here.
- A counter file lower than a readable earlier counter is trusted; an old closing record below an earlier counter is final. The guide names `RunningNumbers.highest` for it.
- Sourcery did not review: its free lines of the month are used up.
- `CatalogEntryTagsTest.shouldRefuseInvalidTag`, case "malformed: a mapping", is unstable when the generated repository name contains "gip". Reported by the PLAN-44 session, not seen here.
- Runbook: the look for builds of other sessions must cover other repositories and come before every full build. The last gate run here overlapped with one of TokenSheriff, whose Maven process the kernel killed for memory.
