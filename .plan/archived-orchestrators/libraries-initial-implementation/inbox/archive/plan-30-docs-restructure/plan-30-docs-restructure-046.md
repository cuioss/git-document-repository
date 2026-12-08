envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:46Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=3153e8
rule=functional-review
severity=error
resolution=accepted

# Functional review unrequested_change at SignatureVerification.java graded by consequence

## Record

Behaviour changes of commits e5d9ecc and 4f9bb5b: the start of the signature verification follows annotated tags itself and asks each object's size before parsing it, and the reader of the walk carries a stream threshold just above the 16 MiB read bound. The one later change, 59ae38b, is Javadoc only. No deliverable declares or is attributed this file and the request excludes source behaviour change, so it is graded by its consequence. The operator asked for both fixes (decision log 1bd4c6 and bffac0), the pull request draft lists them as an accepted scope deviation and new test cases cover them. [fix_kind correction]

## Resolution in the run

Operator selection of 2026-12-03 ("Fix and one more round"): if only the signature-verification code change still blocks as unrequested, the review is closed on it.

## Note

Raw record, transmitted unclassified. Recurrence of record 374035; an operator-requested change outside the declared deliverables kept re-blocking the review.
