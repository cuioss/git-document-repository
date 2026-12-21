envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:13:20Z

# Change request: a tree listing with entry kinds and path prefixes

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`RepositoryReader.snapshot(Repository, String)` lists a tree's files with `FileKind` = `REGULAR` or `EXECUTABLE` only.
`pm-provider-git`'s `git.read-tree-at` lists every entry with its kind — file, symbolic link, submodule — narrowed by a
literal path or a segment-bounded directory prefix (the shared `GitPathRule`, never a glob; a glob or an escaping path is
`PATH_REFUSED`), and reads no blob. Three callers depend on the kind: the change map's crawl, the gate's untracked side
state and the removed-guard rule.

## The request

Extend `SnapshotFile` to the entry kinds git has — `REGULAR`, `EXECUTABLE`, `SYMLINK`, `GITLINK` (submodule) — and let
`snapshot` take an optional path prefix. A symbolic link and a submodule are reported by their kind and never followed.
That makes the listing answer the same question the contract's does, and a second client gets the submodule case it
currently cannot see.

## What it unblocks

`pm-provider-git` deletes `ProjectReads.readTreeAt` and `JGitOperationsTreeTest` returns to the library, except the one
case that reads a blob through `readFile` on a non-bare directory (requested separately). Evidence:
`.../ProjectReads.java`, `.../GitPathRule.java` and ADR provider-git/008 and /020 in `plan-marshall/pm-mcp-core`.
