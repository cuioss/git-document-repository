envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:45Z

# Candidate lesson: converting hand-written doubles to EasyMock reads as lost assertions (StoreProvidersTest, round 1)

- Source: Q-Gate finding c065d8 (phase 6-finalize, functional-review, rule weakened_test, severity error, resolution taken_into_account, superseded by the round at d578b1b)
- File: StoreProvidersTest.java

## Observation

The ThrowingId doubles and their fail(Throwable) helper became EasyMock mocks with verify. The removed fail was not a JUnit assertion and no assertion was lost, but the weakened-test check counted it as one. Superseded by 544314 and 396722.

## Possible rule

The weakened-test check counts helper calls named fail as assertions; a double-to-mock conversion should state the assertion mapping (fail helper to verify) up front.
