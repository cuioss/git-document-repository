envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T19:59:40Z

component=git-core
category=improvement
source=pr-comment 234863 (PR #137, sourcery-ai, resolution fixed, fix commit f321e2d)

# A result detail must name the component that actually failed, not the whole repository

## Observation

`GitIdentity.lookup` turned every I/O failure into the detail `repository not readable: <class>`, including a
failure while `classify` checked an abbreviated prefix against the object database. Callers received a detail naming
the wrong component. Fixed in-run: an object-database failure during an abbreviated-prefix check now reports
`object database not readable: <class>`; reference-database failures keep `repository`. Test added.

## Rule

When one method converts failures from several JGit sources (reference database, object database, configuration)
into a result detail, give each source its own detail text and test each branch, so the result tells the caller
which component failed.

## Where it applies

git-core lookups that return `GitResult` (`GitIdentity`, `RepositoryReader`, `JGitRepositoryOperations`) and their
store-level counterparts.
