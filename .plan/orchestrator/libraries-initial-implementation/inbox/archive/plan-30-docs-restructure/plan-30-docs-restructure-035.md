envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:29Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=374035
rule=functional-review
severity=error
resolution=accepted

# Functional review unrequested_change at SignatureVerification.java (commit e5d9ecc)

## Record

Behaviour change of commit e5d9ecc, which no deliverable declares: the start of the signature verification follows annotated tags itself and asks each object size before parsing it. The operator asked for it on 2026-12-03 (decision log, "Fix the code here"); the code needs no undoing on this ground. [fix_kind correction]

## Resolution in the run

Operator selected "One last pass" on 2026-12-03: if the review of the commit holding the code fix finds blocking points, nothing is changed, the review is closed on that commit as an operator override, the points are listed in the pull request as known issues, and the branch is pushed.

## Note

Raw record, transmitted unclassified. The same unrequested_change finding recurred in later rounds (aec836, 3153e8, 5a0c21, 3ce6d0) although the operator had requested the change.
