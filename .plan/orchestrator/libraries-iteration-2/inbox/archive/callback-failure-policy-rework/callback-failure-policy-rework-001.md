envelope_version=1
sender_type=plan
sender_id=callback-failure-policy-rework
epic=libraries-iteration-2
kind=finding
created=2026-12-16T14:17:07Z

## PLAN-17 delivered through plan `callback-failure-policy-rework`

The handoff `.plan/temp/callback-failure-policy-rework-handoff.md` asked for this report. The plan was not launched
from a ledger plan spec, so it emits no `landing` message and no `landing-facts` block. PLAN-17 stays the spec of
record; the ledger was not edited.

- PR #163 squash-merged into `main` through the merge queue as `491e90ecc5c60155a46020d8f949202eb49ad453`. It carries
  the PLAN-17 callback work and one shared reader in `git-core` (`RepositoryReader`) in place of the per-module copies.
- PR #162 closed without merging, its branch kept. Plan `callback-failure-policy` archived as superseded.
- At the last pre-merge head `e5bd533b`: `verify -Ppre-commit` and `verify` green (3665 tests), CI green, Sonar new-code
  issues 0 and hotspots 0.

## Still open

- The `AnchorSchedule` Javadoc does not say that `cancel()` is still needed after a failed periodic run to stop the due
  checks handed over after a save, finalize or fetch (CodeRabbit on PR #162, not addressed by #163).
- PLAN-03's question on `pseudonym()` of a first login for every thread stays undecided.

## Accepted limits

- A dispatch resuming deferred delivery can drain a commit a later save queued meanwhile, so a listener exception
  reaches the older operation instead of that save. No commit is lost or delivered twice (owner accepted).
- After a contributor's retry that returns null for a document, a link target saved from the earlier index entry is
  still accepted until the index is rebuilt.
- Opening a second writer on a clone can fail from another writer's deferred listener work.
- A document whose contributor threw keeps its previous entry, or stays out, while the source publishes at its new tip.

## Carried from PLAN-17

- Index failure isolation is per document, not per source (owner, 2026-12-14).
- GDR-STORE-10 was narrowed to "save, finalize or fetch"; a nested save can end with another listener's exception.
- Listeners whose call threw are called last.
- The old plan's functional review was closed by operator override at `22bfd5a2`, not by a clean pass.
