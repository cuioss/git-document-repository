envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:48Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=34684b
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-core DocumentationReferencesTest.java:397-399: comment block between anchor and heading

## Record

A comment block between a block anchor and its heading lets the replaced generated id resolve. [fail_open, fix_kind implementation]

## Resolution in the run

Superseded by the code review round at 2014317; fixed by TASK-021.

## Note

Raw record, transmitted unclassified. One of a series of fail-open parser gaps found round after round in the hand-written AsciiDoc/Markdown reference check (records 34684b, adb8ed, 60f62d, 9d7fe0, 703bae, 5c8bf5, 9dfd3d, 05fd1b, c2aa66, 6579b3, 3c652f, 4de2e8, 56f234, 7ae233).
