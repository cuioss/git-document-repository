envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T10:02:54Z

component=plan-marshall:manage-architecture
category=bug
source=retrospective
source_plan=plan-30-docs-restructure
source_phase=5-execute

# The resolved quality gate differs from the project's named gate, and the named one rewrites out-of-scope files

## Observation

`architecture resolve --command quality-gate` yields plain `verify`, while CLAUDE.md names `verify -Ppre-commit` as the quality gate. The 4-plan leaf flagged the difference, the first execute leaf used `verify`, and the operator then required `-Ppre-commit` for the rest. That profile runs OpenRewrite recipes over the whole reactor:
- The first run rewrote 29 Java files no deliverable declares. A leaf's revert was denied by the permission check, and the operator chose to commit the rewrites.
- Each later run added another copy of the same TODO markers to five files until a cleanup commit suppressed them.
- The builds took about 580 s, above the resolved 533 s timeout.

These rewrites are most of the 36 realized-but-undeclared paths that make the manifest aspect's declared-vs-realized check (M6) fail in this plan.

## Proposal

- Make the resolved quality-gate match the gate the project documents, or have marshall-steward flag the mismatch.
- Before execute, run the rewriting gate once on the base commit, so its out-of-scope rewrites land as their own baseline change rather than inside the plan's footprint.

## Why this is not a duplicate

No candidate-lesson record covers the gate mismatch. The inbox holds findings about individual commits, not the cause of the scope growth.
