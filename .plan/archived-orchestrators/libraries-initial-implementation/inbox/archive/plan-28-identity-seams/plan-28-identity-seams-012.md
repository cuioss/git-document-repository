envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:27Z

## Candidate: Sonar test-code smells the local gate does not catch

**Signal:** Sonar findings a040b9, 9d86f6, 0c7f81 (java:S5778, a lambda passed to assertThrows with more than one call that can throw: IdentityVerificationTest:377, AttestationTest:198, StoreConfigurationTest:402), 6022be, 80d3f4, 040e05, 41820f (java:S1130, `throws Exception` that the body cannot throw: ExplicitSaveTest:1084/1123/1148/1194), and 7c9abd (java:S3776, cognitive complexity 16 > 15 in TransitionRunner.perform, fixed by TASK-9). All resolved fixed.

**What happened:** 8 of the 11 issues that failed the PR 86 quality gate were mechanical and fixable: build the argument outside the `assertThrows` lambda, drop a needless `throws` clause, and extract the resume branch of `TransitionRunner.perform`. `verify -Ppre-commit` was green, so none of them surfaced before the PR; each cost a CI round and a loop-back to phase 5 (TASK-8/TASK-9 iteration).

**Possible rule:** when writing tests in this repository, keep each `assertThrows` lambda to the single call under test (compute every other value before the lambda), and do not declare `throws Exception` on a test method that cannot throw it. When a production method grows a new branch near the complexity limit, extract it during implementation rather than after Sonar. Alternatively, a local Sonar-equivalent check for S5778/S1130/S3776 in the pre-commit profile would catch these before push.

**Classification:** left to the orchestrator (project test-authoring lesson; recurring Sonar classes are worth checking against earlier plans of this epic).
