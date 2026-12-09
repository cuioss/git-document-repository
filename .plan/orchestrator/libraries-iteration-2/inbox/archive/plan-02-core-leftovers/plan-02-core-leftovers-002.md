envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T19:59:25Z

component=git-core
category=bug
source=pr-comment 16c756 (PR #137, coderabbitai, resolution fixed, fix commit f321e2d)

# Turning a thrown lookup failure into a returned refusal lets a cleanup I/O failure replace it

## Observation

PR #137 changed a lookup inside `JGitWorktreeOperations.run()` to return a refusal instead of throwing. Before, the
lookup exception stayed primary and a cleanup `IOException` was suppressed on it. After the change, a cleanup
`IOException` during rollback was caught by `addWorktree` and returned as `failure(e)`, so the original lookup detail
was lost. Fixed in-run: the rollback of a returned refusal now catches cleanup I/O, logs it at debug level and
returns the original refusal; any other exception still propagates.

## Rule

When converting an exception path to a returned result (the "results, not exceptions" convention), re-check every
cleanup that runs afterwards: the original outcome must stay primary, and a cleanup failure must not overwrite the
returned result. Add a test with a failing cleanup for each converted path.

## Where it applies

Every refactor in this epic that moves a git-core or git-store operation from throwing to returning `GitResult` /
`StoreResult` while a rollback or cleanup still follows.
