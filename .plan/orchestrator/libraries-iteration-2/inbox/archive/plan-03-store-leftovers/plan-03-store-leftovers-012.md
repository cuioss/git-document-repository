envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:41Z

# Candidate lesson: owner decision changed expiry semantics and replaced a test (DraftExpiryTest, round 1)

- Source: Q-Gate finding b719a6 (phase 6-finalize, functional-review, rule weakened_test, severity error, resolution taken_into_account, superseded by the round at d578b1b)
- File: DraftExpiryTest.java

## Observation

keepsDraftUpdatedDuringExpiry was replaced by busyExpiryIsConflictThenRetryExpires: per the owner decision of 2026-12-11, expiry no longer waits for a paused update. The kept-draft assertions live on. Needed operator acceptance; superseded by 52caa4 and 1865f5.

## Possible rule

When an owner decision changes semantics mid-plan, record the decision on the affected test task so the weakened-test gate can cite it instead of asking again.
