envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:02Z

# Candidate lesson: DraftExpiryTest lost seven assertions after the expiry decision, accepted (round 2)

- Source: Q-Gate finding 52caa4 (phase 6-finalize, functional-review, rule weakened_test, severity error, resolution accepted)
- File: DraftExpiryTest.java

## Observation

Seven assertions of keepsDraftUpdatedDuringExpiry are gone, replaced by the conflict-then-retry test after the owner decision that expiry does not wait. Accepted by the operator on 2026-12-11.

## Possible rule

See b719a6: tie a semantics-changing owner decision to the tests it retires.
