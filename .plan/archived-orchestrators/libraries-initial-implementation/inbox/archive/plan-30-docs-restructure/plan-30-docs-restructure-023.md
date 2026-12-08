envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:23Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=8c04fe
rule=code-review
severity=error
resolution=taken_into_account

# Code review finding at JGitRepositoryOperations.java:256-258: Javadoc contradicts the lease outcome

## Record

The public Javadoc says every refusal outside the wording set is REJECTED, while a stale lease is LEASE_REFUSED. [fix_kind correction]

## Resolution in the run

Superseded by the code review round at 02c7ddc.

## Note

Raw record, transmitted unclassified.
