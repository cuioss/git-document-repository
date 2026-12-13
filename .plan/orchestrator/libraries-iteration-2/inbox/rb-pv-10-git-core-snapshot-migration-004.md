envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:13:11Z

# Change request: a commit with an explicit path set

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`WorktreeOperations.commit(GitCommitInput)` stages every change of the working tree and takes no path set.
`pm-provider-git`'s `git.commit` takes `paths`: the commit carries exactly the named repository-relative files, an
entry another process staged is not carried into it, and a path is refused before anything is staged by
`CommitPathRefusals` — the textual rule, the file-system rule (absolute, outside the root, a directory, a parent carried
outside by a symbolic link, no legal path) and the tracked-tree rule (a name that is a directory of the index or of the
head tree although the worktree no longer holds it as one, which a prefix-based pathspec would stage whole).

`pm-provider-git` keeps the operation, because `plan-marshall-mcp`'s commit primitives and the assembly depend on the
narrowing.

## The request

A path-set form of the commit:

```text
GitResult<GitCommitInfo> commit(GitCommitInput input)   // input gains List<String> paths, and the refusals above
```

or a second operation beside it. The behaviours the caller pins: an empty path list means every change of the worktree; a
listed path that a symbolic link replaced as a directory is staged as the link and the directory's entries leave the
index; an index that holds an unresolved conflict entry under a listed path is refused before anything is staged; a call
whose staged state equals `HEAD` restores the index and reports `NOTHING_TO_COMMIT`.

## What it unblocks

`pm-provider-git` deletes the staging logic and its tests return to the library integration. Evidence:
`.../JGitOperations.java#commit`, `.../CommitPathRefusals.java`, `.../CommitPaths.java` and ADR provider-git/003 and
/019 in `plan-marshall/pm-mcp-core`.
