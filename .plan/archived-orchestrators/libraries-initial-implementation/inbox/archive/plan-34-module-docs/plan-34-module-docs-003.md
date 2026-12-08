envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:42Z

component=git-store
category=bug
source=pr-comment finding eedb49 (PR #109, coderabbit, resolved fixed)

# Usage guide omitted that a pinned release first repairs an earlier incomplete release

## What happened

`git-store/doc/usage.adoc` described a release pinned to a saved commit without the tag-repair path: when an earlier
release reached `main` without its tag, a release pinned to a later save first completes that earlier tag and returns
`OK` with the earlier `Release` (`branchMovedOn` true) before the pin is checked (`DocumentRelease`). A caller could read
`OK` as the release of its own save.

## Fix applied in the run

The guide states the repair path, tells the caller to read `branchMovedOn`, and replaces a refusal-only example with the
successful pinned release of `ReleaseTest.Pinned#pinnedTipIsReleased`.

## Rule

When documenting an outcome of `release`, walk every branch of `DocumentRelease` that returns that outcome, including
recovery paths taken before the main check. This passage took four review rounds in the run (eedb49, c940d5, f8db8e,
48b279, d558ae); release-recovery semantics need a branch-by-branch read of the code before the first draft.
