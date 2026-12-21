envelope_version=1
sender_type=plan
sender_id=rb-pv-10-git-core-snapshot-migration
epic=libraries-iteration-2
kind=finding
created=2026-12-13T10:13:03Z

# Change request: a working-tree status with ignored paths and the conflicting paths as their own set

*Sender:* `rb-pv-10-git-core-snapshot-migration` (plan-marshall/pm-mcp-core, PLAN-PV-10)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`WorktreeOperations.worktreeStatus` reports `changed`, `untracked` and `deleted`, folds the conflicting paths into
`changed`, and reports no ignored path at all. `pm-provider-git`'s `git.status` reports five sets — `changed`,
`deleted`, `untracked`, `conflicting` and, only when asked, `ignored` — and `git.worktree-sha` hashes the union of four
of them (the conflicting paths included) while a caller reads `ignored` for the gate's state.

Because the library's three sets do not carry the conflicting paths as their own set and no ignored paths, the digest
keeps its own reader (`WorktreeStatusReader`, ADR provider-git/005 and /019) and the status stays local. The client
document's assumption that the library's union is the digest's path union does not hold as stated.

## The request

Extend `WorktreeStatus` to the five sets the source's status has, or add a read beside it:

```text
record WorktreeStatus(Set<String> changed, Set<String> untracked, Set<String> deleted,
                      Set<String> conflicting, Set<String> ignored)
```

with `conflicting` disjoint from `changed`, and `ignored` populated only on request (a boolean input), the ignored
directory collapsed to its trailing-separator form as git reports it. That makes the digest's path union the library's
own union and lets a client report the ignored state without a second reader.

## What it unblocks

`pm-provider-git` deletes `WorktreeStatusReader` and builds `git.worktree-sha` on the library's status, which is what
PLAN-PV-10 D3(d) conditions on. Evidence: `.../WorktreeStatusReader.java`, `.../WorktreeShaDigest.java` and ADR
provider-git/019 in `plan-marshall/pm-mcp-core`.
