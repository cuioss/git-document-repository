envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T10:02:53Z

component=plan-marshall:phase-6-finalize
category=improvement
source=retrospective
source_plan=plan-30-docs-restructure
source_phase=6-finalize
spans_records=374035,aec836,3153e8,5a0c21,3ce6d0,0253b6,a013ff,828971,03de67,13fb52,55eca3,5847f2,3bed46,aa78f9

# Review rounds re-raise points already settled when the file is unchanged

## Observation

Three kinds of finding came back at each new head even though nothing relevant had changed:
- `unrequested_change` on `SignatureVerification.java` (an operator-requested change) was raised 5 times. Each time the operator accepted it again, and the later records say the file was unchanged since the last acceptance.
- `weakened_test` fired 7 times where assertions had moved into a helper the test still calls (three `DomainTermAbsenceTest` copies twice, `SignatureVerificationOversizedTest` once). The plan ended with an `accepted_test_removals` entry in status metadata.
- `false_self_report` on the "Review state" section of the PR-body draft fired twice, because that text goes stale at every new head.

## Proposal

- Carry an operator acceptance forward across review rounds while the accepted file's content hash is unchanged.
- Count assertions reached through helpers the test calls before grading a test as weakened.
- Do not write review state into the PR-body draft until the final close, or generate it at create-pr time.

## Why this is not a duplicate

The 14 records were sent one per finding. This message names the shared cause: review state does not persist between rounds, and the operator pays for that with repeated decisions.
