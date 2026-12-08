envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:19Z

# Candidate lesson: no test pinned that the stage gate refuses every release, so narrowing it to the first-state exit would pass the suite

Source: Q-Gate finding bd5808 (phase 6-finalize, functional-review, residual at D5.R1), plan plan-27-forms-stages.

## Observation

The rule is that EVERY release (not only the first-state exit) is refused with STAGES_OPEN while an applicable stage is open, and that the same gate applies to the verification of a save that ran no step (UnchangedSave) and to a resumed release (TransitionStep.checkSaved). StageGateTest held only the not-applicable-release case and the first-state-exit case; the open-stage check at TransitionStep.java:361 sits under checksRequired(), so limiting it to the first-state exit passed every test. Resolved taken_into_account when the functional review closed at 7d1bdea.

## Candidate rule

For a gate stated as "every X" over several entry paths (perform, unchanged save, resumed release), write one test per entry path plus one for a non-first occurrence, so a narrowing of the guard condition fails a test instead of passing silently.
