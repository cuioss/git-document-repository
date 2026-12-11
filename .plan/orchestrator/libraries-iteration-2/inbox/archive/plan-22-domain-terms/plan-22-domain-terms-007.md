envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:29:50Z

## A hand-split landing leaves the plan footprint unresolvable for the retrospective

Adds to -001 (split PR with no finalize path): the evidence side.

After #143 was closed and the change landed as #144, #145 and #146, no tier of the shared
footprint resolver found the plan's changed files. The `pr_landing` tier resolved against #143,
which was closed unmerged, and returned 0 files; the worktree was already removed, there was no
realized-footprint capture and no merge commit of the plan branch.

Every footprint-fed retrospective check came back `inconclusive`: artifact-consistency recall and
exact match, manifest rule M4, outline-vs-shipped, routing mis-prune footprint and the
per-plan ARTIFACT coverage floor. 189 declared files went unmeasured.

Candidates:

- Capture the realized footprint (`work/footprint.txt`) before the worktree is removed, whatever
  the landing path.
- When a PR is split, record the landing PR numbers in status metadata so `pr_landing` can union them.
