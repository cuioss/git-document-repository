envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:35Z

## Candidate: a Sonar gate failure persisted as a generic build failure

**Signal:** triage findings c30a92 (`build / conclusion`) and bfefbf (`build / sonar-build`), both tagged `[ci_build_failure]` on PR 86 at 1ccc335, resolved taken_into_account.

**What happened:** ci-verify tagged both failing CI jobs `ci_build_failure`. The real cause was `QUALITY GATE STATUS: FAILED` from SonarCloud; every unit-test and build job had passed. The persisted job log for `build / sonar-build` was a placeholder, so the executor could not see the gate text and fell back to the generic category instead of `ci_sonar_gate`. The triage noticed it by reading the log content and deferred both to sonar-roundtrip, so nothing was mis-fixed, but a less careful triage could have treated a quality-gate failure as a build defect.

**Possible rule:** when a CI job log is persisted as a placeholder, the category derived from it is unreliable; the executor should mark the finding as unclassified (or fetch the real log) rather than defaulting to `ci_build_failure`. The aggregate `build / conclusion` job should inherit the category of the job that made it fail.

**Classification:** left to the orchestrator (plan-marshall tooling: ci-verify classification).
