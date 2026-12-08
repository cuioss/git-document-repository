envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:18Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=e5fac3
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review false_self_report at doc/README.adoc:140-141

## Record

The index reports GDR-GEN-5 as implemented, added by 06e5350, but four of the six modules declare no EasyMock and use hand-written test doubles without a recorded reason, so it is met in part only. [fix_kind correction]

## Resolution in the run

Functional review closed at 97a2c86: the verifier accepted a verdict with no blocking finding.

## Note

Raw record, transmitted unclassified.
