envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:34Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=1bc324
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-store/doc/design.adoc:223: refused name claim contradicts StoreIndex.open

## Record

The design says a refused name is never in the detail, but StoreIndex.open names the collection. [fix_kind correction]

## Resolution in the run

Superseded by the code review round at c17cb36.

## Note

Raw record, transmitted unclassified.
