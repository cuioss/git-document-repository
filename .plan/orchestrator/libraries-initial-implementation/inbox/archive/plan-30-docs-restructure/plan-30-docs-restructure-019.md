envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:17Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=7a666b
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review false_self_report at doc/requirements/general.adoc:28

## Record

The sentence "the tests of every module follow GDR-GEN-5", added by 06e5350, overstates: GDR-GEN-5 asks for test doubles with EasyMock, declared in git-core and git-testing only; the other four modules write doubles by hand and record no reason. [fix_kind correction]

## Resolution in the run

Functional review closed at 97a2c86: the verifier accepted a verdict with no blocking finding.

## Note

Raw record, transmitted unclassified. The fix of record 089c16 introduced this overstatement.
