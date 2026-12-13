envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:47Z

# Candidate lesson: a test spec implied a production behaviour change the outline did not declare

- Source: Q-Gate finding c01370 (phase 6-finalize, functional-review, rule unrequested_change, severity error, resolution taken_into_account)
- File: git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java

## Observation

read() now reports a non-commit object above the 16 MiB bound as one MALFORMED finding instead of passing IncorrectObjectTypeException on as FAILED. The outline's test spec implied the result but declared no production change, so the change altered documented verification behaviour without declared scope. The functional review closed at 58ce64c with no blocking finding.

## Possible rule

When a "missing tests" deliverable's expected results need a production change to pass, declare that change (file and behaviour) in the deliverable.
