envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:26Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=6a32ea
severity=none
resolution=accepted

# Q-Gate module_mapping_validator: test/impl module mismatch for deliverable 2

## Record

module_testing task TASK-4 declares GitOutcomeSpecificationTest.java (git-core) while TASK-3 declares doc/specification/general.adoc (documentation). Of 184 pairs (8 tests by 23 targets) 176 differ; only each test and the LogMessages.adoc of its own module match. Eight tests across git-core, git-store, git-forms, git-timestamp and git-directory read general.adoc by path. doc/developer/test-impl-mapping.adoc does not exist.

## Resolution in the run

Accepted as intentional: these tests read general.adoc by path and only the path changes. No new mapping document.

## Note

Raw record, transmitted unclassified.
