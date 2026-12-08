envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:57Z

# Candidate lesson: a completed stage part could be edited while its stage was not applicable (found by the review bot, missed by six internal review rounds)

Source: pr-comment finding f4b8f1 (coderabbit, Major, PR 100, TransitionStep.java:374), resolution fixed by TASK-18 (commit 65f6118).

## Observation

A part keeps its completion record when its `when` condition becomes false. Stages.status returns NOT_APPLICABLE before it reads the completion record, so the read-only rule in StageChecks.check (which tested only for tip status COMPLETED) skipped the part. An ordinary save could change the part's other fields while the condition was false and restore the condition in the same save; the stage then read COMPLETED again without a reopen. The fix applies the read-only rule to every part that holds a completion record, whatever its applicability, with a regression test.

## Candidate rule

When a guard is keyed on a derived status that has a precedence order (NOT_APPLICABLE before COMPLETED), key a protection rule on the underlying stored fact (the completion record) rather than on the derived status, and test the case where the higher-precedence status masks the protected one.
