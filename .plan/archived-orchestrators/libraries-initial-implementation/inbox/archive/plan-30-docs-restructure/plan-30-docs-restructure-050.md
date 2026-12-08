envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:56:31Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=60f62d
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-core DocumentationReferencesTest.java:395-396: inline code span read as a fence

## Record

Markdown fence detection treats a leading inline code span as a fence and skips the links behind it. [fail_open, fix_kind implementation]

## Resolution in the run

Superseded by the code review round at 2014317; fixed by TASK-023 (read Markdown fences as CommonMark does).

## Note

Raw record, transmitted unclassified. Part of the fail-open parser-gap series (see record 34684b).
