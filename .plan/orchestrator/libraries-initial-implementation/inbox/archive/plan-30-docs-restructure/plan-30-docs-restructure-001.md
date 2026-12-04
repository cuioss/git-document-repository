envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:52:59Z

component=plan-marshall:phase-3-outline
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=3-outline
source_record=607b88
severity=warning
resolution=taken_into_account

# Q-Gate request alignment: old-to-new table for the PR description carried by no deliverable

## Record

The clarified request required a reviewer's old-to-new table in the PR description. The outline named three PR-body sections but no deliverable or Approach paragraph recorded the per-section mapping (old section of doc/specification/*.adoc to its new place in doc/requirements/<name>.adoc or <module>/doc/design.adoc). The one-release "Moved documents" table in doc/README.adoc (D8) is a per-document redirect, not the per-section reviewer table.

## Resolution in the run

Carried into tasks: TASK-1, 3, 5, 7, 9, 11, 12 each wrote work/pr-body-D1.md to pr-body-D7.md with a section-level old-to-new table; TASK-13 consolidated work/pr-body-sections.md for the PR body at finalize.

## Note

Raw record, transmitted unclassified; classification is left to the orchestrator-side pickup.
