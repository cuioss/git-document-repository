envelope_version=1
sender_type=plan
sender_id=rb-40-working-trees-hold-their-claims
epic=libraries-iteration-2
kind=landing
created=2026-12-26T15:35:32Z

```landing-facts
schema=landing-facts/1
plan_id=rb-40-working-trees-hold-their-claims
epic=libraries-iteration-2
pr=#255
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

# Landing: PLAN-40, the working trees of `git-core` hold what their documents claim

Pull request #255, merged through the merge queue on 2026-12-26 as `5e1fbbf2`. Final head `7a57928a`. Executor
0.1.2338, lane 0.1.2339 (`executor-skew`: last number only, distance 1).

## Deliverables

All six are met; one pull request, #255, 26 files, none below `git-store/`, `git-forms/`, `git-directory/`,
`git-timestamp/`, `git-messaging/` or `git-messaging-inbox/`, `RepositoryReader.java` unchanged.

1. **D1 (CORE-C-4, CORE-C-18).** A commit of every change whose staged index holds a submodule entry with the null id
   is `PATH_REFUSED` (`a directory with a .git entry holds no commit`), the index written back. A listed path below a
   directory with a `.git` entry is `PATH_REFUSED` before anything is staged (`paths[n]: below a directory with a .git
   entry`). Tests: `CommitGitEntriesTest`.
2. **D2 (CORE-C-7).** A commit of every change concludes a merge resolved to the content of `HEAD` with the parents of
   the merge; listed paths during a merge stay `CONFLICT`. Tests: `CommitConcludesMergeTest`.
3. **D3 (CORE-C-5, CORE-C-12).** An addition records its claim in the reservation; `releaseBranchReservation` removes
   what the addition left (package-private `AbandonedAddition`). `worktreeAdd` reads `rebase-merge/head-name`,
   `rebase-apply/head-name` and `BISECT_START` of every working tree. Tests: `CrashedAdditionTest`,
   `LinkedWorktreesTest`.
4. **D4 (CORE-C-6, CORE-C-9).** `prunable` from the attributes of the `.git` file; a removal refuses a working tree
   that holds the repository of a submodule. Tests: `RemovalGuardsTest`.
5. **D5 (CORE-C-23).** The isolating reader of `git-testing` answers no XDG configuration directory. Test:
   `HermeticGitConfigurationTest.shouldKeepHostIgnoreFileOut`.
6. **D6.** Requirements, design, usage, Javadoc, `AGENTS.md`, the eight `*Fixed:* #255` lines and the three
   ride-along corrections.

Evidence at the final head `7a57928a`: `verify -Ppre-commit` green, 5753 tests in eight modules, none failed or
skipped, no file rewritten; CI checks green on Java 25 and 27; Sonar `0` open (issues and hotspots), quality gate
`OK`, new coverage 95.2 %; `review-gate`: `merge_allowed: true`, 0 unresolved threads. Every test a "Done when" names
was seen failing before its fix.

## Hypotheses

- JGit 8.0.0 handles a `null` XDG configuration directory: **confirmed**,
  `treewalk/WorkingTreeIterator.java:1354-1362` (`if (cfg != null)`), called from `RootIgnoreNode.load`
  (`:1302-1316`) only when `core.excludesFile` is unset; `SystemReader.getXdgConfigDirectory` documents `null`
  (`util/SystemReader.java:467-494`).
- `CommitCommand` of JGit 8.0.0 with `setAllowEmpty(true)` concludes a merge whose tree equals `HEAD` with both
  parents: **confirmed** by source (`api/CommitCommand.java:319-329`, `:609-619`, `:218`, `:366-372`) and by
  `CommitConcludesMergeTest.mergeResolvedToOurSideIsConcluded`.
- Corrected premises: JGit 8.0.0 `RebaseCommand.getHeadName` writes the commit id for a rebase that started without a
  branch, git 2.56.1 writes `detached HEAD`; the code reads both. An addition claims its target before it reserves
  the branch, so a process that ends between the two leaves a claim no record names (documented as left).

## Findings

- The local review of gate 2 (one agent, 12 points) found one major point of wording and one missing guard (a stale
  record against the working tree of another addition); a point it raised about a submodule directory without `.git`
  was refuted by a run.
- CodeRabbit reviewed twice (5521ca9a, e375174a). Review 1: five threads and three body findings. It found defects in
  the recovery the local review had missed: a retried release could delete a working tree added at the same path
  since; `Files::isDirectory` read an entry that cannot be inspected as absent; a target with a line break broke the
  record; a main working tree with a separate git directory was not found; a failed deletion lost what the next
  release finds the directory by. All fixed in `9a0af5c0`, each with a test that failed before. Review 2: three
  threads and three body findings, fixed in `83a4aab4` and `7a57928a`: a release refuses a working tree that holds
  the repository of a submodule (`PATH_REFUSED`), checks every administration directory before it removes anything,
  and a bisect holds a branch named like a commit id.
- `review-gate` parsed 6 body findings, the same as my own count (review 1: major-1, additional-1, additional-2;
  review 2: major-2, trivial-1, outside-diff-1).
- Sourcery (optional) reviewed nothing: its monthly quota was used up.
- Sonar listed no finding at any head (5521ca9a, 537a591e, 83a4aab4, 7a57928a).

## Decisions taken without asking

- D1: the null-id check runs after the staging of every change, with the index restored on refusal; a listed path the
  index holds below a `.git` directory is refused too.
- D2: an unchanged tree is allowed only in the states where JGit takes the merge heads as parents
  (`MERGING_RESOLVED`, `REBASING_MERGE` and `REBASING_INTERACTIVE` with merge heads).
- D3: the record of a claim holds `created|supplied`, the root of the main working tree and the target, with a
  backslash doubled and a line break escaped; the release removes the files of the target only when its `.git` file
  names the administration directory of the released addition; the administration directory is deleted in the order
  other entries, `gitdir`, `locked`.
- D4: beside `modules` in the administration directory, a removal also refuses an index submodule whose directory
  holds a `.git` entry (same finding CORE-C-9).
- New outcome of `releaseBranchReservation`: `PATH_REFUSED` for a working tree that holds the repository of a
  submodule (review 2). The requirement GDR-CORE-15 gained that rule and the sentence that a claim and a registration
  that name no branch count as left by the released addition.
- Declined review findings, each answered on the pull request: the copy of JGit's merge-state selector (no accessor in
  JGit 8.0.0; tests run JGit's `CommitCommand`), raised twice; the inventory of isolated test classes in
  `git-testing/doc/design.adoc` (low finding CORE-C-25, outside the eight findings); the release of one branch
  removing the claim and the registration without `HEAD` of a later addition at the same path (nothing in them names
  a branch; the two ways to tell them apart each break a likelier case; documented).
- `BISECT_START` is read as it stands: an addition of a branch of exactly that name is refused, also when the value
  is the commit id of a bisect that started without a branch.
- Outside the expected surface: the Javadoc of `GitOutcome.PATH_REFUSED`; the README bullet of the quality report
  also marks CORE-C-3 as fixed in #234.
- Commits no reviewer reviewed as a whole: `83a4aab4` and `7a57928a` (CodeRabbit verified them in the threads it had
  opened and resolved those; `resolve` marks it `review_complete_after_handling`).
- I triggered CodeRabbit once for the second review (14:14Z), which took the account's review of that hour from
  another session's pull request (#256).

## Questions asked

- 2026-12-26: may the release delete the directory the addition claimed? Answer: delete what the rollback would (the
  empty `.git` file; the directory only when the addition created it and it is then empty).
- 2026-12-26: the main checkout held an uncommitted `.plan/marshal.json`. Answer: leave it, continue. It was not
  touched; the final pull did not conflict with it.

## Residue

- Left to be removed by hand, and said in the documents (design GDR-CORE-15, usage limits): what an addition at a
  commit leaves (no reservation); the empty `.git` file of a process that ended between the claim and the record;
  the directory of a process that ended inside the rollback of a failed addition; an administration directory
  without `gitdir`, as after a release whose deletion failed after that file. A repository someone put as plain
  files into an unfinished working tree is removed with it.
- A cherry-pick or a revert resolved to the content of `HEAD` stays `NOTHING_TO_COMMIT`: the library has no operation
  that ends it.
- The low findings of the report stay open, CORE-C-25 among them (the list of isolated test classes in
  `git-testing/doc/design.adoc` is out of date; this plan added its own four classes).
- Runbook: the local review of gate 2 was asked for the "Done when" and the Sonar rules and found none of the five
  recovery defects the required reviewer found; for a change that adds recovery code, asking it for a repeated call,
  a successor at the same place and an entry that cannot be inspected would have saved one review round. Five
  sessions shared the machine and the review allowance of one account: waiting for the build slot and for reviews
  took more time than the builds.
