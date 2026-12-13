envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:12:53Z

# Change request: a blame read

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`pm-provider-git` serves `git.blame` — per line of one path at one revision: the full commit id that last changed it,
the author's name and e-mail, the commit time, the line number and the original path at that commit, with renames
followed and no copy or move detection — and must keep it local. `git-core` has no counterpart.

The outcomes the caller reads are closed: `NOT_FOUND` for a path that is absent or no regular file at the commit,
`PATH_REFUSED` for a path outside the shared rule, `CONFLICT`-free, and two the library does not name today: a binary
file and a line range outside the file. `pm-provider-git` reports those two as `FAILED` with a detail that opens
`binary file:` and `range refused:`.

## The request

A blame read on `RepositoryReader` (it takes a `Repository` and changes nothing):

```text
GitResult<List<BlameLine>> blame(Repository repository, String revision, String path, @Nullable LineRange range)
```

with a `BlameLine(number, originalPath, commit, author, committedAt)` record, renames followed, and the two outcomes
named (`BINARY_FILE`, `RANGE_REFUSED`) so the caller need not read a detail prefix. This is one of the two constants
requested separately; the blame is why a second client would want it.

## What it unblocks

`pm-provider-git` deletes `ProjectReads.blame` and `JGitOperationsBlameTest` returns to the library. Evidence:
`pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/ProjectReads.java` and ADR provider-git/020 in
`plan-marshall/pm-mcp-core`.
