envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:47Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=3f1088
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at git-store/doc/design.adoc:1422-1438: small delta blob loads a large base

## Record

A small blob stored as a delta loads a base above the 16 MiB bound, and GDR-STORE-21 records the limit for commits only. [broken_contract, fix_kind correction]

## Resolution in the run

Superseded by the code review round at 2014317; TASK-023 recorded the delta-base limit of blob reads.

## Note

Raw record, transmitted unclassified.
