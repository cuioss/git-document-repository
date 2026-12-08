envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:53Z

component=plan-marshall:automatic-review
category=improvement
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=3d5d5e
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: test realization details inside a requirement (doc/requirements/general.adoc:72-77)

## Record

The review body (nitpick) said the passage describing how DomainTermAbsenceTest implements the check is design text, not a requirement; the coding guideline says a requirement contains its "must" statements and no design text.

## Resolution in the run

Taken up in 61724c0 (TASK-20): the paragraph on DomainTermAbsenceTest moved from GDR-GEN-1 into git-core/doc/design.adoc, and the three tests that read the terms now read them there. No requirement statement changed.

## Note

Raw record, transmitted unclassified. The same review body listed 18 actionable inline comments; the fixed ones are messages of their own.
