envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:27Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=117508
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-directory/doc/design.adoc:76-77: quotation attributed to the wrong document

## Record

A quotation attributed to requirement GDR-STORE-6 exists only in the git-store design document, not in the requirement. [fix_kind correction]

## Resolution in the run

Superseded by the code review round at 02c7ddc.

## Note

Raw record, transmitted unclassified. A side effect of splitting requirements from design: text moved to the design side kept a citation naming the requirement.
