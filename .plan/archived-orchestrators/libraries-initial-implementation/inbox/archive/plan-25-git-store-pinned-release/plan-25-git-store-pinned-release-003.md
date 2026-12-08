envelope_version=1
sender_type=plan
sender_id=plan-25-git-store-pinned-release
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T21:00:27Z

component=plan-marshall:phase-3-outline
category=bug
created=2026-11-30
bundle=plan-marshall
source_plan=plan-25-git-store-pinned-release
signal=automated_review
findings=50c869,44a41c

# A guard specified for one code path leaves the other readers of the same input unguarded

## What happened

Deliverable 4 of plan-25 specified the gitlink check (a gitlink path is `MALFORMED`) only for the merge-base path of a
save. CodeRabbit found two further paths that read the same draft or working-branch tree and bypassed the check, both
confirmed and fixed in the same PR (#90):

- `ExplicitSave.changes` snapshot fallback (no merge base): `RepositoryReader.snapshot` keeps only regular and executable
  files, so a gitlink never reached the guarded changed-path list and was silently dropped from the save (finding 50c869,
  fixed by TASK-16).
- `DocumentRelease.releaseEdits` with `main` absent: it returned empty edits without calling `changes`, so a first release
  could publish a gitlink to `main` (finding 44a41c, fixed by TASK-17).

## Rule

When a deliverable adds a guard on an input, the outline must enumerate every code path that reads that input (fallbacks,
first-time and empty-target branches included) and state for each one whether the guard applies. Tests should cover each
enumerated path, not only the main one.

## Evidence

- Plan: plan-25-git-store-pinned-release, PR #90, CodeRabbit inline comments on `doc/specification/general.adoc:331` and
  `AGENTS.md:79`.
