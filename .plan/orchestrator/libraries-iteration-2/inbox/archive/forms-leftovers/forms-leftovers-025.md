envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:27Z

# Candidate lesson: shared collection branch makes "is this entry finalized" a history question

- Source: Q-Gate finding 078883, phase 6-finalize, code-review, severity error, resolution fixed (TASK-015, 9aab52b6)
- Component: git-forms (TransitionContext.java:311-322)

For a numbered entry, a repeated finalize transition created a duplicate version once another entry had been saved on
the shared branch, because the check compared against the pinned commit.

Candidate rule: on a branch shared by several entries, decide whether an entry is finalized from the newest commit that
changed that entry and whether it is in the history of the version's Source-Commit, not from equality with the tip or
the pinned commit.

Resolution in run: TASK-015; otherEntrySaveDoesNotFinalizeAgain fails without the fix. The review bot later found a
residual on the same path (ff7a03, TASK-018).
