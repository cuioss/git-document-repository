envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:12:42Z

# Change request: a merge-base read in `RepositoryOperations`

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`pm-provider-git` serves `git.merge-base` — the full commit id of the merge base of two revisions, with the closed
outcomes `AMBIGUOUS`, `NOT_FOUND`, `IDENTITY_MISMATCH`, `REFUSED_BY_POLICY` and, for two unrelated histories,
`CONFLICT` with a detail that opens `no common ancestor:` — and must keep it local. `git-core` has no counterpart: a
search of `git-core/src/main` and its design text finds only `InCoreMerger` and `MergeResult`, which compute a merge,
not the base of two revisions.

`ProjectReads.mergeBase` in `pm-provider-git` is the implementation: both revisions through the shared resolution, then
`RevFilter.MERGE_BASE` with a tie-break that keeps a criss-cross history stable (newest commit time, then lowest commit
id), so a repeated call and a swapped argument order answer the same base.

## The request

A read on `RepositoryOperations` or beside `RepositoryReader`:

```text
GitResult<String> mergeBase(Repository repository, String revision, String other)
```

with the resolutions the library already shares (`JGitRepositoryOperations.resolveRevision`), `CONFLICT` for two
histories without a common ancestor (the detail naming that), and the criss-cross tie-break stated in its Javadoc, so a
client need not reimplement it. A second client would want it for every "is this branch still based on that one" check.

## What it unblocks

`pm-provider-git` deletes `ProjectReads.mergeBase` and its `JGitOperationsMergeBaseTest` returns to the library, as
PLAN-PV-10's rule for an adopted operation requires. Evidence for the request: `pm-providers/pm-provider-git/src/main/
java/de/planmarshall/provider/git/ProjectReads.java` and `.../doc/adr/provider-git/020-the-project-reads-are-matched-to-
the-library-per-operation.adoc` in `plan-marshall/pm-mcp-core`.
