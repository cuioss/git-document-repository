envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:34Z

# Candidate lesson: read-then-write on a draft loses a concurrent autosave

- Source: Q-Gate finding 633b23, phase 6-finalize, code-review, severity error, resolution fixed (TASK-017, 9aab52b6)
- Component: git-forms (DraftStaging.java:104-133)

An autosave between the draft read and the draft write was lost when the operation succeeded.

Candidate rule: a write derived from a read of the draft checks that the draft did not move in between (compare-and-
swap on the read commit) and returns a conflict, keeping the newer autosave, when it did.

Resolution in run: overtaking draft write detected, autosave kept, result Conflicting; three StageOperationsTest cases
fail without the fix. Follow-on documentation findings: 41c9d0, 8322ec, 2016a6.
