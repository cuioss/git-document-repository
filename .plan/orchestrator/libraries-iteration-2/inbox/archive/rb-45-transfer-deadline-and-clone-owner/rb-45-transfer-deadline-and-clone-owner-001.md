envelope_version=1
sender_type=plan
sender_id=rb-45-transfer-deadline-and-clone-owner
epic=libraries-iteration-2
kind=landing
created=2026-12-27T12:21:26Z

```landing-facts
schema=landing-facts/1
plan_id=rb-45-transfer-deadline-and-clone-owner
epic=libraries-iteration-2
pr=#272
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2338
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing: PLAN-45 transfer deadline and clone owner

## Deliverables

Pull request #272, merge commit `9e72367a`, merged 2026-12-27 through the merge queue. No source or test outside
`git-core` changed.

1. **SEC-A-1, one deadline for a whole transfer: done.** `fetch`, `push` and `fetchCommit` end after 10 minutes, the
   fetch of a clone after 60, beside the 60 seconds per read. An ended transfer is `UNREACHABLE` naming the remote and
   the deadline, logged once as `GIT_CORE-107`; a clone leaves no partial clone, `fetchCommit` no pin. Package-private
   `TransferDeadline`; tests `TransferDeadlineEndToEndTest` (5) and `TransferDeadlineTest` (5).
2. **SEC-A-2, a directory of another account: done.** `cloneIfMissing`, `initCache` and `fetchCommit` refuse an
   existing directory of another account, or one its group or others may write to, as `REFUSED_BY_POLICY` before
   anything in it is read; `new JGitRepositoryOperations(policy, ForeignDirectories.ALLOWED)` allows it. Package-private
   `OwnDirectory` with the seam `Owners`; `ForeignDirectoryTest`.
3. **Documents: done.** GDR-CORE-3, -7 and -8 with design sections (`#transfer-deadline`, `#foreign-directory`), the
   Javadoc of `RepositoryOperations` and `JGitRepositoryOperations`, usage and extending guide of `git-core`,
   `LogMessages.adoc`, `git-store/doc/usage.adoc`, `AGENTS.md`, the `*Fixed:*` lines of SEC-A-1 and SEC-A-2 and the two
   answered questions of the quality report.

Every "Done when" is met as written: `verify` green on Java 25 and 27 at the head `4d143ef7`; `verify -Ppre-commit`
green there without a rewrite (an earlier run rewrote import order and indentation in three files of the change, commit
`2ff879a4`); Sonar read at the head `0` open, quality gate OK, new coverage 81.9 %.

## Hypotheses

- **H1, the connection factory can end a transfer between two reads: half true.** It ends a transfer whose reads
  return. It reaches neither a blocked write (a write has no timeout) nor one call of the JDK that reads until the
  header lines are complete, which a server sends octet by octet. Both need the sockets closed from another thread.
  And `HttpURLConnection.disconnect()` does not end a blocked TLS write on JDK 25.0.3: `SSLSocketImpl.closeNotify`
  waits for the lock the writer holds (thread dump of the hanging test). The transfer therefore closes the TCP socket
  below the TLS socket, through a socket factory around the connection's own (`HttpsClient.java:314-327`, `:356`;
  `KeepAliveCache.java:384`).
- **H2, a push that ends `UNREACHABLE` may have been published: confirmed.** `git-store` already treats it so
  (`SaveAttempt.java:414`, `:458-467`).
- **H3, owner and permissions through `java.nio.file.attribute`: confirmed.** `Files.getOwner` and
  `PosixFileAttributeView`; without POSIX permissions only the owner is compared.

## Findings

- JGit 8.0.0 `WalkFetchConnection.doFetch:204` leaves its loop on a cancellation without an exception, so a fetch
  that returned normally after a cancellation is still reported `UNREACHABLE`.
- The JDK sends a `GET` again on a new connection when the first one failed (`HttpClient.parseHTTP`); a transfer the
  deadline ended is therefore given no new socket.
- `HttpURLConnection.getResponseCode()` answers with the status line it had read when its connection was closed, so
  the reply code is refused after the deadline.
- Each transfer opens its HTTPS connections anew: the JDK reuses an idle connection only for the same socket factory.

## Decisions taken without asking

- The deadline also ends a blocked write and a slow reply head, beyond "between two reads" of the spec.
- `initCache` checks an existing empty directory too and creates a missing cache directory for its owner alone, with
  the permissions as an attribute of the creation (review finding, major).
- The owner check runs before the directory is told to be a repository, and before the listing when it cannot be read.
- A group that may write counts as "others". An account the file system finds no principal for is refused.
- `open`, `fetch`, `push`, `log` and `readFile` are not given the owner check: the spec names three operations.
- No log line for a refused directory: the result carries the path.
- A `fetch` the deadline ended may have written some references and reports none; the contract says so instead of
  reporting `OK` (review-body finding, answered by the documents; the reviewer agreed).
- The review of CodeRabbit is of `2ff879a4`, complete after handling. No reviewer saw `4e955e9c` (pull request number
  in the quality report), `15a3ac8d` (the fixes of that review), `61b00c40` (merge of `main`, #271) and `4d143ef7`
  (Sonar `java:S3776`, a method extracted).
- Executor 0.1.2338, lane 0.1.2345 at the start and 0.1.2347 at the end: last number only, distance 9, continued.
- Sourcery did not review: its monthly allowance of the account is used up. It is optional.

## Questions asked

- Length of the deadline: 10 minutes, 60 for the fetch of a clone (owner, 2026-12-27).
- Another account's directory: refuse, with an exception the application sets (owner, 2026-12-27).

## Residue

- **Left of SEC-A-1:** the wait for the transport lock in `RepositoryGuard` of `git-store` has no limit of its own and
  returns no result. The deadlines are compiled in. With a JGit HTTP connection factory other than the default one, a
  read or write under way at the deadline is not ended.
- **Left of SEC-A-2:** the parent directory, the files below the directory and access control lists are not checked.
  A process whose account has no name on the host (an arbitrary user id of a container platform) is refused every
  existing directory, also one the operations created, and must use `ForeignDirectories.ALLOWED`. Comparing with the
  owner of a file the process creates would keep the check there: an owner's decision.
- **Untested paths:** the clone another attempt published first goes through the same check by code
  (`openExistingClone`), without a test of the race. The path "JGit returned after a cancellation" of `fetchCommit` has
  no test of its own: the end-to-end test ends during the advertisement.
- **Runbook:** the next free pull request number was taken twice while the work ran (270 at the start, 271 by a
  workflow update), so the `*Fixed:*` lines were corrected once after `ci pr create`. `read_open_issues` run from the
  main checkout answered `undecidable` (`head_revision_unavailable`) on its first call and `confirmed` on the later
  ones.
