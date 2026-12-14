envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:20:05Z

# Candidate lesson: success reported for an older finalize repaired on retry

- Source: review-bot finding ff7a03 (PR #155, review body, outside the diff: TransitionSave.java:282), resolution fixed (TASK-018, ef6b9540)
- Component: git-forms (TransitionSave, TransitionContext); git-store DocumentFinalization behaviour

For a numbered entry, a retry could let the store repair an older, byte-identical finalize and return
newerSaveExists=false while the returned version's Source-Commit named the earlier save; git-forms reported Performed
although the pinned save still had no version. The internal code review (078883) fixed a neighbouring case but not this.

Candidate rule: after a store operation that may resume or repair earlier work, verify that the returned result is
about the caller's own input (compare Source-Commit with the pinned save, or the newest commit that changed the entry)
before reporting success.

Resolution in run: TASK-018; uses the newest commit that changed the entry because the collection branch is shared.
