envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:58Z

# Candidate lesson: Sonar new-code issues surfaced only in CI after the PR was opened

Source: work and decision logs of plan-27-forms-stages, phase 6-finalize ci-verify (decision 9a60cf at HEAD 8453c74, outcome=needs_triage; work log TASK-015 to TASK-017, 2026-12-01T14:52Z to 15:16Z).

## Observation

The first ci-verify on PR 100 (14 checks, build / sonar-build among them) returned needs_triage. Triage created three fix tasks and looped back to 5-execute:

- TASK-015: S9351, S6880, S6878 and S3358 in Condition, StageChecks and TransitionContext.
- TASK-016: cognitive complexity S3776 in Deadlines.contributor and TransitionStep.checkedEdits.
- TASK-017: S5778 in ConditionTest and WorkflowStagesTest.

The local quality gate (verify -Ppre-commit) and five internal code-review rounds had passed before the PR; none of them runs the Sonar rules. The exact number of Sonar issues was not recorded as findings in the plan store (the orchestrator's summary gives 10; not re-verified here).

## Candidate rule

For git-forms changes, check new code against the Sonar rules that recur here (cognitive complexity S3776, single-invocation lambdas in assertThrows S5778, nested ternaries S3358) before pushing, or add a Sonar read to the pre-push review, so a CI loop-back for static-analysis issues is not the first place they appear.
