envelope_version=1
sender_type=plan
sender_id=rb-66-proofs-read-once-and-refusals-tested
epic=libraries-iteration-2
kind=landing
created=2027-01-02T02:22:18Z

```landing-facts
schema=landing-facts/1
plan_id=rb-66-proofs-read-once-and-refusals-tested
epic=libraries-iteration-2
pr=#315
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

## Deliverables

All in #315, merged as `ec24b0a2`.

1. The anchor verification reads each notes commit against the one before (`NotesChain`, new in `git-core`). 1,000 proofs: 173,374 to 3,548 trees, 866 to 440 ms; 3,000 proofs: 681,262 to 11,557 trees, 6,396 to 585 ms. Two consecutive builds on one machine, load average 3.3 for the base and 7.1 for the head.
2. `RepositoryGuard` counts how often a branch was taken out; `GitPersonDirectory` and `Catalogs` compare the count before and after a read, and their own marks are gone. `subscribe` inside a save step, or a provider a due check calls, throws `IllegalStateException`.
3. The index tells its contributor a path it cannot hand over. `DocumentIndex` answers a document as unreadable when that is its file, its status or a part.
4. Tests for the refusals of STORE-D-3 and TEST-2. The condition each one depends on is in the body of #315; each was removed and the test seen to fail.
5. The documents, with `*Fixed:*` at STORE-D-3 and `*Fixed in part:*` at TEST-2.

## Hypotheses

- Comparing two notes trees path by path gives every changed note: confirmed with two exceptions. A tree that names one object at several paths is read in full at its commit, because the last path counts. JGit 8.0.0 orders the directory `ab` and a malformed `ab/x` as equal, so the names are compared too.
- The rows of TEST-2 are executed by no test: confirmed, except the row of the shallow clone, which `AnchorVerificationTest.shallowRepository` covers.

## Findings

- CodeRabbit: 5 threads and 1 finding in the review body, all valid and answered. The one that mattered: `ab` against `ab/x` kept a removed note and passed over a new one.
- Sonar: 2 at the first head, both fixed; 0 at the merged head.
- Own review before the pull request: no blocker. It found that a link beside a healthy document made that document unreadable, and that a refused tag query skipped the comparison of the count. Both fixed.

## Decisions taken without asking

- Main code outside the expected surface: `NotesChain` and `GitNotes` in `git-core`, so that one reader knows the form of a notes tree; `DocumentHistory` in `git-messaging-inbox`, which has to read an earlier version as the index does; small changes in `BranchHold`, `StoreClone` and `CommitListener`.
- A message file that is a link or above 16 MiB now fails the search of its recipient as `MALFORMED`. Before, it left the whole inbox unread.
- No reviewer saw two commits: `4582276b`, the merge of `main` with #314, and `df8d379b`, the fixes of the review. CodeRabbit confirmed the fix of `NotesChain` in its thread. A second review was requested and refused by the rate limit; it was not required. Sourcery refused the size (above 2,500 lines).
- Executor 0.1.2369, lane 0.1.2373: within the allowed distance.

## Questions asked

None.

## Residue

- TEST-2: the two rows of `TransitionStep` are open. PLAN-64 works there.
- `Deadlines` in `git-forms`: a version larger than 16 MiB in the history read for `within` and `review-interval` makes the document search `UNAVAILABLE`, while a version that cannot be decoded is passed over. This plan might change `DocumentIndex` only. The documents state it.
- The guard on the length of an SSH signature has no test: the JDK refuses such a signature as well, so its removal changes nothing a caller sees.
- A reader that loads while an open takes `main` out and then withdraws that keeps its stale mark until the next commit of `main`. The window is very narrow and was there before.
- `main` deleted on the remote while the clone lacks it: the directory stays `UNAVAILABLE` until the next commit of `main`. Documented.
- An `IndexContributor` may still subscribe: it runs under no lock the refusal looks at.
- Whether a later repository of an alias may anchor subjects of an earlier one stays open, as the spec says.
- Workflow runs of the merge commit on `main`: all green, the deploy of the snapshot included.
- The runbook, missing: evidence by mutation or by a base measurement holds the worktree while its build is queued, up to 29 minutes here. Collect every such change into one run, and push to CI while the local build waits.
- The runbook, missing: `-Dmaven.test.failure.ignore=true` is needed to see every failure of a mutation across modules; the build still reports `failure`, and reports of earlier runs stay in `target/surefire-reports`, so their time has to be read.
