envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:05Z

component=plan-marshall:manage-tasks:qgate-mechanical-checks
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=6f042e
severity=warning
resolution=rejected

# Q-Gate keyword_drift false positive: TASK-003 uses "CI", not in the deliverable 2 outline

## Record

keyword_drift flagged TASK-003 (split and move general.adoc) for the token "CI", which the deliverable 2 outline body does not mention.

## Resolution in the run

Rejected as a false positive: "CI" comes from the outline section Approach, Text corrections (CI builds Java 21, 25 and 27), which deliverable 2 references; no new scope.

## Note

Raw record, transmitted unclassified. The check compared against the deliverable body only, not the outline sections the deliverable references.
