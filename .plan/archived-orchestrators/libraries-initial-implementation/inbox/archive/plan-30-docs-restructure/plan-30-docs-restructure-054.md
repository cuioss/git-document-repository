envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:56:36Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=5c8bf5
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-core DocumentationReferencesTest.java:441-446: fence detection ignores indentation

## Record

Fence detection ignores indentation, so links after a deeply indented fence are skipped. [fix_kind implementation]

## Resolution in the run

Superseded by the code review round at a5d52d3; fixed by TASK-026 (only a line indented by at most three spaces opens or closes a Markdown fence).

## Note

Raw record, transmitted unclassified. Part of the fail-open parser-gap series (see record 34684b).
