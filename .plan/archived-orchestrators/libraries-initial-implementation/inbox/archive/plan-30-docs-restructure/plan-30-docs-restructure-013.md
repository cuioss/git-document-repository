envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:28Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=e54f4c
severity=none
resolution=accepted

# Q-Gate module_mapping_validator: test/impl module mismatch for deliverable 4

## Record

module_testing task TASK-8 declares LostRaceListingTest.java (git-store) while TASK-7 declares doc/specification/git-store.adoc (documentation). Tests: LostRaceListingTest and StoreOutcomeSpecificationTest (git-store), LostRaceSpecificationTest (git-core). Of 69 pairs, 67 differ or are unresolved at planning time. No mapping document exists.

## Resolution in the run

Accepted as intentional: the tests read documents by path; the lost-race listing split is owner decision Q4.

## Note

Raw record, transmitted unclassified.
