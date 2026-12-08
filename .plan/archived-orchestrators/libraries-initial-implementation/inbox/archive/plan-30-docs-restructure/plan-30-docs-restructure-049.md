envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:56:29Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=adb8ed
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-core DocumentationReferencesTest.java:86: image targets with a blank not checked

## Record

Image targets that contain a blank are not checked at all. [fail_open, fix_kind implementation]

## Resolution in the run

Superseded by the code review round at 2014317; fixed by TASK-022.

## Note

Raw record, transmitted unclassified. Part of the fail-open parser-gap series of the reference check (see record 34684b).
