envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=finding
created=2026-12-01T15:58:37Z

# Finding: git-store has no accessor for the bare clone of a StoreWriter

`git-store` exposes no accessor for the bare clone of a `StoreWriter`. `GitPersonDirectory.attach(StoreWriter,
Repository)` and `Catalogs.attach(StoreWriter, Repository)` of `git-directory` therefore cannot verify that the JGit
repository passed is the writer's own bare clone; passing it is the caller's obligation.

PLAN-16 recorded the gap as a documented decision in `doc/specification/git-directory.adoc` (section Wiring: "The
attach does not check that the repository passed is the writer's own bare clone: `git-store` exposes no accessor for
the clone of a `StoreWriter`, so passing the writer's own clone is the caller's obligation, and the check waits for a
later change of `git-store` that adds the accessor.") and built no check.

Request: a later `git-store` plan adds an accessor for the bare clone of a `StoreWriter` (or an equivalent way to tell
whether a `Repository` is that clone). After it lands, `git-directory` adds the check to both `attach` methods and
removes the documented decision from its specification.
