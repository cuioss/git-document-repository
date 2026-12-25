envelope_version=1
sender_type=plan
sender_id=rb-36-working-tree-commit-failure-paths
epic=libraries-iteration-2
kind=landing
created=2026-12-25T21:33:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-36-working-tree-commit-failure-paths
epic=libraries-iteration-2
pr=#243
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2319
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing: PLAN-36, a failed or stale state loses no file in a commit of a working tree

Pull request #243, merged through the merge queue as `e939632e`. Worktree removed, branch pruned locally and on the
remote, `main` pulled. Executor and lane: 0.1.2317 / 0.1.2319 at the start, 0.1.2319 / 0.1.2322 at the end (skew in
the last number only).

## Deliverables

1. **D1, a failed staging leaves the index as it was** (done). `stageEveryChange` of `JGitWorktreeOperations` holds
   both staging calls, the unstaging of linked roots and the put-back in one `try`; every failure `commit` answers as
   a result writes the index back (`restoreAfter`). Tests through `commit` (`RepositoryStatesTest`, `SparseCheckout`):
   `secondStagingFailureRestoresTheIndex`, `firstStagingFailureRestoresTheIndex`, `putBackFailureRestoresTheIndex`,
   `lockedIndexIsNotWrittenBack`. The first three failed before the fix.
2. **D2, a stale registration hides no change** (done). Only a registered root that holds its `.git` entry is kept
   apart (`linkedRoots`, `holdsGitEntry`), of nested roots only the outer one (`outermost`). Tests (`RegisteredRoots`):
   `staleRegistrationHidesNoChange`, `nestedRootsEndInAResult`, `rootRemovedDuringTheStagingIsLeftOut`; each failed
   before its fix.
3. **D3, documents** (done). `git-core/doc/design.adoc` (GDR-CORE-13 and the paragraph of GDR-CORE-12),
   `git-core/doc/usage.adoc` (limits), `doc/requirements/git-core.adoc`, Javadoc, `AGENTS.md`, and the `*Fixed:*` line
   of CORE-C-1 in `doc/quality-report/git-core-worktrees.adoc`, which names #234 and #243 and says what is left.

"Done when": CI green on Java 25 and 27 at the merged head `0854d9dd`; `verify -Ppre-commit` green at `26df2ab6`
with 5499 tests and no rewritten file; Sonar 0 open (issues and hotspots, confirmed) at `0854d9dd`, quality gate OK,
new coverage 96.2 %.

## Hypotheses

- **H1 confirmed** (JGit 8.0.0.202612020050-r, sources): `AddCommand.java:194-199` sets `all` for a pattern without
  `update`, `:259-265` leaves out an entry without a working-tree file, so the first `git.add()` already drops the
  entries marked `skip-worktree` and writes the index. The second call (`setUpdate(true)`) stages nothing more unless
  the tree changes in between.
- **H2 confirmed**: `DirCacheBuilder.java:196-219, 222-243, 245-249` throws `IllegalStateException` for an entry added
  twice, which two nested registered roots caused.

## Findings

- Self-review (one fresh agent, code-reviewer persona): no blocking defect; F1, F2, F4, F6, F7, F8 fixed in `e3663051`.
- CodeRabbit, review body of `b1db9061`, 3 findings, all fixed in `6d8fa736`: a linked root removed between staging
  and unstaging kept its gitlink in the commit (roots are now read before and after the staging, the union is
  unstaged); a stale design paragraph; a refused capability ends `REFUSED_BY_POLICY`, not `FAILED`. The review gate
  parsed 0 of the 3; the count above is mine, the record is the comment on the pull request.
- CodeRabbit, one inline thread on `26df2ab6` (two timing gaps of the two reads): first part answered and withdrawn by
  the reviewer, second part documented as a limit in `0854d9dd`; thread resolved, the reviewer verified the commit.
- Sourcery did not review: its monthly allowance was used up (optional reviewer).

## Decisions taken without asking

- The redundant second `git.add()` is kept: the spec fixes two defects only and its "Done when" needs a test of that
  call failing. The documents say what the call does.
- The race "linked working tree added and removed between the two reads" is not fixed but stated as a limit of
  exclusive use: no test can drive it through `commit`, and filtering gitlinks at registered paths does not close it.
- `0854d9dd` (two `.adoc` files) was merged without a local run of the quality gate on it; the gate ran on its parent
  `26df2ab6`, and CI ran on `0854d9dd`.
- Commits no reviewer reviewed as a whole: `0854d9dd` (CodeRabbit verified it in the thread, no formal review). The
  merge was on `review_complete_after_handling`.
- CodeRabbit's offer of a separate GitHub issue for the follow-up was not taken up; the follow-up is in this landing.

## Questions asked

None.

## Residue

- Follow-up: a linked working tree added and removed again during a commit of every change is committed as a gitlink
  (pre-existing; now a documented limit).
- Follow-up from the self-review, not changed: F3 (an unrelated repository created at a stale registered path is kept
  apart like a linked root; no file lost), F9 (a failure of `CommitCommand` after a successful staging leaves the index
  staged; outside the defect), F10 (`java:S1192` candidates in `RepositoryStatesTest`; Sonar lists none), F5 (naming).
- The predicted pull request number (#242) was taken by another pull request; corrected to #243 in `b1db9061`.
- The first Sonar read was `undecidable` (`head_revision_unavailable`) while the local branch was one commit ahead of
  the remote.
- `wait-for-queue-settle` answered `settle: merged` with `pr_state: open` and no merge commit; `ci pr view` showed the
  merge a moment later.
- The skills and personas of the deliverables were loaded after the first code was written.
- Build slots were agreed by message with two other sessions; queue waits of 5 to 22 minutes per build.
