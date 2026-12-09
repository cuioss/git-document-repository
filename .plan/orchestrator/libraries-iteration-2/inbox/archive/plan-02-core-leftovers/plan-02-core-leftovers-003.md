envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T19:59:33Z

component=git-core
category=bug
source=pr-comment 6344b8 (PR #137, coderabbitai, resolution fixed, fix commit f321e2d)

# Matching a tree entry by its decoded path misses non-UTF-8 entries that DeletePath encodes differently

## Observation

`InCoreWriter` excluded a deleted parent entry by comparing the decoded path string. JGit 7.8.1 decodes raw bytes
`61 ff` as `"a�"`, while `DeletePath("a�")` encodes the delete as `61 ef bf bd`, so the delete removed
nothing while the guard still excluded the entry: the returned commit kept the original entry and added the new one.
Fixed in-run by matching `getRawPath()` against the UTF-8 bytes `DeletePath` encodes; a test covers it.

## Rule

When a guard decides which tree entries an edit affects, compare raw path bytes (`getRawPath()`) against the exact
bytes the edit will write, never the decoded `String`: decoding is lossy for non-UTF-8 names. Test every such guard
with a non-UTF-8 entry.

## Where it applies

git-core in-core tree editing (`InCoreWriter`, `TreeEdit`, `InCoreMerger`) and any later path comparison against
JGit `DirCacheEditor` / `PathEdit` operations.
