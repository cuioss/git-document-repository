envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:28Z

# Candidate lesson: fix-round commit messages overclaimed what the commit changed, and the functional-review verifier declined a round over it

Source: Q-Gate finding aa8e1c (phase 6-finalize, functional-review-state, verdict_refused), plus the recurring false_self_report advisories in the decision log, plan plan-27-forms-stages.

## Observation

- The verifier declined the full functional-review round at 12f9678 because the grading of F1 (commit e5197db message) was not supported: the commit claimed only the TransitionSave Javadoc rewrap, and the over-long line in DraftStaging.java:143 was untouched. The round re-ran and closed at 12f9678 (may_close=true).
- The same advisory recurred in four later rounds: commit 840ab92 claims "a failed restore is no longer dropped" while TransitionSave.notSaved discards the returned Restoration; commit 8453c74 claims a rewrap while one restore Javadoc line stays at 176 columns.
- Later rounds also flagged class Javadoc of TransitionStep (57-59) and StageChecks (59-61) that described applicableOnly more narrowly than the code and the specification.

## Candidate rule

Write a fix-round commit message only after re-reading the diff, and claim no more than it changes; when a fix leaves a known gap (a returned result nobody consumes), say so in the message. When a behaviour changes, update the class-level Javadoc that summarises it in the same commit.
