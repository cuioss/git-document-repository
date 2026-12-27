envelope_version=1
sender_type=plan
sender_id=rb-50-malformed-trees-and-merge-base
epic=libraries-iteration-2
kind=landing
created=2026-12-27T21:15:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-50-malformed-trees-and-merge-base
epic=libraries-iteration-2
pr=#278
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

# Landing: PLAN-50 malformed trees and merge base

Pull request #278, merge commit `75d29dbb`, final head `6f99023c`. Executor, lane and plugin version 0.1.2351.

## Deliverables

1. **CORE-B-1, done.** `RepositoryReader.readIndex` maps the `IllegalStateException` of `DirCache.read` to `FAILED` naming its class. `InCoreWriter.write` uses it, and through it `compareAndSwap`. Same pattern found by a test and fixed: `worktreeAdd` threw the same exception from its checkout; it now reads the tree of its start commit through `readIndex` first. The other `DirCacheBuilder` and `DirCacheEditor` uses of `git-core` main sources work on index entries, not on a fetched tree; `InCoreMerger.attempt` mapped it already. `MalformedObjects` has `twoFilesOfOneNameTree` and `fileAndDirectoryOfOneNameTree`.
2. **CORE-B-4, done.** `RepositoryReader.mergeBases` drops a base that is merged into another one; a single base costs no further read.
3. **Deadline of a fetch, done by the owner's answer "smart only".** A fetch, a clone and `fetchCommit` over HTTP are `REFUSED_BY_POLICY` when the reply to the `GET` of the references is not the smart advertisement, before an object is asked for. m2: the Javadoc of `TRANSFER_DEADLINE_SECONDS` names the connection factory its bound holds for. m3: tested, the deadline did not end a `CONNECT` exchange that never completes (20 s against a deadline of 500 ms); fixed by a disconnect of a proxied connection whose tunnel is not made, with one limit stated (Residue).
4. **Documents, done.** GDR-CORE-4, 7 and 17, the design of `git-core` with a new section _Only the Smart HTTP Protocol_, its usage guide with the advice of `receive.fsckObjects`, Javadoc, `AGENTS.md`, the `*Fixed:*` lines of CORE-B-1 and CORE-B-4, and the fixture tables of `git-testing/doc` (inside `git-testing`, not named in the expected surface).

## Hypotheses

- A walking fetch the deadline ends writes references on missing objects: confirmed by reading JGit 8.0.0, `TransportHttp.java:363-372` (fallback to `WalkFetchConnection`), `WalkFetchConnection.java:204` (the loop leaves on a cancel without an exception), `FetchProcess.java:200` and `:280` (references written after `fetchObjects`). Not run: the operations refuse such a server first. That the walk happens was seen: before the fix the test server was asked for `/HEAD` and three loose objects.
- `RevWalk.isMergedInto` is right for commit times out of order: confirmed by reading (`RevWalk.java:453-476`, `MergeBaseGenerator.carryOntoOne`) and by a run, the assertion in `RepositoryReaderMergeBaseTest#ancestorWithLaterCommitTime`, on Java 25 locally and on 25 and 27 in CI.

## Findings

- Gate 2 found a bypass of the first version of the smart-only rule: it went by the URL, and a redirect of the server to a path that holds `service=git-receive-pack` skipped it. A test showed it (result `OK`, objects walked). The rule now goes by the kind of transfer.
- The first Sonar analysis listed `java:S3776` in `worktreeAdd` (complexity 16), fixed in two steps; the first extraction left it at 16.
- The build server reported one quality gate build as `killed` although its Maven log ends in `BUILD SUCCESS` with 6096 tests and no rewrite. It was not retried for that head; the gate ran again, green, on the final head.

## Decisions taken without asking

- The proxy limit is stated, not mapped (see Residue).
- Two review findings were answered and not followed, both accepted by the reviewer: a check of raw names in a tree (a file beside an empty directory of its name raises no exception and is written as one name), and a merge-base comparison that reads no history below the bases.
- `readIndex` is a public member of `RepositoryReader`, so that the mapping exists once for the writer and the working trees.
- Commits no reviewer saw: `5f61cf44` (documents and the first extraction, answered in the threads) and `6f99023c` (the second extraction). CodeRabbit's review of `27b1812f` is on record.
- The session's attribution lines were used on commits, not the trailer of `resolve`.

## Questions asked

- Deliverable 3, the owner's question of the spec: answered "Smart only".

## Residue

- **Open decision for the owner.** `HttpURLConnection.disconnect()` clears the client of a connection without its lock. A deadline that passes between two steps of the `CONNECT` exchange with an HTTP proxy can end the transfer with a `NullPointerException` of the JDK instead of `UNREACHABLE`, which ends a fetch schedule of `git-store`. Containing it means a `catch (NullPointerException)` around a transfer after an ended deadline, which Sonar's `java:S1696` reports. The limit is in the usage guide, the design and the Javadoc.
- A SOCKS proxy is not covered by the deadline beyond its connect timeout; stated in the design.
- A tree with a name held twice that JGit's index can hold (a file beside an empty directory, two directories of one name) is written without a failure, each name once. A check of raw names would be a new requirement.
- `withoutAncestors` makes up to two walks per pair of bases; one walk per pair would do.
- Runbook: `build_server wait` returned `job_status: running` at once several times, and one job was `killed` after Maven had finished; the Maven log under `.plan/local/plans/NO_PLAN/build-results/` of the main checkout held the result.
