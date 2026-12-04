envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:54:28Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=168510
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review unrequested_change at AGENTS.md: CI Java versions changed out of scope

## Record

Commit a37f34b changed the Build section from "CI builds on Java 21 and 25" to "21, 25 and 27"; the clarified request and the outline put this out of scope and the decision log held no operator decision. Fix: restore the sentence, or record the operator decision that lifts the exclusion. [fix_kind correction]

## Resolution in the run

Functional review closed at 02c7ddc: the verifier accepted a verdict with no blocking finding.

## Note

Raw record, transmitted unclassified.
