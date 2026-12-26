envelope_version=1
sender_type=plan
sender_id=rb-42-release-of-a-crashed-addition
epic=libraries-iteration-2
kind=landing
created=2026-12-26T19:59:54Z

```landing-facts
schema=landing-facts/1
plan_id=rb-42-release-of-a-crashed-addition
epic=libraries-iteration-2
pr=#260
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing PLAN-42: the release of a crashed addition removes what it left and nothing else

Pull request #260, merge commit `23bd5ef4` on `main`, 2026-12-26. 11 files, all in `git-core`, `AGENTS.md` and
`doc/quality-report/git-core-worktrees.adoc`.

## Deliverables

1. **Partial `.git` file: done.** The release removes `<target>/.git.partial` while the `.git` file beside it is the
   empty claim and the file holds the line that names an administration directory the release is about to remove, or a
   start of that line. Tests `partialGitFileIsRemoved`, `cutOffPartialGitFileIsRemoved` (both failed before the fix),
   `partialFileOfAnotherWriterIsKept`, `partialFileBesideASuccessorIsKept`, `undeletablePartialGitFileIsRepeatable`.
2. **One submodule rule: done.** `JGitWorktreeOperations.holdsSubmoduleRepository` serves `worktreeRemove` and the
   release. Test `repositoryInASubmoduleDirectoryIsRefused` (failed before the fix: the release was `OK` and the
   repository deleted), `unreadableIndexFails`, `submoduleWithoutARepositoryIsRemoved`.
3. **Three small points: done.** (a) `secondOfTwoReleasesFindsNoReservation`, failed before the fix with
   `AccessDeniedException`. (b) `unreadableStateFileFailsTheAddition`; the behaviour existed, the test was missing, the
   design cites it. (c) `recordOutsideTheWorkingTreeRemovesNothing` now fails without the guard "target equals root".
4. **Documents: done.** `design.adoc`, `usage.adoc`, Javadoc, `AGENTS.md`, the `*Fixed:*` line of CORE-C-5.

Gate values at the merged head `e26878bd`: `verify -Ppre-commit` green, 5808 tests in eight modules, none skipped,
nothing rewritten; CI green on Java 25 and 27; Sonar 0 open, quality gate `OK`, coverage of new code 96.4 %.

## Hypotheses

- Confirmed: the index of a linked working tree is read without opening its repository. JGit 8.0.0
  `Repository.readDirCache` (`Repository.java:1261`) calls `DirCache.read(File, FS)` (`DirCache.java:189-194`), and a
  missing file is an empty index (`:404-405`).
- Found with it: `DirCacheCheckout.doCheckout` writes the index after the files (`:648`), so an addition that ended
  during its checkout names no submodule. The spec does not name this state; see the decisions.

## Findings

- Review agent before the pull request: 9 findings and three guards no test observed, all handled in `f80156cf`. The
  main ones: the partial file was deleted beside the `.git` file of a later working tree; a second release was `FAILED`
  while the reservation was still there.
- CodeRabbit on `5dd950d2`: 2 findings, both in the review body, no inline thread. My count and the one of
  `review-gate` agree (2). Handled in `e26878bd`:
  - A `.git` entry that is a symbolic link to a missing target did not count as a repository. Fixed for the release
    with and without an index. The same pattern in `modules` let `worktreeRemove` delete a working tree; fixed too
    (`danglingGitLinkIsRefused`, `treeWithADanglingGitLinkIsRefused`, both seen to fail).
  - Nothing records who wrote `.git.partial`. The documents now say that the name with that content is reserved for the
    addition until the release.
- Sonar: 0 open findings in every read.

## Decisions taken without asking

- The partial file and the atomic move stay. A write in place that is cut off could be resolved only by deleting a
  `.git` file that is not empty, which the standing constraint excludes.
- Beyond the spec: a working tree without an index is refused while a directory below its root holds a `.git` entry.
  This deletes less than before.
- Beyond the spec: `worktreeRemove` answers `PATH_REFUSED` for a dangling `.git` link of a submodule (before:
  `WORKTREE_DIRTY`) and for a dangling `modules` (before: removed). It follows from the one rule of deliverable 2.
- A release reads what is left once more on `NoSuchFileException`, and fails when an entry is gone on that reading too.
- The design lists a fourth state left to be removed by hand: the working tree the release refuses.
- **Commit no reviewer saw: `e26878bd`**, the fixes of the two CodeRabbit findings. CodeRabbit is
  `review_complete_after_handling`, and its review of `5dd950d2` is on record.
- `origin/main` was merged for #256 and #259. The moves by #258 and #261 were confined to the ledger and not merged.
- Executor 0.1.2338 behind the lane, 0.1.2339 at the start and 0.1.2344 at the end: last number only, so continued.
- `.plan/marshal.json` of the main checkout held a local change at the start (`decision_confidence_threshold` 90 to 70).
  This run did not touch it; #256 brought the same value to `main`.
- The model changed during the run: claude-fable-5-2 until the fixes of the review agent were written, claude-opus-5-6
  from commit `f80156cf` on.

## Questions asked

None.

## Residue

- A repository in a working tree **with** an index that the index does not hold, such as an ignored one, is still
  deleted with the unfinished tree. Documented as a limit in `usage.adoc`; `worktreeRemove` has the same limit.
- Of two releases at the same time, one can end `FAILED` while the other is still deleting files. Documented; the
  release is repeated.
- Sourcery (optional) did not review: its monthly quota of the account is used up until 2027-01-01.
- `asciidoc validate` reports three new `list_formatting` warnings in `design.adoc`, of a kind the file already holds
  over a hundred of. Left.
- Workflow runs of the merge commit on `main`: Maven Build (51999426064, with the snapshot deployment) and Scorecard
  (51999426049), both green.

For the runbook:

- Four sessions shared one machine and one CodeRabbit account. The order of the builds and of the reviews was agreed by
  message; a native-image build of another session was killed for lack of memory beside a module test run.
- CodeRabbit reviews on its own when a pull request opens or is pushed to while the hour is free, so an agreed order of
  the triggers does not hold by itself.
- Two plans that ran beside each other predicted the same pull request number for a `*Fixed:*` line, and a ledger pull
  request took it. The number was settled by message.
