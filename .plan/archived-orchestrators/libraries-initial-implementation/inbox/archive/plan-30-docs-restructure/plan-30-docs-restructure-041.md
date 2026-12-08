envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:39Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=8ba34a
rule=functional-review
severity=error
resolution=taken_into_account

# Functional review false_self_report: "never loaded" claim fails for a packed delta base

## Record

The claim in the SignatureVerification Javadoc, the git-store design, the status lists and the PR draft that a larger commit stored loose or whole packed is never loaded does not hold for a whole packed one that is the delta base of an object the walk reads (JGit 7.8.1.202611041320-r Pack.load line 1012). [fix_kind correction]

## Resolution in the run

Superseded by the functional review round at 59ae38b; the limit is recorded in the git-store design (see pr-comment record 74ca47).

## Note

Raw record, transmitted unclassified.
