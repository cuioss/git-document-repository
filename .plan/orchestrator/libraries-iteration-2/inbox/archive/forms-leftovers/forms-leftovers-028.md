envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:37Z

# Candidate lesson: a behaviour fix widened a path and left six statements describing the narrow one

- Source: Q-Gate finding 41c9d0, phase 6-finalize, functional-review false_self_report, severity error, resolution taken_into_account
- Component: git-forms (DraftStaging.restore Javadoc, Restoration.NOTHING, RESTORE_MESSAGE, TransitionSave.notSaved, DocumentTransitions.java:107-108, usage.adoc:473-475)

These said only a stage operation has its draft restored. Since 9aab52b6 a save or finalize transition whose draft
write overtook an autosave is restored too.

Candidate rule: when a fix extends a mechanism to new callers, search for statements that restrict the mechanism to its
old callers ("only a stage operation") and update them in the same fix.

Resolution in run: closed by functional review at 79a69b59 with no blocking finding.
