envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:15Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=089c16
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review false_self_report at doc/requirements/general.adoc:46-47

## Record

The introduction lists the implemented requirements and ends "Every other requirement of the libraries is planned." GDR-STORE-21 (bounded reads), an id this change introduced, is in no part of the list, so the document calls it planned although it is implemented. GDR-GEN-5 was unlisted too. [fix_kind correction]

## Resolution in the run

Superseded by the functional review round at 06e5350.

## Note

Raw record, transmitted unclassified.
