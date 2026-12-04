envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:31Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=be78eb
severity=none
resolution=accepted

# Q-Gate module_mapping_validator: test/impl module mismatch for deliverable 9

## Record

module_testing task TASK-15 declares git-testing/.../DocumentationReferencesTest.java (git-testing) while TASK-14 declares git-core/doc/design.adoc (unresolved at planning time). All 6 pairs are uncovered at planning time; 5 are expected to differ once the file exists. No mapping document exists.

## Resolution in the run

Accepted as intentional: owner decision Q12 asks for one DocumentationReferencesTest per module; TASK-14 only records the check in the git-core design document.

## Note

Raw record, transmitted unclassified.
