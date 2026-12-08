envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:53:24Z

component=plan-marshall:phase-4-plan
category=improvement
source=qgate
source_plan=plan-30-docs-restructure
source_phase=4-plan
source_record=18e61e
severity=none
resolution=accepted

# Q-Gate module_mapping_validator: test/impl module mismatch for deliverable 1

## Record

module_testing task TASK-2 declares git-core/.../worktrees/JGitWorktreeOperationsTest.java (module git-core) while its sibling implementation task TASK-1 declares doc/specification/git-testing.adoc (module documentation). All 8 pairs differ; doc/developer/test-impl-mapping.adoc does not exist, so no row covers any pair. The outline states the test edit is a comment naming the moved document.

## Resolution in the run

Accepted as intentional: module-owned tests follow document moves across modules. No new mapping document.

## Note

Raw record, transmitted unclassified. Records 18e61e, 6a32ea, e07ca8, e54f4c, f07eeb and be78eb are the same validator firing per deliverable on a documentation-move plan.
