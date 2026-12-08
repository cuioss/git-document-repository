envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:32Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=e46c2b
severity=warning
resolution=accepted

# Q-Gate scope criterion under-coverage for deliverable 9: descriptor write declared as read

## Record

The D9 criterion search returned 15 inventory files, all declared as write targets in deliverables 1 to 8, plus the tracked descriptor .plan/project-architecture/documentation/enriched.json, which the inventory does not walk. Affected files listed that descriptor only with intent read, while TASK-13 removes it with git rm, re-creates it through architecture verbs, and mirrors a sentence in .plan/project-architecture/_project.json, which no deliverable declares. The declaration lagged the task text.

## Resolution in the run

Accepted as a documented exclusion from the frozen declaration: the operator selected the remove-and-re-create route (decision log 2026-12-02), so a footprint difference for these two files is expected.

## Note

Raw record, transmitted unclassified. Follows outline record 5d8f4d.
