envelope_version=1
sender_type=plan
sender_id=rb-60-faults-are-visible
epic=libraries-iteration-2
kind=landing
created=2026-12-30T22:35:37Z

```landing-facts
schema=landing-facts/1
plan_id=rb-60-faults-are-visible
epic=libraries-iteration-2
pr=#308
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing: PLAN-60, a branch with a fault is told by every reader, and an index follows its clone

Pull request #308, merged through the merge queue as `adf5c0f9`. The worktree and the branch
`feature/60-faults-are-visible` are removed; the main checkout is on `main` at the merge commit. The lane was at
0.1.2367 when the run began and is at 0.1.2369 now; the executor matched each time.

## Deliverables

1. **A branch an open took out is told (M1).** Done. `RepositoryGuard` keeps the names for every writer of the clone,
   `StoreWriter.takenOut()` answers them, an index that reads such a branch is stale, the directory, the catalogs and
   the inbox answer `UNAVAILABLE`, and the fetch that checks the branch again emits it as returned, without a new
   open. A repository whose `main` was never pushed stays empty and `OK` (`TakenOutBranchTest`, `MainFaultTest`,
   `InboxBranchFaultTest`).
2. **A call ends only at the fault of a branch it uses (M2).** Done. `StoreWriter.fetchFor(Predicate)`; the eight
   callers (`TransitionRunner` twice, `TransitionSave`, `PersonSave`, `Inbox` three times, `OpenMessages`) name their
   branches.
3. **Nested calls are refused (STORE-C-1).** Done. `fetch`, `save`, `finalizeVersion`, `anchor`, an index open and
   the open of a writer are refused as results inside a callback that holds a lock of the clone; a close from a step
   does not wait. The pull request states the lock order and why no cycle is left.
4. **Moves go to every attached writer (STORE-C-3, -4).** Done. A walk that cannot read puts the id back, logs
   `GIT_STORE-127` at WARN with the alias and calls `CommitListener.missed` once per episode; the directory and the
   catalogs answer `UNAVAILABLE` for a lasting failure; the retry runs with every operation of any writer.
5. **An index open reads each document once.** Done within the limit named below. `StoreIndexOpenCostTest` counts
   trees, blobs and the files listed for the four layouts. Measured, directory layout, 1,000 and 3,000 documents:
   files listed 1,001,000 / 9,003,000 before and 2,000 / 6,000 after; trees 1,003,002 / 9,009,002 before and
   4,002 / 12,002 after; time 1.8 s / 18.1 s before and about 1.1 s / 4.4 s after.
6. **Documents.** Done: requirements, the design documents of the store, the forms, the directory and the inbox, the
   usage guides, the module reference, the `*Fixed:*` lines of STORE-C-1, -3 and -4, SEC-B-7 with #297.

## Hypotheses

- "One index lock per writer is enough": refuted. Two writers of one clone then close a cycle through each other's
  observers; the index lock is one per clone (`RepositoryGuard`).
- A line number of the spec pointed into `resume()` instead of the caller it meant; the eight callers were found by
  reading the code.
- The probe "an index is stale at the return of a branch" could not be seen red: every index is invalidated before
  the first observer is called, so the window does not exist for one thread. The probe was removed.

## Findings

- Deliverable 5 has a limit: every working branch has its own tree of the collection directory, and the walk passes
  over its entries. That part still grows with documents times working branches; three times the documents take four
  to nine times as long. The design document and the pull request say so.
- The merge of `main` brought #302, #305 and #307 during the run. #302 changed the test helpers and the workflow
  language, #305 conflicted in `TransitionSave` (resolved: `fetchFor` and the new `appliedBefore`).
- Sonar's first analysis listed 13 findings no local build shows, the analysis of the review fixes 7 more; all fixed,
  0 open at the head, quality gate OK (new coverage 87.4 %, duplication 2.5 %).
- CodeRabbit made three full reviews (18 inline threads, 1 body finding). A fresh agent that read the fix commits
  found one major defect in them (a repaired move whose listener throws at its last commit kept the notice set for
  good), fixed in `5f371bc0` with a test.
- Sourcery refused the pull request by size (optional reviewer).

## Decisions taken without asking

- The names of the branches a clone lacks are kept in the process, not across a restart: a new process tells such a
  branch with its first fetch. The reviewer accepted this.
- A directory nobody asked while `main` was out answers its last checked state until its listener has run, as between
  any move of `main` and that call. The reviewer withdrew the finding.
- The stale mark of the directory and the catalogs keeps one window, with the reviewer's acknowledgement and without
  its agreement: a reader stopped between its question and its mark for a whole cycle of taking `main` out, repair
  and fetch, with a read of the tip before that cycle, marks nothing. Closing it exactly needs a count of the store
  for how often a branch was taken out, a new call of `StoreWriter`. The thread had named four orderings one after
  the other; I stopped there.
- Commits no full review saw: `1f1292a9` and `ae5f87a0`. CodeRabbit read both in the threads they answer; its last
  full review ran at 21:02 UTC on 2026-12-30.
- The counter of the index was renamed to what it counts (`filesListed`) instead of counting every entry passed
  over; the reviewer withdrew the request.

## Questions asked

- Deliverable 1: is the whole index stale when a branch it reads is out? Owner: yes.
- Deliverable 1: does a branch whose fault a fetch found stay at its last checked tip, with its readers going on?
  Owner: yes.

## Residue

- A follow-up could give `StoreWriter` a count of how often a branch was taken out, so the directory closes the
  window above exactly.
- `subscribe` from inside a `SaveStep` is not refused and can call the listener under the transport lock; a step or
  provider that calls a writer of another clone is documented as not supported.
- No deterministic test for: the mark set before a branch is deleted, the second sample of `lacksMain()` in a load,
  the own stale mark of an index built while a branch was out, a return whose tip cannot be read, the mark an
  earlier hold set and a later one keeps, the closed subscription, the delayed reader. Each needs a thread stopped
  between two statements or a delete that fails for one reference.
- Runbook: the review of the fix commits by a fresh agent ran only after two rounds of fixes; run earlier, it would
  have saved one push. A reviewer that names one thread ordering per round in the same thread does not converge;
  the runbook has no rule for when to stop.
