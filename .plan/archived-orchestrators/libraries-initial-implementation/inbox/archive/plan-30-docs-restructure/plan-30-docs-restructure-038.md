envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:34Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=03de67
rule=functional-review
severity=error
resolution=accepted

# Functional review weakened_test at SignatureVerificationOversizedTest.java

## Record

Two assertions of oversizedCommitIsOneFinding (reference written, allowed signers valid) moved into the helpers point and verifyWithoutSigners, which the test still calls. [fix_kind correction]

## Resolution in the run

Accepted under the operator's "One last pass" selection of 2026-12-03.

## Note

Raw record, transmitted unclassified. The weakened_test check counts assertions per test method, so moving them into a called helper reads as removal.
