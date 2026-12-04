envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:27Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=e07ca8
severity=none
resolution=accepted

# Q-Gate module_mapping_validator: test/impl module mismatch for deliverable 3

## Record

module_testing task TASK-6 declares LostRaceSpecificationTest.java (git-core) while TASK-5 declares doc/specification/git-core.adoc (documentation). At planning time 14 of 15 pairs differ or are unresolved; once git-core/doc/design.adoc and git-core/README.adoc exist, 12 of 15 still differ. No mapping document exists.

## Resolution in the run

Accepted as intentional: the test reads the git-core design document, requirements/general and the client document by path.

## Note

Raw record, transmitted unclassified.
