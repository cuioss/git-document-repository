envelope_version=1
sender_type=plan
sender_id=rb-38-transport-holds-its-claims
epic=libraries-iteration-2
kind=landing
created=2026-12-26T00:27:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-38-transport-holds-its-claims
epic=libraries-iteration-2
pr=#248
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

# PLAN-38: The transport of `git-core` holds what its documents claim

## Deliverables

One pull request: #248, merged through the merge queue as `09794847`. The two workflow runs of the merge commit on
`main` (Maven Build, Scorecard) are green. Worktree and branch are removed.

1. D1 (CORE-A-5, NEW-CORE-A-1): a transport whose URL carries user information, written in the configuration or added
   through `insteadOf`, is `REFUSED_BY_POLICY` before it connects, in `fetch`, `push`, the fetch of a clone and
   `fetchCommit`; the limits of the guide name the authenticator of the JVM. Test: `UrlUserInformationEndToEndTest`.
2. D2 (CORE-A-7): every HTTPS connection verifies the certificate whatever `http.sslVerify` says, and the provider is
   never asked to trust one (`JGitRepositoryOperations.CallCredentials`, the session of the connection factory). Test:
   `CertificateCheckEndToEndTest`.
3. D3 (CORE-A-3, CORE-A-4, CORE-A-9): `init`, `cloneIfMissing`, `initCache`, `fetchCommit` and `readFile` end `FAILED`
   for a configuration JGit cannot use; `readFile` checks its path before it opens the repository; no Git variable of
   the environment that names a directory is read. Tests: `GitConfigurationFailuresTest`,
   `GitEnvironmentVariablesTest`.
4. D4 (CORE-A-2, CORE-A-10): the pin is the sign of a complete fetch, a commit without it is fetched again; the
   documents say that the history comes along and the volume is not bounded. No depth-1 fetch. Test:
   `IncompleteCacheTest`.
5. D5 (CORE-A-1, CORE-A-8): a `remoteRef` that is no valid reference name below `refs/` is refused before the
   transport; the three JGit texts are in `LOST_RACE_MESSAGES`. Tests: `PushRemoteRefTest`, `LostRaceOverHttpsTest`.
6. D6: requirements (`git-core.adoc`, `general.adoc`), design (five new sections), guide, extension document,
   `AGENTS.md`, Javadoc, and a `*Fixed:* #248` line for each of the ten findings.

Every "Done when" is met. Sonar at the merged head `d8a9e9a3`: 0 open, quality gate OK, coverage of new code 91.1 %.
`verify -Ppre-commit` was green without a rewrite at `e151f8bd` and at `d8a9e9a3`; its first run rewrote license
headers, import order and indentation in eleven test files of the change (`82969a3a`).

## Hypotheses

- "The environment can be left out without losing a setting the operations need": confirmed. JGit 8.0.0
  `BaseRepositoryBuilder.readEnvironment` (`BaseRepositoryBuilder.java:512-561`) reads seven variables, each a
  directory or a file; `GIT_DEFAULT_REF_FORMAT` is read by `FileRepository` itself (`:232`).
- "JGit checks the graph of a wanted commit whose object it holds": confirmed. `FetchProcess.java:199` calls
  `askForIsComplete` (`:441-463`), an `ObjectWalk` with `checkConnectivity`; it downloads only on a
  `MissingObjectException`. Seen in `IncompleteCacheTest`.
- A URL user and password are sent before the provider is asked: confirmed, `TransportHttp.connect` starts with
  `authFromUri` (`TransportHttp.java:441`, `:612-643`), and by the run of `UrlUserInformationEndToEndTest` before the
  fix.

## Findings

- The self-review found that the new fetch of an unpinned cached commit let an `ArrayIndexOutOfBoundsException` of
  JGit's completeness walk leave `fetchCommit` when an ancestor in the cache is malformed. The walk now runs as a read
  of `RepositoryReader`; `JGitCacheRepositoryTest.malformedParentOfCachedCommit` failed before.
- `init`, `cloneIfMissing` and `initCache` never read `http.postBuffer`, so the out-of-range number is tested where an
  operation reads it (`fetchCommit`).
- A JGit remote that denies non-fast-forward updates answers a reference created after the advertisement as a
  non-fast-forward, not as `already exists`; that push stays `REJECTED`. The design says so.
- The spec was read from the ledger worktree (`spec_source: ledger_worktree`); the path given in the call does not
  exist in the main checkout.
- `executor-skew` answered `skew`: executor 0.1.2319, lane 0.1.2327 at the start and 0.1.2329 at the end, a distance
  in the last number of at most 10, so the run continued.

## Decisions taken without asking

- The commits carry the attribution lines of the session, not the trailer `resolve` names.
- One detail for user information in a transport URL (`<url>: user information in the URL of the transport`), also
  for `fetchCommit`, which had two wordings. No log record for that refusal.
- The provider of the caller is wrapped: a request with a yes/no item never reaches it, so JGit writes no
  `sslVerify=false` into a configuration.
- A pinned commit is answered without rewriting its pin.
- The conversion of an `UncheckedIOException` of the directory listing has no test: no input of a real file system
  reaches it. The pull request body and the `*Fixed:*` line of CORE-A-3 say so.
- CodeRabbit asked for a null check on a non-null test field; answered with the reason (`java:S2583`), accepted by it.
- No full CodeRabbit review saw `d8a9e9a3` (one Javadoc sentence, setup and cleanup of one test); it verified that
  commit in the thread. `resolve` marks the reviewer `review_complete_after_handling`.
- Sourcery did not review: its monthly allowance of lines is used up (optional reviewer).

## Questions asked

- CORE-A-7, the certificate check: "Ignore it in code".
- CORE-A-8, the three texts of a JGit remote: "Add to LOST_RACE_MESSAGES".

## Residue

- `doc/quality-report/README.adoc` is untouched, as the spec asks: its rows of CORE-A-7 and CORE-A-8 still describe
  the open state and are for a later plan.
- NEW-CORE-A-1 is answered by a document only: an authenticator of the JVM that answers for a server still answers
  before the credentials of the call.
- CORE-A-10: the fetch is not shallow and bounds no volume.
- A pin written onto an incomplete commit by something other than the current `fetchCommit` is taken as complete; the
  design names it.
- `review-gate` counted 0 findings in the review body; it held two (an architecture finding and an additional
  comment), both answered and withdrawn by the reviewer.
- The next free number for the `*Fixed:*` lines was taken by another pull request (#247, the ledger) before this one
  was opened; the lines were corrected in the push after `ci pr create`.
