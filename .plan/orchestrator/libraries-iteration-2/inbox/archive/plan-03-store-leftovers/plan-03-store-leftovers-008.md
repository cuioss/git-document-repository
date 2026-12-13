envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:24:27Z

# Candidate lesson: a fix with two code paths was tested on one path only

- Source: Q-Gate finding ab9e93 (phase 6-finalize, functional-review, severity error, resolution fixed)
- Component: plan-marshall:phase-6-finalize

## Observation

The close-during-pause fix covered save and finalize. DocumentFinalization.java:309-311 ends a finalize REJECTED when the writer is closed during its retry pause, but only ExplicitSaveTest closed a writer inside a pause. TASK-019 (d578b1b) added closeDuringPauseEndsTheFinalize to FinalizeVersionTest, which fails without the close check.

## Possible rule

When one fix guards several operations (save, finalize, expiry), add a red-without-fix test for each operation, not one shared representative.
