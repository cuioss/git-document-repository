envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:42Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=13fb52
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review weakened_test at git-directory DomainTermAbsenceTest (helper sectionText)

## Record

2 assertions are gone from DomainTermAbsenceTest::domainTermsOfSpecification (moved into the helper sectionText). [fix_kind correction]

## Resolution in the run

Superseded by the functional review round at 59ae38b.

## Note

Raw record, transmitted unclassified. Records 13fb52, 55eca3 and 5847f2 are the same finding on three module copies; assertions moved into a called helper read as removed.
