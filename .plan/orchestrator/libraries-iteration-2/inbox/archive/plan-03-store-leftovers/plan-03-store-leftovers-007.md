envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:23Z

# Candidate lesson: review-driven design changes add files outside the declared scope

- Source: Q-Gate finding 952de0 (phase 5-execute, severity warning, rule scope_creep_warning, resolution accepted)
- Component: plan-marshall:phase-5-execute:scope_creep_check

## Observation

Six files were changed outside the declared deliverable affected_files (threshold 5): IdentityScopeTest, TestPersons, AuthoredWrites, SignatureVerification, RecordingLeasePause, git-timestamp/doc/design.adoc. All were deliberate: the operation-scoped identity design (commit 5ef42da) and the PR 150 review fixes. They were accepted and reported in the final report.

## Possible rule

When a loop-back fix task (review cluster, Sonar fix) adds new files, record them on the fix task or deliverable so the scope check sees declared scope rather than creep.
