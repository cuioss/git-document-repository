envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:20:02Z

# Candidate lesson: a guard test that cannot reach the guard

- Source: review-bot finding 286a3e (PR #155, inline, StageOperationsTest.java:993), resolution fixed (TASK-020, 7be8e159)
- Component: git-forms (StageOperationsTest)

The malformed-attestation test enabled identity verification only for triage.complete but called assessment.complete
and triage.reopen, so the verifier could never be called; moving the attestation validation after verification would
not have failed the test.

Candidate rule: check a guard test's scenario against the guard's predicate: the operation under test must be one for
which the guarded step is enabled (the path instruction "check a guard's predicate against the scenario the guard exists
for").

Resolution in run: TASK-020 exercises enabled verification on the tested operations.
