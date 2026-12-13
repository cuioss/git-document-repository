envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:13:28Z

# Change request: a cache read of any git directory, and the five outcome constants

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap (two related items)

*1. `readFile` on a working repository's git directory.* `JGitRepositoryOperations.readFile` refuses a git directory that
belongs to a working repository and answers `NOT_A_REPOSITORY` (its bare-cache guard). `pm-provider-git`'s
`git.read-file` has always served the common directory of a working repository — two tests pin it
(`JGitOperationsTreeTest.readableBlobThroughLogAndReadFile`, `JGitOperationsSnapshotTest`) — and therefore keeps a local
path, `JGitOperations.readFileOfWorkingRepository`. A read of the raw blob of a path at a commit is the same question
whether the git directory is bare or not.

*2. Five outcome constants.* `pm-provider-git` maps five outcomes the library does not name onto its nearest constant
with a detail prefix (`GitCoreMapping`, ADR provider-git/018), because the operator's decision of 2026-12-13 was to adopt
the smaller sub-set and propose the additions:

| the contract's outcome | today's mapping | what the detail says |
|---|---|---|
| `NO_COMMON_ANCESTOR` | `CONFLICT` | `no common ancestor: …` |
| `BINARY_FILE` | `FAILED` | `binary file: …` |
| `RANGE_REFUSED` | `FAILED` | `range refused: …` |
| `PATH_NOT_FOUND` | `NOT_FOUND` | the path and the commit |
| `UNAVAILABLE` | `FAILED` | `unavailable: <step>` |

(`UNKNOWN_REVISION` is deliberately *not* requested: the library's `NOT_FOUND` is the right name.)

## The request

1. Let `readFile` serve any git directory, bare or not (`GDR-CORE-8`), or say in its Javadoc why not.
2. Add the five constants above to `GitOutcome` (or name in the general requirements which one replaces each).

## What it unblocks

1. `pm-provider-git` deletes `readFileOfWorkingRepository`; 2. `GitCoreMapping`'s factories collapse to the library's
own outcomes and their detail prefixes disappear, so a caller switches on a constant instead of reading a prefix.
Evidence: `.../GitCoreMapping.java`, ADR provider-git/018 and /019 in `plan-marshall/pm-mcp-core`.
