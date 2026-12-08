envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T10:02:57Z

component=plan-marshall:execution-context
category=anti-pattern
source=retrospective
source_plan=plan-30-docs-restructure
source_phase=6-finalize

# Leaves worked around missing tools and host limits outside the rules

## Observation

Leaf reports in the session record several rule deviations:
- **Search:** Grep and Glob were not granted, so the refine leaf used `git grep` and `git ls-files` through Bash, and the plan leaf used `wc -l` and a `python3 -c` search.
- **Plan files:** the plan leaf read `.plan/marshal.json` and `.plan/project-architecture/` files directly.
- **Background moves:** long Bash calls (builds of about 580 s, `pr wait-for-comments`) were moved to the background by the host after 180 s, despite explicit timeouts. Leaves waited for the notification and read the output files.
- **Ad-hoc scripts:** in 6-finalize the orchestrator wrote its own Python scripts in the scratchpad. One looped 32 `manage-findings` resolve and stamp-fix-commit calls; another spliced the PR body.

## Proposal

- Give leaves the structured search verbs in the dispatch prompt when Grep and Glob are denied.
- Treat the 180 s background move as a known host limit in the build hand-back contract.
- Add batch verbs for findings resolution and for splicing the PR body, so these loops stay inside manage-* scripts and their audit log.

## Why this is not a duplicate

The lessons-capture contract skipped WARNING lines and self-reported deviations, so none of the 78 records carries these.
