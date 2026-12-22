envelope_version=1
sender_type=plan
sender_id=rb-25-git-core-client-gaps
epic=libraries-iteration-2
kind=landing
created=2026-12-22T14:43:50Z

```landing-facts
schema=landing-facts/1
plan_id=rb-25-git-core-client-gaps
epic=libraries-iteration-2
pr=#199
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing: PLAN-25, `git-core` gaps requested by the client `pm-mcp-core`

Merged 2026-12-22 through the merge queue as `da05a2b5`
(https://github.com/cuioss/git-document-repository/pull/199). Head of the branch at the enqueue: `5910814d`. Worktree
removed, branch `feature/25-git-core-client-gaps` pruned locally and on the remote, `main` pulled.

## Deliverables

All seven met as written, in the one pull request #199.

1. Merge base: `RepositoryReader.mergeBase` (outcome `NO_COMMON_ANCESTOR`) and the static `mergeBases`, which replaces
   the four merge-base walks of `InCoreMerger`, `BranchHold`, `SaveTrees` and `CloneReader`.
2. Blame: `RepositoryReader.blame` with `BlameLine` and `LineRange` (`BINARY_FILE`, `RANGE_REFUSED`).
3. Status: `WorktreeStatus` with `conflicting` and, on request, `ignored`; GDR-CORE-14 restated for five sets.
4. Commit of listed paths: `GitCommitInput.paths`, the package-private `ListedPaths`.
5. Tree listing: `FileKind` with `SYMLINK` and `GITLINK`, `snapshot` with a path prefix, `isRepositoryPath`.
6. `readFile` of any git directory (`PATH_NOT_FOUND`), the outcomes, the documents (GDR-CORE-17 to 22).
7. Credential on the fetch of one pinned commit: `GitFetchCommitInput.credentials`.

Evidence at the head `5910814d`: `verify -Ppre-commit` green and rewriting nothing, `verify` green with 4514 tests
(`main` at `fcc5d737` merged in, which brought the module `git-messaging`); CI green on Java 25 and 27; Sonar read of
that revision 0 open issues and 0 hotspots, quality gate `OK`, coverage of new code 94.9 %; `review-gate`
`merge_allowed: true`.

## Hypotheses

- H1, a switch over `GitOutcome` without a default in another module breaks with new constants: refuted
  (`StoreResult.java:112`, `SaveAttempt.java:219`, `TransitionOutcomes.java:252` switch over sealed types).
- H2: confirmed that JGit 8.0.0 `BlameGenerator` follows renames by default; refuted that `RevFilter.MERGE_BASE`
  returns several bases in a stable order (it depends on the order of the start commits), so `mergeBases` sorts.
- A lead of the client, "JGit's add cannot stage a link that replaced a tracked directory": refuted, JGit 8.0.0
  `AddCommand` stages it (`linkReplacesTrackedDirectory`); the library has no staging step of its own.

## Findings

- The executor was one version behind the lane at the start (0.1.2310 against 0.1.2311) and the gate said `skew`. The
  run continued on the user's word ("ignore executor skew and continue"). At the end it reads 0.1.2311 against
  0.1.2312, again `skew`.
- Sonar listed 18 findings on the first analysis although the local builds were clean: 15 of `java:S5778` (a lambda
  of `assertThrows` with two calls that can throw, in null-argument tests), 2 of `java:S3776`, 1 of `java:S1141`. All
  fixed, none dismissed.
- A test of this pull request failed once on the CI build with Java 27 and never locally:
  `CredentialEndToEndTest.redirectDoesNotCarryCredentials` iterated the records of the test log handler while threads
  of the mock server still logged (`ConcurrentModificationException`). Fixed by reading a copy.
- `main` moved twice in paths outside the ledger while the pull request was open (#198 parent POM, #197
  `git-messaging`); each time it was merged in and gates 1 and 3 to 5 ran again.
- CodeRabbit was rate limited when the pull request opened (34, then 45 minutes). One trigger after the stated wait
  started the review; try 1 of 3.
- Sourcery declined the pull request for its size (4,398 changed lines over its limit of 2,500). It is no required
  reviewer; the pull request stayed below the 100 files CodeRabbit accepts and was not split.
- An unmeasured build command (`verify -Pcoverage`) ended as `timeout` at the 300 s default and passed with an
  explicit `--timeout 1800`.
- The JDK logger `sun.net.www.protocol.http.HttpURLConnection` writes the `Authorization` header once an application
  enables it at `FINE`. Documented as a limit of every transport operation with credentials.

## Decisions taken without asking

Asked and answered through the question tool on 2026-12-22 (so not in this list): the merge-base read on
`RepositoryReader`, `GitCommitInput.paths`, `readFile` for any git directory, GDR-CORE-14 reworded in place.

- Request 1: the static `mergeBases` beside `mergeBase`; the order newest commit time, then lowest id.
- Request 2: the shape of `BlameLine` and `LineRange`; a file above 16 MiB is `REFUSED_BY_POLICY`; an invalid
  `diff.renames` and unreadable attributes are `FAILED`.
- Request 3: `conflicting` and `ignored` share no path with another set; `WorktreeStatus.all()`.
- Request 4: a detail names the place in the list, never the path; refusals beyond the request (a path below a file
  of the index or of `HEAD`; below a tracked directory the working tree holds as a file or link; every listed path
  while a head of a merge, cherry-pick or revert is held); a backslash is refused; the index is restored when nothing
  differs, for the empty list too.
- Request 5: the kinds and the prefix rule; `StoreIndex`, `OutputCheck` and `KindConfiguration` filter
  `kind().isFile()`.
- Request 6: `PATH_NOT_FOUND` only for "the commit holds no file at the path"; `ReadFileInput.cache` keeps its name.
- Request 7: a redirect to another host is refused instead of followed without the credential; `https` only.
- Beyond a deliverable, same pattern: `FetchInput` and `PushInput` and the four builders render no credentials in
  `toString`.
- From the review before the pull request (an independent agent): the index-restore race is documented as a duty of
  the caller and not changed.
- From CodeRabbit's review: five findings fixed in `3b58dc1b`. One of them changes behaviour beyond what was asked:
  the two sets of JGit repository states are replaced by reading the heads (`readMergeHeads`, `readCherryPickHead`,
  `readRevertHead`), so listed paths are now also refused in a state in which JGit would leave the head, and a head
  file without an object id ends `FAILED`. One body finding is answered and not changed: `readFile` answering
  `PATH_NOT_FOUND` where it answered `NOT_FOUND` is the request itself, no main source of the repository calls
  `readFile`, and `git-core` has no release.
- Merged on CodeRabbit's review of `16272247` (`review_complete_after_handling`). **Commits no reviewer reviewed:**
  `3b58dc1b` (the fixes of that review; CodeRabbit confirmed two of them in their threads) and `5910814d` (the merge of
  `main` at `fcc5d737`).

## Questions asked

Four, all through the question tool on 2026-12-22 and all answered with the recommended option: where the merge-base
read lives, how `commit` takes the paths, whether `readFile` serves any git directory, and whether GDR-CORE-14 is
reworded in place. No question about merging.

## Residue

- `review-gate` reported `review_body_findings_total: 0`; the review body held two findings (own count 2, both
  handled in comments on the pull request). The gate parsed none, so no `--disposition` could attach.
- In a reply on the pull request I stated from memory that native git refuses a partial commit for all three heads.
  A run with git 2.56.1 showed it refuses for `MERGE_HEAD` and `CHERRY_PICK_HEAD` and commits with `REVERT_HEAD`; a
  second comment corrects the reply. The library's rule and its documents never claimed it.
- The tests of `git-timestamp` (`TimestampConfigurationTest`, `Rfc3161ObtainTest`, `TimestampSecretsTest`) iterate
  `TestLoggerFactory.getTestHandler().getRecords()` without a copy, the pattern that failed once in this pull request.
  Left for a follow-up: the module is outside the footprint of this spec.
- Branches no input reaches: `ListedPaths.write` when `DirCacheBuilder.commit()` returns `false`; the lexical
  outside-root check of `ListedPaths.reason`; `RepositoryReader.blame` for a `null` `BlameResult`.
- The bound of `blame` covers the file at the revision; JGit loads earlier versions whole.
- GDR-CORE-13 keeps its text ("must stage every change"); GDR-CORE-20 states the commit of listed paths beside it.
- For the runbook: Sonar's `java:S5778` on `assertThrows` lambdas and the complexity rules are not predicted by a
  local build; a first Sonar read right after the first green CI run, before waiting for the reviewer, saved a round.
